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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

/**
 * WebDAV 同步 ViewModel：负责配置保存、连通性测试、数据备份打包上传与云端恢复应用。
 */
class WebDavSyncViewModel internal constructor(
    private val webDavClient: WebDavClient,
    private val prefsStorage: UserPreferencesStorage,
    private val userPrefsViewModel: UserPreferencesViewModel,
    private val playerController: AudioPlayerController,
    private val audioCacheManager: AudioCacheManager,
    private val scriptStorage: ScriptStorage,
    private val sourceViewModel: SourceViewModel,
    private val scope: CoroutineScope,
    private val restoreStore: WebDavRestoreStore
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val _state = MutableStateFlow(WebDavSyncUiState())
    val state: StateFlow<WebDavSyncUiState> = _state.asStateFlow()
    private var pendingSave: Job? = null

    init {
        scope.launch {
            val previous = prefsStorage.loadWebDavConfig()
            _state.update {
                it.copy(
                    config = previous.config,
                    isConfigLoading = false,
                    credentialsUnavailable = previous.credentialsUnavailable
                )
            }
        }
    }

    fun updateConfig(transform: (WebDavConfig) -> WebDavConfig) {
        val current = _state.value
        if (current.isConfigLoading || current.isBusy) return
        val updated = transform(current.config)
        _state.update { it.copy(config = updated, errorMessage = null) }
        if (current.credentialsUnavailable) return
        pendingSave?.cancel()
        pendingSave = scope.launch {
            if (!prefsStorage.saveWebDavConfig(updated)) {
                _state.update { it.copy(errorMessage = "无法保存 WebDAV 配置，请重试") }
            }
        }
    }

    fun recoverCredentials() {
        val current = _state.value
        if (current.isBusy || !current.credentialsUnavailable || current.config.username.isBlank()) return
        _state.update { it.copy(isBusy = true, errorMessage = null) }
        scope.launch {
            val saved = prefsStorage.saveWebDavConfig(current.config, recoverCredentials = true)
            _state.update {
                it.copy(
                    isBusy = false,
                    credentialsUnavailable = !saved,
                    errorMessage = if (saved) null else "无法保存 WebDAV 凭据，请重试"
                )
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun testConnection(allowInsecureHttp: Boolean) {
        val config = _state.value.config
        if (!canSync()) return
        scope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            try {
                when (val res = webDavClient.testConnection(config, allowInsecureHttp)) {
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
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun backupNow(allowInsecureHttp: Boolean) {
        val config = _state.value.config
        if (!canSync()) return
        if (!config.isConfigured) {
            _state.update { it.copy(errorMessage = "请先填写 WebDAV 服务器地址和用户名") }
            return
        }
        scope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
            try {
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

                val content = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    runCatching { json.encodeToString(payload) }
                }.getOrElse { error ->
                    _state.update {
                        it.copy(isBusy = false, errorMessage = "打包备份数据失败：${error.message}")
                    }
                    return@launch
                }

                when (
                    val res = webDavClient.uploadFile(
                        config = config,
                        fileName = XMusicBackupPayload.BACKUP_FILE_NAME,
                        content = content,
                        allowInsecureHttp = allowInsecureHttp
                    )
                ) {
                    is AppResult.Success -> {
                        val updatedConfig = config.copy(lastBackupTimeMs = now)
                        pendingSave?.join()
                        val saved = prefsStorage.saveWebDavConfig(updatedConfig)
                        _state.update {
                            it.copy(
                                config = updatedConfig,
                                isBusy = false,
                                statusMessage = "备份成功：已同步收藏、偏好与进度到云端",
                                errorMessage = if (saved) null else "无法保存本次备份时间"
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update {
                            it.copy(isBusy = false, errorMessage = res.error.message)
                        }
                    }
                }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun restoreNow(mode: WebDavRestoreMode, allowInsecureHttp: Boolean) {
        val config = _state.value.config
        if (!canSync()) return
        if (!config.isConfigured) {
            _state.update { it.copy(errorMessage = "请先填写 WebDAV 服务器地址和用户名") }
            return
        }
        _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null) }
        scope.launch {
            try {
                restore(config, mode, allowInsecureHttp)
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    private suspend fun restore(config: WebDavConfig, mode: WebDavRestoreMode, allowInsecureHttp: Boolean) {
        val raw = when (
            val res = webDavClient.downloadFile(config, XMusicBackupPayload.BACKUP_FILE_NAME, allowInsecureHttp)
        ) {
            is AppResult.Failure -> {
                _state.update { it.copy(errorMessage = res.error.message) }
                return
            }
            is AppResult.Success -> res.data
        }

        val decoded = when (
            val result = withContext(Dispatchers.Default) {
                WebDavRestorePayload.decode(
                    rawBody = raw,
                    mode = mode,
                    localDisplay = userPrefsViewModel.displayPreferences.value,
                    localPlayback = userPrefsViewModel.playbackPreferences.value
                )
            }
        ) {
            is AppResult.Success -> result.data
            is AppResult.Failure -> {
                _state.update { it.copy(errorMessage = result.error.message) }
                return
            }
        }
        val completedAtEpochMs = currentEpochMillis()
        val commit: suspend () -> RestoreOutcome = {
            restoreStore.commit(
                plan = {
                    userPrefsViewModel.planRestore(
                        decoded, mode,
                        replaceSnapshot = mode == WebDavRestoreMode.OVERWRITE ||
                            (playerController.state.value.queue.isEmpty() &&
                                prefsStorage.loadPlaybackSnapshot()?.queue.isNullOrEmpty()),
                        completedAtEpochMs = completedAtEpochMs
                    )
                },
                publishPreferences = userPrefsViewModel::publishRestore,
                publishPlayback = { playerController.restoreSnapshot(it, autoPlay = false) }
            )
        }
        val outcome = if (decoded.data.savedScripts.isEmpty()) commit() else {
            sourceViewModel.reloadAfterRestore(commit) { it == RestoreOutcome.COMMITTED }
        }
        if (outcome != RestoreOutcome.COMMITTED) {
            val message = when (outcome) {
                RestoreOutcome.RECOVERY_REQUIRED -> "恢复未完成，请重启应用后重试"
                else -> "恢复失败，已保留原有数据"
            }
            _state.update { it.copy(errorMessage = message) }
            return
        }

        val cacheUpdated = try {
            if (mode == WebDavRestoreMode.OVERWRITE && decoded.includes("playbackPreferences")) {
                audioCacheManager.updateMaxCacheSizeBytes(userPrefsViewModel.playbackPreferences.value.maxCacheSizeBytes)
            }
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
        _state.update {
            it.copy(
                config = config.copy(lastRestoreTimeMs = completedAtEpochMs),
                statusMessage = "恢复成功（${mode.displayName}）",
                errorMessage = if (cacheUpdated) null else "缓存设置将在下次启动后生效"
            )
        }
    }

    private fun canSync(): Boolean = _state.value.let {
        !it.isBusy && !it.isConfigLoading && !it.credentialsUnavailable
    }
}
