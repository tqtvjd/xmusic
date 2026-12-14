package com.xmusic.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.network.ReleaseUpdate

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateDialog(
    release: ReleaseUpdate,
    current: String,
    onDismiss: () -> Unit,
    onSkip: () -> Unit,
    onDownload: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val size = java.lang.String.format(java.util.Locale.ROOT, "%.1f", release.apk.size / 1048576.0)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(horizontal = 24.dp).widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface
        ) {
            Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState())) {
                Text("发现新版本 v${release.versionName}", style = type.titleLarge)
                Spacer(Modifier.height(4.dp))
                Text("当前 v$current · 安装包 $size MB", style = type.bodySmall, color = colors.onSurfaceVariant)
                Text(
                    release.changelog.ifBlank { "暂无更新说明" },
                    modifier = Modifier.padding(vertical = 16.dp).heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    style = type.bodyMedium
                )
                Text("将在浏览器中从 GitHub 下载安装包", style = type.bodySmall, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onSkip, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("跳过此版本", color = colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("稍后提醒") }
                    Button(onClick = onDownload, contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.align(Alignment.CenterVertically)) { Text("立即更新") }
                }
            }
        }
    }
}
