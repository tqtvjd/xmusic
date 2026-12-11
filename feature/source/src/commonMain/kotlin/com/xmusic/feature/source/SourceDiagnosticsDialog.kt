package com.xmusic.feature.source

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.script.LxScriptFailureKind
import com.xmusic.core.script.LxScriptFailureStage

@Composable
internal fun SourceLoadIndicator(status: SourceLoadStatus) {
    val color = when (status) {
        SourceLoadStatus.NOT_LOADED -> MaterialTheme.colorScheme.onSurfaceVariant
        SourceLoadStatus.LOADING, SourceLoadStatus.READY -> MaterialTheme.colorScheme.primary
        SourceLoadStatus.FAILED -> MaterialTheme.colorScheme.error
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).background(color, CircleShape))
        Text(status.label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
internal fun SourceDiagnosticsDialog(
    script: ScriptMeta,
    diagnostic: SourceDiagnostics,
    onCheckHealth: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints {
            SourceDiagnosticsContent(
                script, diagnostic, onCheckHealth, onDismiss,
                modifier = Modifier.widthIn(max = 410.dp).fillMaxWidth(0.88f)
                    .heightIn(max = minOf(maxHeight * 0.72f, 590.dp))
            )
        }
    }
}

@Composable
private fun SourceDiagnosticsContent(
    script: ScriptMeta,
    diagnostic: SourceDiagnostics,
    onCheckHealth: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(XMusicRadius.lg),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("诊断与日志", style = MaterialTheme.typography.titleMedium)
                    Text(
                        listOf(script.name, script.version.takeIf { it.isNotBlank() }?.let { "v$it" })
                            .filterNotNull().joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(XMusicIcons.Close, contentDescription = "关闭诊断")
                }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SourceLoadIndicator(diagnostic.loadStatus)
                SourceRuntimeSection(diagnostic)
                Column(
                    Modifier.diagnosticsSection().semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("健康检查", style = MaterialTheme.typography.titleSmall)
                    val health = diagnostic.health
                    if (health == null) {
                        Text("尚未检查", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        SourceCheckRow("脚本初始化", health.initialization)
                        SourceCheckRow("网络连通性", health.connectivity)
                    }
                    Button(
                        onClick = onCheckHealth,
                        enabled = health?.running != true && diagnostic.loadStatus != SourceLoadStatus.LOADING
                    ) {
                        Text(when {
                            health?.running == true -> "检查中…"
                            health != null -> "重新检查"
                            else -> "开始检查"
                        })
                    }
                }
                Column(Modifier.diagnosticsSection(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("最近报错", style = MaterialTheme.typography.titleSmall)
                    val errors = listOfNotNull(diagnostic.recentError, diagnostic.health?.error)
                    if (errors.isEmpty()) {
                        Text("暂无报错", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    errors.forEach { error -> SourceRecentError(error) }
                }
            }
        }
    }
}

@Composable
private fun SourceRuntimeSection(diagnostic: SourceDiagnostics) {
    val runtime = diagnostic.runtime
    Column(
        Modifier.diagnosticsSection().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("最近一次运行", style = MaterialTheme.typography.titleSmall)
        if (runtime == null && diagnostic.loadStatus == SourceLoadStatus.NOT_LOADED) {
            Text("尚未运行", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val initFailure = runtime?.failure?.takeIf { it.stage == LxScriptFailureStage.INITIALIZATION }
        val initialization = when {
            initFailure?.kind == LxScriptFailureKind.TIMEOUT -> "初始化超时"
            initFailure != null -> "初始化失败"
            runtime?.initElapsedMs != null -> "加载成功"
            else -> diagnostic.loadStatus.label
        }
        SourceCheckRow("脚本初始化", SourceCheckResult(
            initialization, runtime?.initElapsedMs, initFailure != null || diagnostic.loadStatus == SourceLoadStatus.FAILED
        ))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        val requestFailure = runtime?.failure?.takeIf { it.stage == LxScriptFailureStage.REQUEST }
        val resolution = when {
            requestFailure != null -> requestFailure.kind.label
            runtime?.lastResolveElapsedMs != null -> "已解析"
            else -> "未执行"
        }
        SourceCheckRow("播放地址解析", SourceCheckResult(resolution, runtime?.lastResolveElapsedMs, requestFailure != null))
    }
}

@Composable
private fun Modifier.diagnosticsSection(): Modifier = fillMaxWidth()
    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(XMusicRadius.md))
    .padding(horizontal = 12.dp, vertical = 10.dp)

@Composable
private fun SourceCheckRow(title: String, result: SourceCheckResult) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        Text(
            text = result.elapsedMs?.let { "${result.label} · $it\u00A0毫\u2060秒" } ?: result.label,
            modifier = Modifier.weight(1.9f),
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            color = if (result.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SourceRecentError(error: SourceDiagnosticError) {
    var expanded by remember(error) { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(XMusicRadius.sm), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "收起堆栈" else "展开堆栈") {
                        expanded = !expanded
                    }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    if (expanded) XMusicIcons.KeyboardArrowDown else XMusicIcons.KeyboardArrowRight,
                    null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(error.stage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    Text(error.message, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (expanded) {
                HorizontalDivider()
                SelectionContainer {
                    Text(
                        error.stack ?: "暂无堆栈信息",
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                    )
                }
            }
        }
    }
}
