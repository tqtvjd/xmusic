package com.xmusic.app.sync

import com.xmusic.app.storage.FavoriteImportSummary
import com.xmusic.app.storage.ImportedFavoriteGroup
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.storage.currentEpochMillis
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.WebDavRestoreMode
import com.xmusic.core.model.XMusicBackupPayload
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.feature.source.ScriptStorage
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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
    val pendingImport: LocalImportPending? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

/**
 * 本地备份与迁移 ViewModel：
 * - 导出：支持 XMusic 完整备份（与 WebDAV 同构）和洛雪音乐兼容歌单（.lxmc Gzip）；
 * - 导入：自动识别 XMusic 完整备份（走与 WebDAV 相同的原子恢复事务）或洛雪音乐 .lxmc / .json 文件。
 */
class LocalBackupViewModel internal constructor(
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

    private val _state = MutableStateFlow(LocalBackupUiState())
    val state: StateFlow<LocalBackupUiState> = _state.asStateFlow()

    fun setExportFormat(format: LocalExportFormat) {
        _state.update { it.copy(exportFormat = format, errorMessage = null) }
    }

    fun setIncludeScripts(include: Boolean) {
        _state.update { it.copy(includeScripts = include) }
    }

    fun setLxIncludeHistory(include: Boolean) {
        _state.update { it.copy(lxIncludeHistory = include) }
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun dismissPendingImport() {
        _state.update { it.copy(pendingImport = null) }
    }

    fun toggleLxImportListSelection(listId: String) {
        _state.update { current ->
            val pending = current.pendingImport as? LocalImportPending.LxBackup ?: return@update current
            val updated = if (listId in pending.selectedListIds) {
                pending.selectedListIds - listId
            } else {
                pending.selectedListIds + listId
            }
            current.copy(pendingImport = pending.copy(selectedListIds = updated))
        }
    }

    /**
     * 编排导出流程：在 ViewModel 协程中安全构建字节并回调平台文件保存器，异常时保证回收 isBusy。
     */
    fun exportBackup(
        onSaveFile: (suggestedFileName: String, bytes: ByteArray, onSaved: (Boolean?) -> Unit) -> Unit
    ) {
        if (_state.value.isBusy) return
        val format = _state.value.exportFormat
        clearMessage()
        setBusy(true)
        scope.launch {
            var handedOffToPicker = false
            try {
                when (val result = buildExportBytes()) {
                    is AppResult.Success -> {
                        val (bytes, summary) = result.data
                        handedOffToPicker = true
                        onSaveFile(format.suggestedFileName, bytes) { saved ->
                            when (saved) {
                                true -> reportExportResult(summary, null)
                                false -> reportExportResult(null, "保存文件失败，请重试")
                                null -> setBusy(false)
                            }
                        }
                    }
                    is AppResult.Failure -> {
                        reportExportResult(null, result.error.message)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                reportExportResult(null, "导出备份失败：${e.message ?: "未知错误"}")
            } finally {
                if (!handedOffToPicker && _state.value.isBusy) {
                    setBusy(false)
                }
            }
        }
    }

    /**
     * 按当前选定的导出格式生成待写入的字节数组与摘要提示。
     */
    suspend fun buildExportBytes(): AppResult<Pair<ByteArray, String>> = withContext(Dispatchers.Default) {
        val current = _state.value
        when (current.exportFormat) {
            LocalExportFormat.XMUSIC_BACKUP -> {
                val now = currentEpochMillis()
                val scripts = if (current.includeScripts) scriptStorage.loadAll() else emptyList()
                val activeId = if (current.includeScripts) scriptStorage.getActiveScriptId() else null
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
                runCatching {
                    val text = json.encodeToString(payload)
                    val trackCount = payload.favoriteCategories.sumOf { it.tracks.size }
                    text.encodeToByteArray() to
                        "已导出 XMusic 完整备份（${payload.favoriteCategories.size} 个分组，共 $trackCount 首曲目）"
                }.fold(
                    onSuccess = { AppResult.Success(it) },
                    onFailure = { AppResult.Failure(com.xmusic.core.model.AppError.ParseError("打包备份失败：${it.message}")) }
                )
            }
            LocalExportFormat.LX_PLAYLIST -> {
                val categories = userPrefsViewModel.favoriteCategories.value
                val loveTracks = categories.firstOrNull { it.isDefault }?.tracks.orEmpty()
                val userCategories = categories.filterNot { it.isDefault }
                val defaultTracks = if (current.lxIncludeHistory) userPrefsViewModel.listeningHistory.value else emptyList()
                val encoded = LxBackupCodec.encodeLxPlayListV2(
                    loveTracks = loveTracks,
                    userCategories = userCategories,
                    defaultTracks = defaultTracks
                )
                if (encoded.exportedTrackCount == 0 && encoded.exportedListCount == 0) {
                    return@withContext AppResult.Failure(
                        com.xmusic.core.model.AppError.ParseError("当前没有可导出的歌单或曲目")
                    )
                }
                val bytes = runCatching { gzipCompress(encoded.jsonText.encodeToByteArray()) }.getOrElse {
                    return@withContext AppResult.Failure(
                        com.xmusic.core.model.AppError.ParseError("压缩 .lxmc 文件失败：${it.message}")
                    )
                }
                val skipTip = if (encoded.skippedTrackCount > 0) {
                    "，跳过 ${encoded.skippedTrackCount} 首洛雪不支持的曲目"
                } else {
                    ""
                }
                AppResult.Success(
                    bytes to "已导出洛雪兼容歌单（${encoded.exportedListCount} 个列表，${encoded.exportedTrackCount} 首曲目$skipTip）"
                )
            }
        }
    }

    fun reportExportResult(successMessage: String?, errorMessage: String?) {
        _state.update {
            it.copy(
                isBusy = false,
                statusMessage = successMessage,
                errorMessage = errorMessage
            )
        }
    }

    fun setBusy(busy: Boolean) {
        _state.update { it.copy(isBusy = busy) }
    }

    /**
     * 解析用户选择的导入文件字节（自动识别 Gzip .lxmc 与明文 .json，自动区分 XMusic 备份与洛雪导出）。
     */
    fun inspectImportBytes(rawBytes: ByteArray) {
        if (_state.value.isBusy) return
        if (rawBytes.isEmpty()) {
            _state.update { it.copy(errorMessage = "所选文件为空") }
            return
        }
        if (rawBytes.size > MAX_IMPORT_RAW_BYTES) {
            _state.update { it.copy(errorMessage = "文件过大（超过 16 MB 上限）") }
            return
        }
        _state.update { it.copy(isBusy = true, statusMessage = null, errorMessage = null, pendingImport = null) }
        scope.launch {
            val pending = withContext(Dispatchers.Default) {
                parseImportBytesInternal(rawBytes)
            }
            when (pending) {
                is AppResult.Success -> _state.update {
                    it.copy(isBusy = false, pendingImport = pending.data)
                }
                is AppResult.Failure -> _state.update {
                    it.copy(isBusy = false, errorMessage = pending.error.message)
                }
            }
        }
    }

    internal fun parseImportBytesInternal(rawBytes: ByteArray): AppResult<LocalImportPending> {
        val plainBytes = if (isGzipBytes(rawBytes)) {
            gzipDecompress(rawBytes, MAX_IMPORT_DECOMPRESSED_BYTES)
                ?: return AppResult.Failure(
                    com.xmusic.core.model.AppError.ParseError("无法解压 .lxmc 文件或解压体积超出安全上限")
                )
        } else {
            rawBytes
        }
        val text = runCatching { plainBytes.decodeToString() }.getOrElse {
            return AppResult.Failure(com.xmusic.core.model.AppError.ParseError("文件编码无效，仅支持 UTF-8 文本或 .lxmc"))
        }

        // 1. 优先识别洛雪音乐导出格式（含显式 type 字段）
        val lxResult = LxBackupCodec.parseLxBackup(text)
        if (lxResult is AppResult.Success) {
            val preview = lxResult.data
            if (preview.lists.isEmpty()) {
                return AppResult.Failure(
                    com.xmusic.core.model.AppError.ParseError(
                        if (preview.skippedTrackCount > 0) {
                            "文件中没有可导入的在线曲目（已跳过 ${preview.skippedTrackCount} 首本地或不支持平台曲目）"
                        } else {
                            "该洛雪备份文件中没有可导入的歌单数据"
                        }
                    )
                )
            }
            return AppResult.Success(
                LocalImportPending.LxBackup(
                    preview = preview,
                    selectedListIds = preview.lists.filter { it.defaultSelected }.mapTo(LinkedHashSet()) { it.id }
                )
            )
        }

        // 2. 识别 XMusic 自身完整备份（复用 WebDavRestorePayload 校验）
        val xmusicResult = WebDavRestorePayload.decode(
            rawBody = text,
            mode = WebDavRestoreMode.MERGE,
            localDisplay = userPrefsViewModel.displayPreferences.value,
            localPlayback = userPrefsViewModel.playbackPreferences.value
        )
        if (xmusicResult is AppResult.Success) {
            val decoded = xmusicResult.data
            return AppResult.Success(
                LocalImportPending.XMusicBackup(
                    rawText = text,
                    payload = decoded.data,
                    includesDisplayPrefs = decoded.includes("displayPreferences"),
                    includesPlaybackPrefs = decoded.includes("playbackPreferences"),
                    includesScripts = decoded.data.savedScripts.isNotEmpty()
                )
            )
        }

        return AppResult.Failure(
            com.xmusic.core.model.AppError.ParseError("无法识别该备份文件，请选择 XMusic 备份（.json）或洛雪导出文件（.lxmc / .json）")
        )
    }

    /**
     * 确认执行 XMusic 完整备份恢复（复用与 WebDAV 一致的原子事务）。
     */
    fun confirmRestoreXMusicBackup(mode: WebDavRestoreMode) {
        val pending = _state.value.pendingImport as? LocalImportPending.XMusicBackup ?: return
        if (_state.value.isBusy) return
        _state.update { it.copy(isBusy = true, pendingImport = null, statusMessage = null, errorMessage = null) }
        scope.launch {
            try {
                val decoded = when (
                    val result = withContext(Dispatchers.Default) {
                        WebDavRestorePayload.decode(
                            rawBody = pending.rawText,
                            mode = mode,
                            localDisplay = userPrefsViewModel.displayPreferences.value,
                            localPlayback = userPrefsViewModel.playbackPreferences.value
                        )
                    }
                ) {
                    is AppResult.Success -> result.data
                    is AppResult.Failure -> {
                        _state.update { it.copy(errorMessage = result.error.message) }
                        return@launch
                    }
                }
                val completedAtEpochMs = currentEpochMillis()
                val commit: suspend () -> RestoreOutcome = {
                    restoreStore.commit(
                        plan = {
                            userPrefsViewModel.planRestore(
                                decoded,
                                mode,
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
                    return@launch
                }
                val cacheUpdated = try {
                    if (mode == WebDavRestoreMode.OVERWRITE && decoded.includes("playbackPreferences")) {
                        audioCacheManager.updateMaxCacheSizeBytes(
                            userPrefsViewModel.playbackPreferences.value.maxCacheSizeBytes
                        )
                    }
                    true
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    false
                }
                _state.update {
                    it.copy(
                        statusMessage = "恢复成功（${mode.displayName}）",
                        errorMessage = if (cacheUpdated) null else "缓存设置将在下次启动后生效"
                    )
                }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    /**
     * 确认执行洛雪音乐歌单安全合并导入。
     */
    fun confirmImportLxBackup() {
        val pending = _state.value.pendingImport as? LocalImportPending.LxBackup ?: return
        if (_state.value.isBusy) return
        val selected = pending.preview.lists.filter { it.id in pending.selectedListIds }
        if (selected.isEmpty()) {
            _state.update { it.copy(errorMessage = "请至少选择一个歌单进行导入") }
            return
        }
        _state.update { it.copy(isBusy = true, pendingImport = null, statusMessage = null, errorMessage = null) }
        scope.launch {
            try {
                val summary: FavoriteImportSummary? = withContext(Dispatchers.Default) {
                    userPrefsViewModel.mergeImportedFavoriteGroups(
                        selected.map { item ->
                            ImportedFavoriteGroup(
                                name = item.name,
                                tracks = item.tracks,
                                targetIsDefault = item.targetIsDefault
                            )
                        }
                    )
                }
                if (summary == null) {
                    _state.update { it.copy(errorMessage = "保存导入的歌单失败，请检查存储空间后重试") }
                } else {
                    val details = buildList {
                        if (summary.createdGroups > 0) add("新建 ${summary.createdGroups} 个分组")
                        if (summary.mergedGroups > 0) add("合并 ${summary.mergedGroups} 个分组")
                        add("新增 ${summary.addedTracks} 首曲目")
                        if (summary.duplicateTracks > 0) add("去重 ${summary.duplicateTracks} 首")
                        if (pending.preview.skippedTrackCount > 0) add("跳过 ${pending.preview.skippedTrackCount} 首不支持曲目")
                    }.joinToString("，")
                    _state.update { it.copy(statusMessage = "导入完成：$details") }
                }
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }
}
