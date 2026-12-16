package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * WebDAV 服务器配置（仅本地存储，备份数据时绝不包含账号密码）。
 */
@Serializable
data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val remoteDir: String = "/XMusic",
    val includeScripts: Boolean = false,
    val lastBackupTimeMs: Long = 0L,
    val lastRestoreTimeMs: Long = 0L
) {
    val isConfigured: Boolean
        get() = serverUrl.isNotBlank() && username.isNotBlank()

    val usesInsecureHttp: Boolean
        get() = serverUrl.trim().startsWith("http://", ignoreCase = true)

    override fun toString(): String {
        val maskedPassword = if (password.isEmpty()) "" else "***"
        return "WebDavConfig(serverUrl=$serverUrl, username=$username, password=$maskedPassword, " +
            "remoteDir=$remoteDir, includeScripts=$includeScripts, " +
            "lastBackupTimeMs=$lastBackupTimeMs, lastRestoreTimeMs=$lastRestoreTimeMs)"
    }
}

/**
 * WebDAV 恢复策略。
 */
enum class WebDavRestoreMode(val displayName: String, val description: String) {
    /** 合并模式：保留本地数据，并将云端收藏分组、历史记录合并入本地 */
    MERGE("合并恢复", "保留本地数据，并将云端收藏与历史记录去重合并"),
    /** 覆盖模式：以云端备份完全替换本地对应数据 */
    OVERWRITE("覆盖恢复", "以云端备份完全替换本地收藏、历史与偏好设置")
}

/**
 * WebDAV 云端备份数据载荷。
 */
@Serializable
data class XMusicBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = 0L,
    val displayPreferences: DisplayPreferences = DisplayPreferences(),
    val playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
    val favoriteCategories: List<FavoriteCategory> = emptyList(),
    val favoriteSongLists: List<SongListItem> = emptyList(),
    val listeningHistory: List<Track> = emptyList(),
    val playbackSnapshot: PlaybackSnapshot? = null,
    val savedScripts: List<ScriptMeta> = emptyList(),
    val activeScriptId: String? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val BACKUP_FILE_NAME = "xmusic-backup.json"
    }
}
