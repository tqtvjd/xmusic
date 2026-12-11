package com.xmusic.app.storage

import android.content.Context
import android.util.AtomicFile
import com.xmusic.app.sync.RestoreFiles
import com.xmusic.app.sync.RestoreJournalEntry
import com.xmusic.app.sync.RestoreOutcome
import com.xmusic.app.sync.RestorePlan
import com.xmusic.app.sync.RestoreScriptFile
import com.xmusic.app.sync.WebDavRestoreStore
import com.xmusic.app.sync.WebDavRestoreTransaction
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.PlaybackSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal class AndroidWebDavRestoreStore(
    context: Context,
    private val preferences: AndroidUserPreferencesStorage,
    private val scripts: AndroidScriptStorage,
    private val access: AndroidRestoreAccess,
    private val logger: AppLogger
) : WebDavRestoreStore, RestoreFiles {
    private val journalFile = AtomicFile(File(context.noBackupFilesDir, "webdav-restore"))
    private val transaction = WebDavRestoreTransaction(this)
    private val commits = Mutex()
    private val preferencesSerializer = MapSerializer(String.serializer(), String.serializer().nullable)

    /** 必须在启动创建业务状态和注册系统续播之前执行。 */
    fun recoverAtStartup() = synchronized(access.lock) {
        if (!transaction.recover()) {
            // 启动读取的是磁盘上持久的提交标记。若回滚仍失败，保留旧值视图。
            val entry = runCatching { readJournal() }.getOrNull()
            markRecoveryRequired(entry)
        }
    }

    override suspend fun commit(
        plan: () -> RestorePlan,
        publishPreferences: (RestorePlan) -> Unit,
        publishPlayback: (PlaybackSnapshot) -> Unit
    ): RestoreOutcome = commits.withLock {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            try {
                val (result, snapshot) = withContext(Dispatchers.IO) {
                    synchronized(access.lock) {
                        commitLocked(plan, publishPreferences)
                    }
                }
                snapshot?.let { withContext(Dispatchers.Main.immediate) { publishPlayback(it) } }
                result
            } finally {
                synchronized(access.lock) { access.snapshotInFlight = false }
            }
        }
    }

    private fun commitLocked(
        buildPlan: () -> RestorePlan,
        publishPreferences: (RestorePlan) -> Unit
    ): Pair<RestoreOutcome, PlaybackSnapshot?> {
        if (access.blocked) return RestoreOutcome.RECOVERY_REQUIRED to null
        if (!transaction.recover()) {
            markRecoveryRequired(runCatching { readJournal() }.getOrNull())
            return RestoreOutcome.RECOVERY_REQUIRED to null
        }
        // 若前一笔已提交而文件清理仍失败，拒绝新恢复，但已有数据可以继续使用。
        if (runCatching { readJournal() != null }.getOrDefault(true)) {
            return RestoreOutcome.RECOVERY_REQUIRED to null
        }
        val plan: RestorePlan
        val entry: RestoreJournalEntry
        val nextScripts: RestoreScriptFile?
        val nextPreferences: Map<String, String?>
        try {
            plan = buildPlan()
            val previousScripts = if (plan.scripts.isEmpty()) null else scripts.readScriptFile()
            nextScripts = previousScripts?.let { scripts.stageRestore(plan, it) }
            nextPreferences = preferences.encodeRestore(plan)
            entry = RestoreJournalEntry(
                id = UUID.randomUUID().toString(),
                previousPreferences = preferences.previousValues(nextPreferences.keys),
                previousScriptFile = previousScripts
            )
        } catch (_: Exception) {
            logger.w(TAG, "无法生成 WebDAV 恢复计划")
            return RestoreOutcome.ROLLED_BACK to null
        }
        return when (val result = transaction.commit(entry, nextScripts, nextPreferences)) {
            RestoreOutcome.COMMITTED -> {
                access.snapshotInFlight = plan.snapshot != null
                publishPreferences(plan)
                result to plan.snapshot
            }
            RestoreOutcome.ROLLED_BACK -> result to null
            RestoreOutcome.RECOVERY_REQUIRED -> {
                markRecoveryRequired(entry)
                result to null
            }
        }
    }

    private fun markRecoveryRequired(entry: RestoreJournalEntry?) {
        access.blocked = true
        access.old = entry
        logger.w(TAG, "WebDAV 恢复记录已保留，等待重启继续回滚")
    }

    override fun readJournal(): RestoreJournalEntry? {
        val data = try {
            journalFile.readFully()
        } catch (error: FileNotFoundException) {
            if (journalFile.baseFile.exists()) throw error
            return null
        }
        val root = Json.parseToJsonElement(data.decodeToString(throwOnInvalidSequence = true)) as JsonObject
        check(root.getValue("version").jsonPrimitive.int == 1)
        val id = root.getValue("id").jsonPrimitive.content
        check(UUID.fromString(id).toString() == id)
        val previous = Json.decodeFromJsonElement(preferencesSerializer, root.getValue("preferences"))
        val scripts = root["scriptFile"]?.let { value ->
            if (value == JsonNull) RestoreScriptFile(null) else {
                val text = value.jsonPrimitive
                check(text.isString)
                RestoreScriptFile(text.content)
            }
        }
        return RestoreJournalEntry(id, previous, scripts)
    }

    override fun writeJournal(entry: RestoreJournalEntry) {
        val data = buildJsonObject {
            put("version", 1)
            put("id", entry.id)
            put("preferences", Json.encodeToJsonElement(preferencesSerializer, entry.previousPreferences))
            entry.previousScriptFile?.let { put("scriptFile", it.content) }
        }.toString().encodeToByteArray()
        val output = journalFile.startWrite()
        try {
            output.write(data)
            journalFile.finishWrite(output)
        } catch (error: Exception) {
            journalFile.failWrite(output)
            throw error
        }
        check(readJournal() == entry)
    }

    override fun removeJournal(): Boolean {
        journalFile.delete()
        return readJournal() == null
    }

    override fun committedId(): String? = preferences.committedRestoreId()

    override fun writeScripts(file: RestoreScriptFile) {
        if (scripts.readScriptFile() != file) scripts.writeScriptFile(file)
    }

    override fun commitPreferences(values: Map<String, String?>, id: String): Boolean =
        preferences.writeRestore(values, id)

    override fun rollbackPreferences(values: Map<String, String?>): Boolean = preferences.writeRestore(values, null)

    private companion object {
        const val TAG = "AndroidWebDavRestore"
    }
}
