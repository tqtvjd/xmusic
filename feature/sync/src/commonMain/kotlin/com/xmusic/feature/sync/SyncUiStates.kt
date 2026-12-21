package com.xmusic.feature.sync

import com.xmusic.core.model.WebDavConfig
import com.xmusic.core.model.XMusicBackupPayload

/**
 * 本地导出目标格式。
 */
enum class LocalExportFormat(
    val displayName: String,
    val suggestedFileName: String,
    val mimeType: String
) {
    XMUSIC_BACKUP(
        displayName = "XMusic 完整备份 (.json)",
        suggestedFileName = "xmusic-backup.json",
        mimeType = "application/json"
    ),
    LX_PLAYLIST(
        displayName = "洛雪兼容歌单 (.lxmc)",
        suggestedFileName = "xmusic-lx-playlist.lxmc",
        mimeType = "application/octet-stream"
    )
}

/**
 * 解析后的待确认本地导入内容。
 */
sealed interface LocalImportPending {
    data class XMusicBackup(
        val rawText: String,
        val payload: XMusicBackupPayload,
        val includesDisplayPrefs: Boolean,
        val includesPlaybackPrefs: Boolean,
        val includesScripts: Boolean
    ) : LocalImportPending {
        val totalTracks: Int
            get() = payload.favoriteCategories.sumOf { it.tracks.size }
    }

    data class LxBackup(
        val preview: LxBackupImportPreview,
        val selectedListIds: Set<String>
    ) : LocalImportPending
}

/**
 * 本地导入与导出页面不可变状态。
 */
data class LocalBackupUiState(
    val exportFormat: LocalExportFormat = LocalExportFormat.XMUSIC_BACKUP,
    val includeScripts: Boolean = false,
    val lxIncludeHistory: Boolean = false,
    val isBusy: Boolean = false,
    val isExportFeedback: Boolean = false,
    val pendingImport: LocalImportPending? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * WebDAV 云端同步界面不可变状态。
 */
data class WebDavSyncUiState(
    val config: WebDavConfig = WebDavConfig(),
    val isConfigLoading: Boolean = true,
    val credentialsUnavailable: Boolean = false,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)
