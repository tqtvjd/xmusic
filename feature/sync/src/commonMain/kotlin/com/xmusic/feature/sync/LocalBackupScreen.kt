package com.xmusic.feature.sync

import com.xmusic.core.designsystem.component.XMusicResultDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.feature.sync.LocalBackupUiState
import com.xmusic.feature.sync.LocalExportFormat
import com.xmusic.feature.sync.LocalImportPending
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.WebDavRestoreMode

/**
 * 本地导入与导出三级页面：支持 XMusic 完整备份/恢复，以及洛雪音乐（LX Music）歌单双向兼容。
 */
@Composable
fun LocalBackupScreen(
    state: LocalBackupUiState,
    onBack: () -> Unit,
    onSelectExportFormat: (LocalExportFormat) -> Unit,
    onIncludeScriptsChange: (Boolean) -> Unit,
    onLxIncludeHistoryChange: (Boolean) -> Unit,
    onExportClick: () -> Unit,
    onPickImportFileClick: () -> Unit,
    onToggleLxListSelection: (String) -> Unit,
    onConfirmRestoreXMusic: (WebDavRestoreMode) -> Unit,
    onConfirmImportLx: () -> Unit,
    onDismissPendingImport: () -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.isExportFeedback && !state.isBusy) {
        val message = listOfNotNull(state.statusMessage, state.errorMessage).joinToString("\n")
        if (message.isNotBlank()) {
            XMusicResultDialog(
                if (state.statusMessage != null) "导入成功" else "导入失败",
                message,
                onDismissMessage
            )
        }
    }
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            val headerInk = LocalFestivalSkin.current?.color("header.foreground")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .secondaryHeader(art = "headerLite")
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回设置",
                        tint = headerInk ?: androidx.compose.material3.LocalContentColor.current
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回设置",
                    style = MaterialTheme.typography.titleMedium,
                    color = headerInk ?: MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg)
            ) {
                Text(
                    text = "本地导入与导出",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )

                val feedbackMessage = state.errorMessage ?: state.statusMessage
                if (state.isExportFeedback && !feedbackMessage.isNullOrBlank()) {
                    val isError = state.errorMessage != null
                    Surface(
                        shape = RoundedCornerShape(XMusicRadius.md),
                        color = if (isError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Text(
                            text = feedbackMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                Text(
                    text = "导出备份",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp, start = 4.dp)
                )

                Surface(
                    shape = RoundedCornerShape(XMusicRadius.lg),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LocalExportFormat.entries.forEach { format ->
                                val selected = state.exportFormat == format
                                val shape = RoundedCornerShape(12.dp)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 42.dp)
                                        .xmusicChoice(selected, shape, MaterialTheme.colorScheme)
                                        .clickable(enabled = !state.isBusy) {
                                            onSelectExportFormat(format)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = format.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (state.exportFormat == LocalExportFormat.XMUSIC_BACKUP) {
                            Text(
                                text = "与 WebDAV 云端备份同构，包含收藏分组、收藏歌单、试听记录、显示与播放偏好及播放进度。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "备份包含已导入音源脚本",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "勾选后将一并导出自定义 .js 音源脚本",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.includeScripts,
                                    onCheckedChange = onIncludeScriptsChange,
                                    enabled = !state.isBusy
                                )
                            }
                        } else {
                            Text(
                                text = "导出标准 LX Music v2 格式（.lxmc），可直接导入洛雪音乐桌面版或移动版。不支持的平台（如汽水音乐）将自动跳过。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "包含试听记录（映射为试听列表）",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "默认仅导出「默认收藏」与自定义收藏分组",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = state.lxIncludeHistory,
                                    onCheckedChange = onLxIncludeHistoryChange,
                                    enabled = !state.isBusy
                                )
                            }
                        }

                        Button(
                            onClick = onExportClick,
                            enabled = !state.isBusy,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            if (state.isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = if (state.exportFormat == LocalExportFormat.XMUSIC_BACKUP) {
                                    "导出完整备份"
                                } else {
                                    "导出洛雪歌单"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "导入恢复",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp, start = 4.dp)
                )

                Surface(
                    shape = RoundedCornerShape(XMusicRadius.lg),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "自动识别 XMusic 完整备份（.json）与洛雪音乐导出文件（.lxmc / .json），导入前将展示预览确认，不会静默覆盖本地数据。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onPickImportFileClick,
                            enabled = !state.isBusy,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            Text(
                                text = "选择文件导入",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }

    when (val pending = state.pendingImport) {
        is LocalImportPending.XMusicBackup -> {
            XMusicLocalRestoreDialog(
                pending = pending,
                onDismiss = onDismissPendingImport,
                onConfirm = onConfirmRestoreXMusic
            )
        }
        is LocalImportPending.LxBackup -> {
            LxImportPreviewDialog(
                pending = pending,
                onToggleList = onToggleLxListSelection,
                onDismiss = onDismissPendingImport,
                onConfirm = onConfirmImportLx
            )
        }
        null -> Unit
    }
}

@Composable
private fun XMusicLocalRestoreDialog(
    pending: LocalImportPending.XMusicBackup,
    onDismiss: () -> Unit,
    onConfirm: (WebDavRestoreMode) -> Unit
) {
    var selectedMode by remember(pending) { mutableStateOf(WebDavRestoreMode.MERGE) }
    val summary = buildList {
        add("${pending.payload.favoriteCategories.size} 个收藏分组（${pending.totalTracks} 首曲目）")
        if (pending.payload.favoriteSongLists.isNotEmpty()) {
            add("${pending.payload.favoriteSongLists.size} 个收藏歌单")
        }
        if (pending.payload.listeningHistory.isNotEmpty()) {
            add("${pending.payload.listeningHistory.size} 条试听记录")
        }
        if (pending.includesDisplayPrefs || pending.includesPlaybackPrefs) {
            add("应用偏好设置")
        }
        if (pending.includesScripts) {
            add("${pending.payload.savedScripts.size} 个音源脚本")
        }
    }.joinToString(" · ")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "确认恢复 XMusic 备份",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "已识别 XMusic 完整备份：$summary",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                WebDavRestoreMode.entries.forEach { mode ->
                    val selected = selectedMode == mode
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .selectable(selected, role = Role.RadioButton) { selectedMode = mode }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (mode) {
                                    WebDavRestoreMode.MERGE -> "保留本地数据，将收藏与历史记录去重合并。"
                                    WebDavRestoreMode.OVERWRITE -> "用备份完全替换本地收藏、历史与偏好设置。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedMode) },
                shape = CircleShape
            ) {
                Text("开始恢复", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun LxImportPreviewDialog(
    pending: LocalImportPending.LxBackup,
    onToggleList: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val selectedTrackCount = pending.preview.lists
        .filter { it.id in pending.selectedListIds }
        .sumOf { it.tracks.size }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = "导入${pending.preview.backupTypeLabel}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "将以安全合并模式导入所选歌单（同名分组去重追加，不会清空本地数据）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                pending.preview.lists.forEach { item ->
                    val checked = item.id in pending.selectedListIds
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (checked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                            .toggleable(checked, role = Role.Checkbox) { onToggleList(item.id) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.tracks.size} 首曲目" +
                                    if (item.targetIsDefault) " · 合并入默认收藏" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (checked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (pending.preview.skippedTrackCount > 0) {
                    Text(
                        text = "已自动跳过 ${pending.preview.skippedTrackCount} 首本地文件或不支持平台的曲目。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = pending.selectedListIds.isNotEmpty(),
                shape = CircleShape
            ) {
                Text("导入 ($selectedTrackCount 首)", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
