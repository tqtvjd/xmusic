package com.xmusic.app.local

import com.xmusic.app.storage.currentEpochMillis
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.LocalAuthMode
import com.xmusic.core.model.LocalMusicFilter
import com.xmusic.core.model.LocalMusicSort
import com.xmusic.core.model.LocalMusicTab
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalSourceType
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.Track
import com.xmusic.feature.mine.LocalMusicUiState
import com.xmusic.feature.mine.LocalScanSettingsDraft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 本地音乐扫描、双轨授权与筛选状态管理器。
 */
class LocalMusicViewModel(
    private val scanner: LocalMusicScanner,
    private val storage: LocalMusicStorage,
    private val scope: CoroutineScope,
    private val onReleaseSafPermission: (String) -> Unit = {},
    private val logger: AppLogger = NoOpAppLogger
) {
    private var hasMediaStorePermission: Boolean = false
    private var deniedInSession: Boolean = false
    private var permanentlyDenied: Boolean = false
    private var scanJob: Job? = null

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<LocalMusicUiState> = _state.asStateFlow()

    private fun loadInitialState(): LocalMusicUiState {
        val settings = storage.loadSettings()
        val cached = storage.loadCachedEntries()
        val lastScan = storage.loadLastScanEpochMs()
        val askedBefore = storage.loadPermissionAskedBefore()
        return rebuildDerivedState(
            LocalMusicUiState(
                authMode = computeAuthMode(settings),
                settings = settings,
                entries = cached,
                lastScanEpochMs = lastScan,
                permissionAskedBefore = askedBefore
            )
        )
    }

    private fun computeAuthMode(settings: LocalScanSettings): LocalAuthMode {
        val mediaReady = settings.mediaStoreEnabled && hasMediaStorePermission
        val safReady = settings.safFolders.isNotEmpty()
        return when {
            mediaReady && safReady -> LocalAuthMode.BOTH
            mediaReady -> LocalAuthMode.MEDIA_STORE
            safReady -> LocalAuthMode.SAF
            permanentlyDenied -> LocalAuthMode.PERMANENTLY_DENIED
            deniedInSession -> LocalAuthMode.DENIED
            else -> LocalAuthMode.NONE
        }
    }

    private fun rebuildDerivedState(base: LocalMusicUiState): LocalMusicUiState {
        // 目录移除或权限撤销后，异步重扫前的旧缓存也不能进入计数、封面和搜索结果。
        val authMode = computeAuthMode(base.settings)
        val trees = base.settings.safFolders.mapTo(mutableSetOf()) { it.uri }
        val authorizedEntries = base.entries.filter { entry ->
            when (entry.sourceType) {
                LocalSourceType.MEDIA_STORE -> authMode == LocalAuthMode.MEDIA_STORE || authMode == LocalAuthMode.BOTH
                LocalSourceType.SAF -> entry.treeUri in trees
            }
        }
        val libraryEntries = LocalMusicFilter.filterAndSort(
            entries = authorizedEntries,
            settings = base.settings,
            query = "",
            sort = base.sortBy
        )
        val filtered = if (base.searchQuery.isBlank()) {
            libraryEntries
        } else {
            LocalMusicFilter.filterAndSort(
                entries = authorizedEntries,
                settings = base.settings,
                query = base.searchQuery,
                sort = base.sortBy
            )
        }
        val groups = LocalMusicFilter.groupEntries(filtered, base.activeTab)
        val missingCount = authorizedEntries.count { it.isMissing }
        val selectedKey = base.selectedGroupKey?.takeIf { key -> groups.any { it.key == key } }
        // 首页只取搜索前的前两张有效封面，保留空地址以显示皮肤占位图。
        val covers = libraryEntries.asSequence().filterNot { it.isMissing }.take(2).map { it.track.coverUrl }.toList()
        return base.copy(
            authMode = authMode,
            libraryCoverUrls = covers,
            libraryEntriesCount = libraryEntries.size,
            filteredEntries = filtered,
            groups = groups,
            missingCount = missingCount,
            selectedGroupKey = selectedKey
        )
    }

    /**
     * 同步系统运行时音频读取权限（通常在冷启动、页面进入或 Activity `onResume` 时调用）。
     */
    fun syncPermissionState(
        granted: Boolean,
        isPermanentlyDenied: Boolean,
        autoRescanIfNewlyGranted: Boolean = false
    ) {
        val previouslyGranted = hasMediaStorePermission
        val wasDeniedBefore = deniedInSession || permanentlyDenied
        hasMediaStorePermission = granted
        if (granted) {
            deniedInSession = false
            permanentlyDenied = false
        } else {
            permanentlyDenied = isPermanentlyDenied
        }
        val currentSettings = _state.value.settings
        val shouldEnableOnReturn = granted && !previouslyGranted && autoRescanIfNewlyGranted &&
            (currentSettings.mediaStoreEnabled || wasDeniedBefore)
        val revokedInSystemSettings = !granted && currentSettings.mediaStoreEnabled &&
            (previouslyGranted || _state.value.entries.any { it.sourceType == LocalSourceType.MEDIA_STORE })

        val updatedSettings = when {
            shouldEnableOnReturn -> currentSettings.copy(mediaStoreEnabled = true)
            revokedInSystemSettings -> currentSettings.copy(mediaStoreEnabled = false)
            else -> currentSettings
        }
        if (updatedSettings != currentSettings) {
            storage.saveSettings(updatedSettings)
        }
        if (revokedInSystemSettings && updatedSettings.safFolders.isEmpty()) {
            val nonMediaStoreEntries = _state.value.entries.filterNot {
                it.sourceType == LocalSourceType.MEDIA_STORE
            }
            storage.saveCachedEntries(nonMediaStoreEntries)
            _state.update { current ->
                rebuildDerivedState(current.copy(settings = updatedSettings, entries = nonMediaStoreEntries))
            }
            return
        }
        _state.update { current ->
            rebuildDerivedState(current.copy(settings = updatedSettings))
        }
        if (shouldEnableOnReturn) {
            rescan()
        } else if (revokedInSystemSettings && updatedSettings.safFolders.isNotEmpty()) {
            rescan()
        }
    }

    /**
     * 处理用户请求启用 MediaStore 全库扫描前的门禁判断。
     * 返回 true 表示已有权限可直接扫描，false 表示已弹出说明或永久拒绝引导。
     */
    fun requestMediaStoreScan(
        currentlyGranted: Boolean,
        shouldShowRationale: Boolean
    ): Boolean {
        hasMediaStorePermission = currentlyGranted
        if (currentlyGranted) {
            deniedInSession = false
            permanentlyDenied = false
            val newSettings = _state.value.settings.copy(mediaStoreEnabled = true)
            storage.saveSettings(newSettings)
            _state.update { rebuildDerivedState(it.copy(settings = newSettings)) }
            rescan()
            return true
        }
        val askedBefore = storage.loadPermissionAskedBefore()
        if (askedBefore && !shouldShowRationale) {
            permanentlyDenied = true
            _state.update {
                rebuildDerivedState(
                    it.copy(
                        showPermanentlyDeniedDialog = true,
                        permissionAskedBefore = true
                    )
                )
            }
            return false
        }
        _state.update {
            it.copy(
                showPermissionRationaleDialog = true,
                permissionAskedBefore = askedBefore
            )
        }
        return false
    }

    fun dismissPermissionDialogs() {
        _state.update {
            it.copy(
                showPermissionRationaleDialog = false,
                showPermanentlyDeniedDialog = false
            )
        }
    }

    /**
     * 记录系统权限弹窗回调结果；若用户拒绝且已授权过 SAF 目录，保留 SAF 歌库不降级清空。
     */
    fun onMediaStorePermissionResult(granted: Boolean, shouldShowRationale: Boolean) {
        storage.savePermissionAskedBefore(true)
        hasMediaStorePermission = granted
        if (granted) {
            deniedInSession = false
            permanentlyDenied = false
            val newSettings = _state.value.settings.copy(mediaStoreEnabled = true)
            storage.saveSettings(newSettings)
            _state.update {
                rebuildDerivedState(
                    it.copy(
                        settings = newSettings,
                        permissionAskedBefore = true,
                        showPermissionRationaleDialog = false,
                        showPermanentlyDeniedDialog = false
                    )
                )
            }
            rescan()
        } else {
            deniedInSession = true
            permanentlyDenied = !shouldShowRationale
            val newSettings = _state.value.settings.copy(mediaStoreEnabled = false)
            storage.saveSettings(newSettings)
            _state.update {
                rebuildDerivedState(
                    it.copy(
                        settings = newSettings,
                        permissionAskedBefore = true,
                        showPermissionRationaleDialog = false,
                        showPermanentlyDeniedDialog = !shouldShowRationale && it.settings.safFolders.isEmpty()
                    )
                )
            }
        }
    }

    /**
     * 添加 SAF 持久化目录并立即触发扫描。
     */
    fun onSafFolderSelected(folder: LocalSafFolder) {
        val current = _state.value.settings
        val merged = (current.safFolders.filterNot { it.uri == folder.uri } + folder)
        val newSettings = current.copy(safFolders = merged)
        storage.saveSettings(newSettings)
        _state.update { rebuildDerivedState(it.copy(settings = newSettings)) }
        rescan()
    }

    fun removeSafFolder(uri: String) {
        val current = _state.value.settings
        val remaining = current.safFolders.filterNot { it.uri == uri }
        val newSettings = current.copy(safFolders = remaining)
        storage.saveSettings(newSettings)
        runCatching {
            scanner.releaseSafPermission(uri)
            onReleaseSafPermission(uri)
        }.onFailure { logger.w(TAG, "释放 SAF 目录权限失败: ${it.message}") }
        _state.update { rebuildDerivedState(it.copy(settings = newSettings)) }
        if (computeAuthMode(newSettings).hasLibraryAccess) {
            rescan()
        } else {
            storage.saveCachedEntries(emptyList())
            _state.update { rebuildDerivedState(it.copy(entries = emptyList())) }
        }
    }

    fun openScanSettingsDialog() {
        _state.update { it.copy(showScanSettingsDialog = true) }
    }

    fun dismissScanSettingsDialog() {
        _state.update { it.copy(showScanSettingsDialog = false) }
    }

    fun applyScanSettings(draft: LocalScanSettingsDraft) {
        val current = _state.value.settings
        val removedUris = current.safFolders.map { it.uri }.toSet() - draft.safFolders.map { it.uri }.toSet()
        removedUris.forEach { uri ->
            runCatching {
                scanner.releaseSafPermission(uri)
                onReleaseSafPermission(uri)
            }.onFailure { logger.w(TAG, "释放 SAF 目录权限失败: ${it.message}") }
        }
        val newSettings = current.copy(
            mediaStoreEnabled = draft.mediaStoreEnabled,
            safFolders = draft.safFolders,
            minDurationSec = draft.minDurationSec,
            hideSystemDirs = draft.hideSystemDirs
        )
        storage.saveSettings(newSettings)
        _state.update {
            rebuildDerivedState(
                it.copy(
                    settings = newSettings,
                    showScanSettingsDialog = false
                )
            )
        }
        if (computeAuthMode(newSettings).hasLibraryAccess) {
            rescan()
        } else {
            storage.saveCachedEntries(emptyList())
            _state.update { rebuildDerivedState(it.copy(entries = emptyList())) }
        }
    }

    fun rescan() {
        val currentState = _state.value
        if (!computeAuthMode(currentState.settings).hasLibraryAccess) {
            _state.update { it.copy(scanning = false, errorMessage = null) }
            return
        }
        scanJob?.cancel()
        scanJob = scope.launch {
            _state.update { it.copy(scanning = true, errorMessage = null) }
            val result = runCatching {
                scanner.scan(
                    settings = _state.value.settings,
                    hasMediaStorePermission = hasMediaStorePermission,
                    previousEntries = _state.value.entries
                )
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                logger.e(TAG, "本地音乐扫描异常", error)
                LocalScanResult(
                    entries = _state.value.entries,
                    updatedSafFolders = _state.value.settings.safFolders,
                    errorMessage = error.message ?: "本地媒体库读取失败"
                )
            }
            val nowMs = currentEpochMillis()
            val updatedSettings = _state.value.settings.copy(safFolders = result.updatedSafFolders)
            storage.saveSettings(updatedSettings)
            storage.saveCachedEntries(result.entries)
            storage.saveLastScanEpochMs(nowMs)
            _state.update { current ->
                rebuildDerivedState(
                    current.copy(
                        settings = updatedSettings,
                        entries = result.entries,
                        scanning = false,
                        lastScanEpochMs = nowMs,
                        errorMessage = result.errorMessage
                    )
                )
            }
        }
    }

    fun cleanupMissingTracks() {
        val cleaned = _state.value.entries.filterNot { it.isMissing }
        storage.saveCachedEntries(cleaned)
        _state.update { rebuildDerivedState(it.copy(entries = cleaned)) }
    }

    fun setTab(tab: LocalMusicTab) {
        _state.update {
            rebuildDerivedState(it.copy(activeTab = tab, selectedGroupKey = null))
        }
    }

    fun selectGroup(key: String?) {
        _state.update { it.copy(selectedGroupKey = key) }
    }

    fun toggleSearch() {
        _state.update { current ->
            val nextOpen = !current.searchOpen
            val nextQuery = if (nextOpen) current.searchQuery else ""
            rebuildDerivedState(current.copy(searchOpen = nextOpen, searchQuery = nextQuery))
        }
    }

    fun setSearchQuery(query: String) {
        _state.update { rebuildDerivedState(it.copy(searchQuery = query)) }
    }

    fun clearSearchQuery() {
        _state.update { rebuildDerivedState(it.copy(searchQuery = "")) }
    }

    fun cycleSort(): LocalMusicSort {
        val values = LocalMusicSort.entries
        val next = values[(values.indexOf(_state.value.sortBy) + 1) % values.size]
        _state.update { rebuildDerivedState(it.copy(sortBy = next)) }
        return next
    }

    fun openTrackInfo(track: Track) {
        _state.update { it.copy(infoDialogTrack = track) }
    }

    fun dismissTrackInfo() {
        _state.update { it.copy(infoDialogTrack = null) }
    }

    private companion object {
        const val TAG = "LocalMusicViewModel"
    }
}
