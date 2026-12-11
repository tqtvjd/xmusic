package com.xmusic.app.storage

import android.content.Context
import android.util.AtomicFile
import com.xmusic.app.sync.RestorePlan
import com.xmusic.app.sync.RestoreScriptFile
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ScriptMeta
import com.xmusic.feature.source.ScriptStorage
import com.xmusic.feature.source.restoredActiveId
import com.xmusic.feature.source.restoredScripts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileNotFoundException

private const val TAG = "AndroidScriptStorage"
private const val PREFS_NAME = "xmusic_prefs"
private const val KEY_ACTIVE_SCRIPT_ID = "active_script_id"

/** 同一个原子文件保存已导入脚本及启用项，并兼容旧版数组文件。 */
class AndroidScriptStorage(
    context: Context,
    private val logger: AppLogger = NoOpAppLogger,
    private val restoreAccess: AndroidRestoreAccess
) : ScriptStorage {

    private data class ScriptList(
        val scripts: List<ScriptMeta> = emptyList(),
        val activeScriptId: String? = null
    )

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scriptFile = AtomicFile(File(File(appContext.filesDir, "xmusic_scripts"), "scripts.json"))
    private val json = Json { ignoreUnknownKeys = true }
    private val scriptsSerializer = ListSerializer(ScriptMeta.serializer())

    override suspend fun loadAll(): List<ScriptMeta> = read { it.scripts }.orEmpty()

    override suspend fun save(meta: ScriptMeta) {
        update { stored ->
            val scripts = stored.scripts.toMutableList()
            val index = scripts.indexOfFirst { it.id == meta.id }
            if (index < 0) scripts.add(meta) else scripts[index] = meta
            stored.copy(scripts = scripts)
        }
    }

    override suspend fun delete(scriptId: String) {
        update { stored ->
            stored.copy(
                scripts = stored.scripts.filterNot { it.id == scriptId },
                activeScriptId = stored.activeScriptId.takeUnless { it == scriptId }
            )
        }
    }

    override suspend fun getActiveScriptId(): String? = read { it.activeScriptId }

    override suspend fun setActiveScriptId(scriptId: String?) {
        update { it.copy(activeScriptId = scriptId) }
    }

    override suspend fun applyRestoredScripts(
        scripts: List<ScriptMeta>,
        activeScriptId: String?,
        overwrite: Boolean
    ): Boolean {
        if (scripts.isEmpty()) return true
        return update { stored ->
            val restored = restoredScripts(stored.scripts, scripts, overwrite)
            ScriptList(restored, restoredActiveId(restored, stored.activeScriptId, activeScriptId, overwrite))
        }
    }

    private suspend fun <T> read(select: (ScriptList) -> T): T? = withContext(Dispatchers.IO) {
        synchronized(restoreAccess.lock) {
            runCatching {
                val file = restoreAccess.old?.previousScriptFile ?: readScriptFile()
                select(decode(file.content))
            }.getOrElse {
                logger.w(TAG, "无法读取已导入音源")
                null
            }
        }
    }

    private suspend fun update(transform: (ScriptList) -> ScriptList): Boolean = withContext(Dispatchers.IO) {
        synchronized(restoreAccess.lock) {
            if (restoreAccess.blocked) return@synchronized false
            ensureActive()
            runCatching {
                val stored = decode(readScriptFile().content)
                val next = transform(stored)
                if (next != stored) writeScriptFile(encode(next))
            }.onFailure {
                logger.w(TAG, "无法保存已导入音源")
            }.isSuccess
        }
    }

    internal fun stageRestore(plan: RestorePlan, previous: RestoreScriptFile): RestoreScriptFile {
        val stored = decode(previous.content)
        val restored = restoredScripts(stored.scripts, plan.scripts, plan.overwriteScripts)
        val active = restoredActiveId(restored, stored.activeScriptId, plan.activeScriptId, plan.overwriteScripts)
        return encode(ScriptList(restored, active))
    }

    internal fun readScriptFile(): RestoreScriptFile {
        val raw = try {
            scriptFile.readFully().decodeToString(throwOnInvalidSequence = true)
        } catch (error: FileNotFoundException) {
            if (scriptFile.baseFile.exists()) throw error
            null
        }
        return RestoreScriptFile(raw)
    }

    private fun decode(raw: String?): ScriptList {
        if (raw == null) return ScriptList()
        val tree = json.parseToJsonElement(raw)
        return if (tree is JsonArray) {
            ScriptList(
                scripts = json.decodeFromJsonElement(scriptsSerializer, tree),
                activeScriptId = prefs.getString(KEY_ACTIVE_SCRIPT_ID, null)
            )
        } else {
            val root = tree as JsonObject
            ScriptList(
                scripts = json.decodeFromJsonElement(scriptsSerializer, root.getValue("scripts")),
                activeScriptId = (root["activeScriptId"] as? JsonPrimitive)?.contentOrNull
            )
        }
    }

    private fun encode(stored: ScriptList): RestoreScriptFile {
        val payload = buildJsonObject {
            put("scripts", json.encodeToJsonElement(scriptsSerializer, stored.scripts))
            put("activeScriptId", stored.activeScriptId)
        }.toString()
        check(decode(payload) == stored)
        return RestoreScriptFile(payload)
    }

    internal fun writeScriptFile(file: RestoreScriptFile) {
        val payload = file.content?.encodeToByteArray()
        if (payload == null) {
            scriptFile.delete()
            check(readScriptFile().content == null)
            return
        }
        val output = scriptFile.startWrite()
        try {
            output.write(payload)
            scriptFile.finishWrite(output)
        } catch (e: Exception) {
            scriptFile.failWrite(output)
            throw e
        }
        check(readScriptFile() == file)
    }
}
