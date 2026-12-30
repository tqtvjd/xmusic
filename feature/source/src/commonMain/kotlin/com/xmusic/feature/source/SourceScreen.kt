package com.xmusic.feature.source

import com.xmusic.core.designsystem.component.XMusicResultDialog
import com.xmusic.core.designsystem.component.XMusicMoreMenu
import com.xmusic.core.designsystem.component.XMusicMenuItem
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.theme.SettingsNavigationTitle
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicQualityBadge
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.component.secondaryContentTop
import com.xmusic.core.designsystem.theme.skinCardShadow
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.ScriptMeta
import kotlinx.coroutines.delay

/**
 * 自定义音源管理全屏三级页面（单标题栏 + 3 列导入操作卡片 + 激活态高亮脚本列表）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceScreen(
    state: SourceUiState,
    onBack: () -> Unit = {},
    onPickLocalFile: () -> Unit,
    onImportFromUrl: (String) -> Unit,
    onImportFromContent: (String) -> Unit,
    onActivateScript: (String) -> Unit,
    onDeleteScript: (String) -> Unit,
    onDismissMessage: () -> Unit,
    onCheckHealth: (String) -> Unit,
    importHighlightToken: Long = 0L,
    modifier: Modifier = Modifier
) {
    state.errorMessage?.let { message ->
        XMusicResultDialog("音源操作失败", message, onDismissMessage)
    }
    var showUrlDialog by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var diagnosticScriptId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteScriptId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    var highlightImports by remember { mutableStateOf(false) }
    var highlightRequest by remember { mutableIntStateOf(0) }

    LaunchedEffect(importHighlightToken) {
        if (importHighlightToken > 0L) highlightRequest++
    }
    LaunchedEffect(highlightRequest) {
        if (highlightRequest == 0) return@LaunchedEffect
        listState.animateScrollToItem(0)
        highlightImports = true
        delay(1_800)
        highlightImports = false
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
                        tint = headerInk ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "自定义音源",
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    style = SettingsNavigationTitle,
                    color = headerInk ?: MaterialTheme.colorScheme.onSurface
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = secondaryContentTop(),
                    bottom = 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "支持导入 LX 自定义源脚本，脚本在本地沙箱中运行。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (state.isLoading) {
                    item(key = "loading") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                state.statusMessage?.let { msg ->
                    item(key = "status") {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer
                            ),
                            shape = RoundedCornerShape(XMusicRadius.md),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onDismissMessage) {
                                    Text("关闭")
                                }
                            }
                        }
                    }
                }

                item(key = "import_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ImportTile(
                            icon = XMusicIcons.FolderOpen,
                            label = "本地文件",
                            highlighted = highlightImports,
                            onClick = onPickLocalFile,
                            modifier = Modifier.weight(1f)
                        )
                        ImportTile(
                            icon = XMusicIcons.Link,
                            label = "URL 导入",
                            highlighted = highlightImports,
                            onClick = { showUrlDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                        ImportTile(
                            icon = XMusicIcons.Code,
                            label = "粘贴脚本",
                            highlighted = highlightImports,
                            onClick = { showPasteDialog = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item(key = "list_header") {
                    Text(
                        text = "已导入脚本 (${state.scripts.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                if (state.scripts.isEmpty()) {
                    item(key = "empty") {
                        XMusicEmptyState(
                            icon = XMusicIcons.SourceImport,
                            title = "还没有可用的音源脚本",
                            description = "XMusic 不内置音源。导入兼容 LX 的自定义源脚本（.js）后，才能搜索、解析并播放歌曲。支持本地文件、URL 或粘贴脚本。",
                            actionText = "去导入音源",
                            onAction = { highlightRequest++ },
                            iconTint = MaterialTheme.colorScheme.primary,
                            iconBackground = MaterialTheme.colorScheme.primaryContainer
                        )
                    }
                } else {
                    items(state.scripts, key = { it.id }) { script ->
                        val isActive = script.id == state.activeScriptId
                        SourceScriptCard(
                            script = script,
                            isActive = isActive,
                            loadStatus = state.diagnosticFor(script.id).loadStatus,
                            capabilityLabels = if (isActive) {
                                state.activeCapabilities.values.map { cap ->
                                    "${cap.name} · ${cap.qualities.lastOrNull() ?: "标准"}"
                                }
                            } else {
                                emptyList()
                            },
                            onActivate = { onActivateScript(script.id) },
                            onDelete = { pendingDeleteScriptId = script.id },
                            onShowDiagnostics = { diagnosticScriptId = script.id }
                        )
                    }
                }
            }
        }
    }

    state.scripts.firstOrNull { it.id == diagnosticScriptId }?.let { script ->
        SourceDiagnosticsDialog(
            script = script,
            diagnostic = state.diagnosticFor(script.id),
            onCheckHealth = { onCheckHealth(script.id) },
            onDismiss = { diagnosticScriptId = null }
        )
    }

    state.scripts.firstOrNull { it.id == pendingDeleteScriptId }?.let { target ->
        val isActive = target.id == state.activeScriptId
        val activeHint = if (isActive) {
            "该脚本当前正在使用，删除后将停止解析新曲目。"
        } else {
            "删除后需重新导入才能再次使用。"
        }
        AlertDialog(
            onDismissRequest = { pendingDeleteScriptId = null },
            title = { Text("删除音源脚本？") },
            text = { Text("将永久移除「${target.name}」。$activeHint") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteScriptId = null
                        onDeleteScript(target.id)
                    }
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteScriptId = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showUrlDialog) {
        UrlImportDialog(
            onDismiss = { showUrlDialog = false },
            onConfirm = { url ->
                showUrlDialog = false
                onImportFromUrl(url)
            }
        )
    }

    if (showPasteDialog) {
        PasteImportDialog(
            onDismiss = { showPasteDialog = false },
            onConfirm = { content ->
                showPasteDialog = false
                onImportFromContent(content)
            }
        )
    }
}

@Composable
private fun ImportTile(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val borderColor by animateColorAsState(
        targetValue = if (highlighted) colors.primary else colors.primary.copy(alpha = 0f),
        label = "importTileBorder"
    )
    val containerColor by animateColorAsState(
        targetValue = if (highlighted) colors.primaryContainer.copy(alpha = 0.35f).compositeOver(colors.surface) else colors.surface,
        label = "importTileContainer"
    )
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(XMusicRadius.md),
        border = BorderStroke(1.5.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(XMusicRadius.md))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceScriptCard(
    script: ScriptMeta,
    isActive: Boolean,
    loadStatus: SourceLoadStatus,
    capabilityLabels: List<String>,
    onActivate: () -> Unit,
    onDelete: () -> Unit,
    onShowDiagnostics: () -> Unit
) {
    val shape = RoundedCornerShape(XMusicRadius.md)
    val colors = MaterialTheme.colorScheme
    val themed = LocalFestivalSkin.current?.brushOrNull("header") != null
    Surface(
        color = if (isActive && !themed) colors.primary.copy(alpha = .06f).compositeOver(colors.surface) else colors.surface,
        shape = shape,
        border = if (isActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .35f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .skinCardShadow(shape)
            .clip(shape)
            .clickable(enabled = loadStatus != SourceLoadStatus.LOADING, onClick = onActivate)
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = script.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        script.version.takeIf { it.isNotBlank() }?.let { "v$it" },
                        script.author.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                XMusicMoreMenu("更多音源操作", 2) { dismiss ->
                    XMusicMenuItem(XMusicIcons.Info, "诊断与日志") {
                        dismiss()
                        onShowDiagnostics()
                    }
                    XMusicMenuItem(XMusicIcons.DeleteOutline, "删除脚本", MaterialTheme.colorScheme.error) {
                        dismiss()
                        onDelete()
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    capabilityLabels.forEach { label -> XMusicQualityBadge(label = label, highlighted = false) }
                    if (loadStatus == SourceLoadStatus.FAILED || loadStatus == SourceLoadStatus.LOADING) {
                        SourceLoadIndicator(loadStatus)
                    }
                }
                if (isActive && loadStatus != SourceLoadStatus.FAILED && loadStatus != SourceLoadStatus.LOADING) {
                    Row(
                        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text("已启用", fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                } else if (loadStatus != SourceLoadStatus.LOADING) {
                    TextButton(onClick = onActivate, modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)) {
                        Text(if (loadStatus == SourceLoadStatus.FAILED) "重试" else "启用")
                    }
                }
            }
        }
    }
}

@Composable
private fun UrlImportDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var urlText by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从 URL 导入音源脚本") },
        text = {
            OutlinedTextField(
                value = urlText,
                onValueChange = { urlText = it; invalid = false },
                isError = invalid,
                supportingText = if (invalid) {
                    { Text("请填写有效的 HTTP 或 HTTPS 脚本直链") }
                } else null,
                label = { Text("脚本直链 (http/https)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                enabled = urlText.isNotBlank(),
                onClick = {
                    val url = urlText.trim()
                    val host = url.substringAfter("://", "").takeWhile { it !in "/?#:" }
                    invalid = !(url.startsWith("https://") || url.startsWith("http://")) ||
                        host.isBlank() || url.any { it.isWhitespace() }
                    if (!invalid) onConfirm(url)
                }
            ) {
                Text("导入并启用")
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
private fun PasteImportDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var codeText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("粘贴音源 JS 代码") },
        text = {
            OutlinedTextField(
                value = codeText,
                onValueChange = { codeText = it },
                label = { Text("粘贴完整 LX 自定义源脚本") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(enabled = codeText.isNotBlank(), onClick = { onConfirm(codeText) }) {
                Text("导入并启用")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
