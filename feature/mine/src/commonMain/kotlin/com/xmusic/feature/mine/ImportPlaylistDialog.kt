package com.xmusic.feature.mine

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.ImportedExternalPlaylist
import com.xmusic.core.model.MusicPlatform

/**
 * 外部平台歌单导入步骤。
 */
enum class ImportPlaylistStep {
    INPUT,
    PREVIEW
}

/**
 * 外部平台歌单链接 / ID 导入弹窗不可变状态。
 */
data class ImportPlaylistUiState(
    val visible: Boolean = false,
    val step: ImportPlaylistStep = ImportPlaylistStep.INPUT,
    val inputText: String = "",
    val manualPlatform: MusicPlatform? = null,
    val detectedPlatform: MusicPlatform? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val preview: ImportedExternalPlaylist? = null,
    val groupNameInput: String = ""
)

private val IMPORT_PLATFORMS = listOf(
    MusicPlatform.WY,
    MusicPlatform.TX,
    MusicPlatform.KW,
    MusicPlatform.KG,
    MusicPlatform.MG,
    MusicPlatform.QS
)

/**
 * 外部平台歌单链接 / ID 导入居中弹窗（24dp 圆角两步式）。
 */
@Composable
fun ImportPlaylistDialog(
    state: ImportPlaylistUiState,
    showOriginalPlatformName: Boolean,
    onInputChange: (String) -> Unit,
    onSelectPlatform: (MusicPlatform?) -> Unit,
    onParse: () -> Unit,
    onBackToInput: () -> Unit,
    onGroupNameChange: (String) -> Unit,
    onConfirmImport: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.visible) return
    val colors = MaterialTheme.colorScheme

    Dialog(
        onDismissRequest = { if (!state.isLoading) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.step == ImportPlaylistStep.PREVIEW) "确认导入歌单" else "导入外部歌单",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { if (!state.isLoading) onDismiss() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭导入弹窗",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (state.step == ImportPlaylistStep.PREVIEW && state.preview != null) {
                    ImportPlaylistPreviewContent(
                        preview = state.preview,
                        groupNameInput = state.groupNameInput,
                        showOriginalPlatformName = showOriginalPlatformName,
                        onGroupNameChange = onGroupNameChange,
                        onBackToInput = onBackToInput,
                        onConfirmImport = onConfirmImport
                    )
                } else {
                    ImportPlaylistInputContent(
                        state = state,
                        showOriginalPlatformName = showOriginalPlatformName,
                        onInputChange = onInputChange,
                        onSelectPlatform = onSelectPlatform,
                        onParse = onParse,
                        onDismiss = onDismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportPlaylistInputContent(
    state: ImportPlaylistUiState,
    showOriginalPlatformName: Boolean,
    onInputChange: (String) -> Unit,
    onSelectPlatform: (MusicPlatform?) -> Unit,
    onParse: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }

    Text(
        text = "粘贴小云音乐、小企音乐、小蜗音乐、小枸音乐、小咪音乐、小汽音乐的公开歌单分享文案、链接或纯歌单 ID",
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = colors.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(10.dp))

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .border(
                width = 1.5.dp,
                color = if (focused) colors.primary else colors.surfaceContainer,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (state.inputText.isEmpty()) {
            Text(
                text = "例如：分享歌单「通勤循环」https://music.163.com/playlist?id=24381616",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.onSurfaceVariant.copy(alpha = 0.54f)
            )
        }
        BasicTextField(
            value = state.inputText,
            onValueChange = onInputChange,
            enabled = !state.isLoading,
            textStyle = TextStyle(
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.onSurface
            ),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .onFocusChanged { focused = it.isFocused }
        )
    }

    if (state.detectedPlatform != null || state.inputText.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (state.detectedPlatform != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.primaryContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "✓ 已识别：${state.detectedPlatform.resolveDisplayName(showOriginalPlatformName)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            if (state.inputText.isNotEmpty() && !state.isLoading) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainer,
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .clickable { onInputChange("") }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "清空",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ImportPlatformChip(
            label = "自动识别",
            selected = state.manualPlatform == null,
            onClick = { if (!state.isLoading) onSelectPlatform(null) }
        )
        IMPORT_PLATFORMS.forEach { platform ->
            ImportPlatformChip(
                label = platform.resolveDisplayName(showOriginalPlatformName),
                selected = state.manualPlatform == platform,
                onClick = { if (!state.isLoading) onSelectPlatform(platform) }
            )
        }
    }

    if (!state.errorMessage.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.error.copy(alpha = 0.12f))
                .padding(horizontal = 11.dp, vertical = 8.dp)
        ) {
            Text(
                text = state.errorMessage,
                fontSize = 12.sp,
                color = colors.error
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            modifier = Modifier
                .height(38.dp)
                .clip(CircleShape)
                .clickable(enabled = !state.isLoading, onClick = onDismiss)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "取消",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = onParse,
            enabled = !state.isLoading && state.inputText.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier.height(38.dp)
        ) {
            if (state.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.onPrimary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("解析中…", fontSize = 13.sp)
            } else {
                Text("解析歌单", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ImportPlaylistPreviewContent(
    preview: ImportedExternalPlaylist,
    groupNameInput: String,
    showOriginalPlatformName: Boolean,
    onGroupNameChange: (String) -> Unit,
    onBackToInput: () -> Unit,
    onConfirmImport: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var nameFocused by remember { mutableStateOf(false) }
    val previewTracks = remember(preview.tracks) { preview.tracks.take(4) }
    val remainCount = (preview.tracks.size - previewTracks.size).coerceAtLeast(0)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            XMusicCoverImage(
                coverUrl = preview.coverUrl,
                contentDescription = preview.name,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(52.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preview.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = preview.platform.resolveDisplayName(showOriginalPlatformName),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                    }
                    Text(
                        text = if (preview.truncated) {
                            "已读取 ${preview.tracks.size} 首（上限）"
                        } else {
                            "共 ${preview.tracks.size} 首歌曲"
                        },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }

    Spacer(modifier = Modifier.height(10.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            previewTracks.forEachIndexed { idx, track ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${idx + 1}",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.width(16.dp)
                    )
                    Text(
                        text = track.name,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Text(
                        text = "- ${track.artist}",
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            if (remainCount > 0) {
                Text(
                    text = "以及其余 $remainCount 首歌曲…",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant.copy(alpha = 0.78f)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "导入后的收藏分组名称",
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = colors.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(6.dp))
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainer)
            .border(
                width = 1.5.dp,
                color = if (nameFocused) colors.primary else colors.surfaceContainer,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (groupNameInput.isEmpty()) {
            Text(
                text = preview.name,
                fontSize = 13.sp,
                color = colors.onSurfaceVariant.copy(alpha = 0.54f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = groupNameInput,
            onValueChange = onGroupNameChange,
            singleLine = true,
            textStyle = TextStyle(fontSize = 13.sp, color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { nameFocused = it.isFocused }
        )
    }

    Spacer(modifier = Modifier.height(14.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            modifier = Modifier
                .height(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onBackToInput)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "上一步",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Button(
            onClick = onConfirmImport,
            shape = CircleShape,
            modifier = Modifier.height(38.dp)
        ) {
            Text(
                text = "导入为分组 (${preview.tracks.size}首)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ImportPlatformChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainer,
        border = if (selected) BorderStroke(1.2.dp, colors.primary) else null,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
