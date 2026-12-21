package com.xmusic.app

import com.xmusic.app.storage.ImportedFavoriteGroup
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.source.ExternalPlaylistImporter
import com.xmusic.core.source.ExternalPlaylistLinkParser
import com.xmusic.feature.mine.ImportPlaylistStep
import com.xmusic.feature.mine.ImportPlaylistUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 外部平台歌单链接 / ID 导入编排 ViewModel（UDF 单向数据流，含并发取消与忙碌态 try-finally 兜底）。
 */
class ExternalPlaylistImportViewModel(
    private val importer: ExternalPlaylistImporter,
    private val userPreferencesViewModel: UserPreferencesViewModel,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(ImportPlaylistUiState())
    val state: StateFlow<ImportPlaylistUiState> = _state.asStateFlow()

    private val _lastNotice = MutableStateFlow<String?>(null)
    val lastNotice: StateFlow<String?> = _lastNotice.asStateFlow()

    private var parseJob: Job? = null

    fun open() {
        parseJob?.cancel()
        _state.value = ImportPlaylistUiState(visible = true)
    }

    fun dismiss() {
        parseJob?.cancel()
        _state.value = ImportPlaylistUiState(visible = false)
    }

    fun updateInput(text: String) {
        val currentManual = _state.value.manualPlatform
        val detected = ExternalPlaylistLinkParser.parse(text, currentManual)?.platform
        _state.update {
            it.copy(
                inputText = text,
                detectedPlatform = detected,
                errorMessage = null
            )
        }
    }

    fun selectPlatform(platform: MusicPlatform?) {
        val detected = ExternalPlaylistLinkParser.parse(_state.value.inputText, platform)?.platform
        _state.update {
            it.copy(
                manualPlatform = platform,
                detectedPlatform = detected,
                errorMessage = null
            )
        }
    }

    fun parse() {
        val current = _state.value
        if (current.isLoading) return
        val raw = current.inputText.trim()
        if (raw.isEmpty()) {
            _state.update { it.copy(errorMessage = "请粘贴公开歌单链接或歌单 ID") }
            return
        }
        parseJob?.cancel()
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        parseJob = scope.launch {
            try {
                val result = importer.importFromInput(raw, current.manualPlatform)
                ensureActive()
                when (result) {
                    is AppResult.Success -> {
                        val preview = result.data
                        _state.update {
                            it.copy(
                                isLoading = false,
                                step = ImportPlaylistStep.PREVIEW,
                                preview = preview,
                                groupNameInput = preview.name,
                                errorMessage = null
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = result.error.message.ifBlank { "解析歌单失败，请检查链接后重试" }
                            )
                        }
                    }
                }
            } finally {
                _state.update { if (it.isLoading) it.copy(isLoading = false) else it }
            }
        }
    }

    fun backToInput() {
        _state.update { it.copy(step = ImportPlaylistStep.INPUT, errorMessage = null) }
    }

    fun updateGroupName(name: String) {
        _state.update { it.copy(groupNameInput = name) }
    }

    fun confirmImport(): String? {
        val current = _state.value
        val preview = current.preview ?: return null
        val targetName = current.groupNameInput.trim().ifEmpty { preview.name }
        val summary = userPreferencesViewModel.mergeImportedFavoriteGroups(
            listOf(
                ImportedFavoriteGroup(
                    name = targetName,
                    tracks = preview.tracks,
                    targetIsDefault = false
                )
            )
        )
        if (summary == null) {
            _state.update { it.copy(errorMessage = "保存收藏分组失败，请重试") }
            return null
        }
        val notice = "已导入歌单「$targetName」（共 ${summary.addedTracks} 首）"
        _lastNotice.value = notice
        dismiss()
        return notice
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun clearNotice() {
        _lastNotice.value = null
    }
}
