package com.xmusic.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.feature.settings.UpdateUiState
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.network.UpdateRoute

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateDialog(
    state: UpdateUiState,
    current: String,
    onDismiss: () -> Unit,
    onSkip: () -> Unit,
    onSelect: (UpdateRoute) -> Unit,
    onRetry: () -> Unit,
    onDownload: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    if (state.invalidSignature) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("无法验证更新来源") },
            text = { Text("版本清单的签名缺失或无效，已停止本次更新。请稍后重试。") },
            dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
            confirmButton = { Button(onClick = onRetry) { Text("重新检查") } }
        )
        return
    }
    val release = state.prompt ?: return
    var expanded by rememberSaveable(release.versionCode) { mutableStateOf(false) }
    val size = java.lang.String.format(java.util.Locale.ROOT, "%.1f", release.apk.size / 1048576.0)
    Dialog(
        onDismissRequest = { if (expanded) expanded = false else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface
        ) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("发现新版本 v${release.versionName}", style = type.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text("当前 v$current · 安装包 $size MB", style = type.bodySmall, color = colors.onSurfaceVariant)
                UpdateChangelogContent(changelog = release.changelog)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(XMusicIcons.VerifiedManifest, null, Modifier.size(17.dp), tint = colors.primary)
                    Text("版本清单签名已验证", Modifier.padding(start = 6.dp),
                        style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                RoutePicker(state.route, expanded, { expanded = true }) {
                    onSelect(it)
                    expanded = false
                }
                Spacer(Modifier.height(14.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onSkip, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("跳过此版本", color = colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("稍后提醒") }
                    Button(onClick = { onDownload(state.route.url(release.apk.url)) }, contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.align(Alignment.CenterVertically)) { Text("立即更新") }
                }
            }
        }
    }
}

@Composable
private fun UpdateChangelogContent(changelog: String) {
    val colors = MaterialTheme.colorScheme
    val entries = remember(changelog) { parseUpdateChangelogLines(changelog) }
    val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = 14.sp,
        lineHeight = 22.4.sp
    )
    val fontScale = LocalDensity.current.fontScale
    val dotTopPadding = ((22.4f * fontScale - 5f) / 2f).coerceAtLeast(4f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 12.dp)
            .heightIn(max = 236.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for (entry in entries) {
            if (entry.isBullet) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = dotTopPadding)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(colors.primary)
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = entry.text,
                        modifier = Modifier.weight(1f),
                        style = bodyStyle,
                        color = colors.onSurface
                    )
                }
            } else {
                Text(
                    text = entry.text,
                    modifier = Modifier.fillMaxWidth(),
                    style = bodyStyle,
                    color = colors.onSurface
                )
            }
        }
    }
}

@Composable
private fun RoutePicker(route: UpdateRoute, expanded: Boolean, onExpand: () -> Unit, select: (UpdateRoute) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val shape = RoundedCornerShape(16.dp)
    Text("下载线路", style = type.labelLarge, modifier = Modifier.padding(top = 18.dp, bottom = 7.dp))
    Column(Modifier.clip(shape).border(1.dp, colors.outlineVariant, shape).selectableGroup()) {
        for (item in if (expanded) UpdateRoute.entries else listOf(route)) {
            val chosen = route == item
            val action = if (expanded) Modifier.selectable(chosen, role = Role.RadioButton) { select(item) }
                else Modifier.clickable(onClickLabel = "选择下载线路", onClick = onExpand)
            Row(
                Modifier.fillMaxWidth().background(if (chosen) colors.primaryContainer else colors.surface)
                    .then(action).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val color = if (chosen) colors.onPrimaryContainer else colors.onSurface
                        Text(item.label, style = type.titleSmall, color = color)
                        if (item != UpdateRoute.OFFICIAL) {
                            Text(if (item == UpdateRoute.FAST) "推荐" else "备用",
                                Modifier.padding(start = 6.dp), color, style = type.labelSmall)
                        }
                    }
                    Text(item.host, style = type.bodySmall, color = colors.onSurfaceVariant)
                }
                if (chosen) Icon(if (expanded) XMusicIcons.Check else XMusicIcons.KeyboardArrowDown,
                    contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
    Text(if (route == UpdateRoute.OFFICIAL) "将在浏览器中从 GitHub 直接下载" else "将在浏览器中通过第三方加速服务下载",
        Modifier.padding(top = 8.dp), style = type.bodySmall, color = colors.onSurfaceVariant)
}
