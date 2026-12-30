package com.xmusic.feature.mine

import com.xmusic.core.model.LocalAuthMode
import com.xmusic.core.model.LocalMusicGroup
import com.xmusic.core.model.LocalMusicSort
import com.xmusic.core.model.LocalMusicTab
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.Track

/**
 * 本地音乐页面不可变 UI 状态。
 */
data class LocalMusicUiState(
    val authMode: LocalAuthMode = LocalAuthMode.NONE,
    val settings: LocalScanSettings = LocalScanSettings(),
    val entries: List<LocalTrackEntry> = emptyList(),
    val libraryEntriesCount: Int = 0,
    val libraryCoverUrls: List<String?> = emptyList(),
    val filteredEntries: List<LocalTrackEntry> = emptyList(),
    val groups: List<LocalMusicGroup> = emptyList(),
    val missingCount: Int = 0,
    val activeTab: LocalMusicTab = LocalMusicTab.TRACKS,
    val selectedGroupKey: String? = null,
    val sortBy: LocalMusicSort = LocalMusicSort.ADDED,
    val searchOpen: Boolean = false,
    val searchQuery: String = "",
    val scanning: Boolean = false,
    val lastScanEpochMs: Long = 0L,
    val errorMessage: String? = null,
    val showScanSettingsDialog: Boolean = false,
    val infoDialogTrack: Track? = null,
    val showPermissionRationaleDialog: Boolean = false,
    val showPermanentlyDeniedDialog: Boolean = false,
    val permissionAskedBefore: Boolean = false
) {
    val selectedGroup: LocalMusicGroup?
        get() = selectedGroupKey?.let { key -> groups.firstOrNull { it.key == key } }

    val activeTracks: List<Track>
        get() = filteredEntries.map { it.track }

    val playableTracks: List<Track>
        get() = filteredEntries.filterNot { it.isMissing }.map { it.track }
}

/**
 * 本地音乐设置弹窗的草稿模型。
 */
data class LocalScanSettingsDraft(
    val mediaStoreEnabled: Boolean,
    val safFolders: List<LocalSafFolder>,
    val minDurationSec: Int,
    val hideSystemDirs: Boolean
)
