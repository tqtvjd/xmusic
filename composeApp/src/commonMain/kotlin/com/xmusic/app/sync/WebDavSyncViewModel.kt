package com.xmusic.app.sync

import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.storage.currentEpochMillis
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.WebDavConfig
import com.xmusic.core.model.WebDavRestoreMode
import com.xmusic.core.model.XMusicBackupPayload
import com.xmusic.core.network.WebDavClient
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.feature.source.ScriptStorage
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * WebDAV 云端同步界面不可变状态。
 */
data class WebDavSyncUiState(
    val config: WebDavConfig = WebDavConfig(),
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * WebDAV 同步 ViewModel：负责配置保存、连通性测试、数据备份打包上传与云端恢复应用。
 */
class WebDavSyncViewModel(
    private val webDavClient: WebDavClient,
    private val prefsStorage: UserPreferencesStorage,
    private val userPrefsViewModel: UserPreferencesViewModel,
    private val playerController: AudioPlayerController,
    private val audioCacheManager: AudioCacheManager,
    private val scriptStorage: ScriptStorage,
    private val sourceViewModel: SourceViewModel,
    private val scope: CoroutineScope
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _state = MutableStateFlow(
        WebDavSyncUiState(config = prefsStorage.loadWebDavConfig())
    )
    val state: StateFlow<WebDavSyncUiState> = _state.asStateFlow()

    fun updateConfig(transform: (WebDavConfig) -> WebDavConfig) {
        _state.update { current ->
            val updated = transform(current.config)
            prefsStorage.saveWebDavConfig(updated)
            current.copy(config = updated, errorMessage = null)
        }
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun testConnection() {
        val config = _state.value.config
        if (_state.value.isBusy) return
        scope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            when (val res = webDavClient.testConnection(config)) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(isBusy = false, statusMessage = "连接成功，WebDAV 服务器可用")
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(isBusy = false, errorMessage = res.error.message)
                    }
                }
            }
        }
    }

    fun backupNow() {
        val config = _state.value.config
        if (_state.value.isBusy) return
        if (!config.isConfigured) {
            _state.update { it.copy(errorMessage = "请先填写 WebDAV 服务器地址和用户名") }
            return
        }
        scope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            val now = currentEpochMillis()
            val scripts = if (config.includeScripts) scriptStorage.loadAll() else emptyList()
            val activeId = if (config.includeScripts) scriptStorage.getActiveScriptId() else null
            val snapshot = playerController.captureSnapshot().takeIf { it.queue.isNotEmpty() }

            val payload = XMusicBackupPayload(
                schemaVersion = XMusicBackupPayload.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = now,
                displayPreferences = userPrefsViewModel.displayPreferences.value,
                playbackPreferences = userPrefsViewModel.playbackPreferences.value,
                favoriteCategories = userPrefsViewModel.favoriteCategories.value,
                favoriteSongLists = userPrefsViewModel.favoriteSongLists.value,
                listeningHistory = userPrefsViewModel.listeningHistory.value,
                playbackSnapshot = snapshot,
                savedScripts = scripts,
                activeScriptId = activeId
            )

            val content = runCatching { json.encodeToString(payload) }.getOrElse { error ->
                _state.update {
                    it.copy(isBusy = false, errorMessage = "打包备份数据失败：${error.message}")
                }
                return@launch
            }

            when (
                val res = webDavClient.uploadFile(
                    config = config,
                    fileName = XMusicBackupPayload.BACKUP_FILE_NAME,
                    content = content
                )
            ) {
                is AppResult.Success -> {
                    val updatedConfig = config.copy(lastBackupTimeMs = now)
                    prefsStorage.saveWebDavConfig(updatedConfig)
                    _state.update {
                        it.copy(
                            config = updatedConfig,
                            isBusy = false,
                            statusMessage = "备份成功：已同步收藏、偏好与进度到云端"
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(isBusy = false, errorMessage = res.error.message)
                    }
                }
            }
        }
    }

    fun restoreNow(mode: WebDavRestoreMode) {
        val config = _state.value.config
        if (_state.value.isBusy) return
        if (!config.isConfigured) {
            _state.update { it.copy(errorMessage = "请先填写 WebDAV 服务器地址和用户名") }
            return
        }
        scope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            val raw = when (
                val res = webDavClient.downloadFile(config, XMusicBackupPayload.BACKUP_FILE_NAME)
            ) {
                is AppResult.Failure -> {
                    _state.update { it.copy(isBusy = false, errorMessage = res.error.message) }
                    return@launch
                }
                is AppResult.Success -> res.data
            }

            val payload = runCatching {
                json.decodeFromString<XMusicBackupPayload>(raw)
            }.getOrElse { error ->
                _state.update {
                    it.copy(isBusy = false, errorMessage = "解析云端备份文件失败：${error.message}")
                }
                return@launch
            }

            if (payload.schemaVersion > XMusicBackupPayload.CURRENT_SCHEMA_VERSION) {
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "云端备份版本（v${payload.schemaVersion}）高于当前应用版本，请升级后恢复"
                    )
                }
                return@launch
            }

            userPrefsViewModel.applyRestoredData(
                displayPreferences = payload.displayPreferences,
                playbackPreferences = payload.playbackPreferences,
                favoriteCategories = payload.favoriteCategories,
                listeningHistory = payload.listeningHistory,
                mode = mode,
                favoriteSongLists = payload.favoriteSongLists
            )
            audioCacheManager.updateMaxCacheSizeBytes(payload.playbackPreferences.maxCacheSizeBytes)

            val restoredSnapshot = payload.playbackSnapshot
            if (restoredSnapshot != null && restoredSnapshot.queue.isNotEmpty()) {
                val shouldRestoreSnapshot = mode == WebDavRestoreMode.OVERWRITE ||
                    playerController.state.value.queue.isEmpty()
                if (shouldRestoreSnapshot) {
                    prefsStorage.savePlaybackSnapshot(restoredSnapshot)
                    playerController.restoreSnapshot(restoredSnapshot, autoPlay = false)
                }
            }

            if (payload.savedScripts.isNotEmpty()) {
                if (mode == WebDavRestoreMode.OVERWRITE) {
                    val existing = scriptStorage.loadAll()
                    for (old in existing) {
                        scriptStorage.delete(old.id)
                    }
                }
                for (script in payload.savedScripts) {
                    scriptStorage.save(script)
                }
                if (payload.activeScriptId != null) {
                    scriptStorage.setActiveScriptId(payload.activeScriptId)
                }
                sourceViewModel.reloadFromStorage()
            }

            val now = currentEpochMillis()
            val updatedConfig = config.copy(lastRestoreTimeMs = now)
            prefsStorage.saveWebDavConfig(updatedConfig)
            _state.update {
                it.copy(
                    config = updatedConfig,
                    isBusy = false,
                    statusMessage = "恢复成功（${mode.displayName}）"
                )
            }
        }
    }
}
