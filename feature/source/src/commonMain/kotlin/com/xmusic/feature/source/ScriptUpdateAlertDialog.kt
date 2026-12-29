package com.xmusic.feature.source

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xmusic.core.model.ScriptUpdateAlert

/**
 * 自定义音源脚本主动推送的更新提示弹窗（对应 LX `EVENT_NAMES.updateAlert`）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptUpdateAlertDialog(
    alert: ScriptUpdateAlert,
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val updateUrl = alert.updateUrl?.takeIf { it.isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "音源更新提示",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "来自「${alert.scriptName.ifBlank { "自定义音源" }}」",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = alert.log,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                )
                if (updateUrl != null) {
                    Text(
                        text = "更新地址：$updateUrl",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(if (updateUrl != null) "稍后" else "知道了")
                }
                if (updateUrl != null) {
                    TextButton(onClick = { onOpenUrl(updateUrl) }) {
                        Text("前往查看")
                    }
                }
            }
        }
    )
}
