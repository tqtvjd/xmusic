package com.xmusic.app.sync

import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

internal data class RestorePlan(
    val display: DisplayPreferences?,
    val playback: PlaybackPreferences?,
    val categories: List<FavoriteCategory>?,
    val favoriteTracks: List<Track>?,
    val songLists: List<SongListItem>?,
    val history: List<Track>?,
    val snapshot: PlaybackSnapshot?,
    val scripts: List<ScriptMeta>,
    val activeScriptId: String?,
    val overwriteScripts: Boolean,
    val completedAtEpochMs: Long
)

internal interface WebDavRestoreStore {
    suspend fun commit(
        plan: () -> RestorePlan,
        publishPreferences: (RestorePlan) -> Unit,
        publishPlayback: (PlaybackSnapshot) -> Unit
    ): RestoreOutcome
}

internal enum class RestoreOutcome { COMMITTED, ROLLED_BACK, RECOVERY_REQUIRED }

internal data class RestoreScriptFile(val content: String?)

internal data class RestoreJournalEntry(
    val id: String,
    val previousPreferences: Map<String, String?>,
    val previousScriptFile: RestoreScriptFile?
)

/** 偏好和播放快照与提交标记必须落在同一次持久写入。 */
internal interface RestoreFiles {
    fun readJournal(): RestoreJournalEntry?
    fun writeJournal(entry: RestoreJournalEntry)
    fun removeJournal(): Boolean
    fun committedId(): String?
    fun writeScripts(file: RestoreScriptFile)
    fun commitPreferences(values: Map<String, String?>, id: String): Boolean
    fun rollbackPreferences(values: Map<String, String?>): Boolean
}

internal class WebDavRestoreTransaction(private val files: RestoreFiles) {
    fun recover(): Boolean = try {
        val entry = files.readJournal()
        when {
            entry == null -> true
            files.committedId() == entry.id -> {
                runCatching { files.removeJournal() }
                true
            }
            else -> rollback(entry)
        }
    } catch (_: Exception) {
        false
    }

    fun commit(
        entry: RestoreJournalEntry,
        nextScripts: RestoreScriptFile?,
        nextPreferences: Map<String, String?>
    ): RestoreOutcome {
        try {
            // 调用方须先清理旧事务，再读取准备此次恢复用到的旧值。
            if (files.readJournal() != null) return RestoreOutcome.RECOVERY_REQUIRED
            files.writeJournal(entry)
        } catch (_: Exception) {
            return if (runCatching { files.readJournal() == null }.getOrDefault(false)) {
                RestoreOutcome.ROLLED_BACK
            } else {
                RestoreOutcome.RECOVERY_REQUIRED
            }
        }
        try {
            nextScripts?.let(files::writeScripts)
            if (!files.commitPreferences(nextPreferences, entry.id)) {
                return outcomeOfRollback(entry)
            }
        } catch (_: Exception) {
            return outcomeOfRollback(entry)
        }

        // 清理失败也已提交。下次启动依据持久提交标记保留新值。
        runCatching { files.removeJournal() }
        return RestoreOutcome.COMMITTED
    }

    private fun outcomeOfRollback(entry: RestoreJournalEntry): RestoreOutcome =
        if (rollback(entry)) RestoreOutcome.ROLLED_BACK else RestoreOutcome.RECOVERY_REQUIRED

    private fun rollback(entry: RestoreJournalEntry): Boolean = try {
        // SharedPreferences 写失败也会先改变内存。先恢复偏好和提交标记，
        // 此后即使再次中断，重启仍会沿同一路径重试脚本回滚。
        if (!files.rollbackPreferences(entry.previousPreferences)) {
            false
        } else {
            entry.previousScriptFile?.let(files::writeScripts)
            files.removeJournal()
        }
    } catch (_: Exception) {
        false
    }
}
