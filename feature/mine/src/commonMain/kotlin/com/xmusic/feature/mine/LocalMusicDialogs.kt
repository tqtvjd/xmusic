package com.xmusic.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalSourceType
import com.xmusic.core.model.Track
import com.xmusic.core.model.formatLocalFileSize
import com.xmusic.core.model.localFileName
import com.xmusic.core.model.localFileSizeBytes
import com.xmusic.core.model.localFolderPath
import com.xmusic.core.model.localFormatLabel
import com.xmusic.core.model.localHasEmbeddedLyric
import com.xmusic.core.model.localHasSidecarLyric
import com.xmusic.core.model.localSourceType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalScanSettingsDialog(
    settings: LocalScanSettings,
    hasMediaStorePermission: Boolean,
    onRequestMediaStorePermission: () -> Unit,
    onAddSafFolder: () -> Unit,
    onRemoveSafFolder: (String) -> Unit,
    onDismiss: () -> Unit,
    onApply: (LocalScanSettingsDraft) -> Unit
) {
    var mediaStoreEnabled by remember(settings) { mutableStateOf(settings.mediaStoreEnabled) }
    var minDurationSec by remember(settings) { mutableIntStateOf(settings.minDurationSec) }
    var hideSystemDirs by remember(settings) { mutableStateOf(settings.hideSystemDirs) }
    LaunchedEffect(hasMediaStorePermission) {
        if (hasMediaStorePermission) {
            mediaStoreEnabled = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本地扫描设置", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "配置 MediaStore 与 SAF 双轨扫描来源及短音频过滤规则。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    "扫描来源（双轨）",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable {
                            if (!mediaStoreEnabled && !hasMediaStorePermission) {
                                onRequestMediaStorePermission()
                            } else {
                                mediaStoreEnabled = !mediaStoreEnabled
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "MediaStore 设备音频库",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (hasMediaStorePermission) "自动发现设备内的音乐文件" else "未获得音频读取权限，点击授权",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Checkbox(
                        checked = mediaStoreEnabled && hasMediaStorePermission,
                        onCheckedChange = { checked ->
                            if (checked && !hasMediaStorePermission) {
                                onRequestMediaStorePermission()
                            } else {
                                mediaStoreEnabled = checked
                            }
                        }
                    )
                }

                if (settings.safFolders.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        settings.safFolders.forEach { folder ->
                            SafFolderRow(
                                folder = folder,
                                onRemove = { onRemoveSafFolder(folder.uri) }
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddSafFolder,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(XMusicIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("添加文件夹（SAF 授权）")
                }

                Text(
                    "过滤规则",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        0 to "不限制时长",
                        30 to "忽略 < 30秒",
                        60 to "忽略 < 60秒"
                    ).forEach { (sec, label) ->
                        val selected = minDurationSec == sec
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = if (selected) null else androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { minDurationSec = sec }
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable { hideSystemDirs = !hideSystemDirs }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "隐藏系统提示音与通话录音",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "跳过 Notifications、Recordings 等系统目录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hideSystemDirs,
                        onCheckedChange = { hideSystemDirs = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        LocalScanSettingsDraft(
                            mediaStoreEnabled = mediaStoreEnabled,
                            safFolders = settings.safFolders,
                            minDurationSec = minDurationSec,
                            hideSystemDirs = hideSystemDirs
                        )
                    )
                }
            ) {
                Text("保存并重新扫描")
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
private fun SafFolderRow(
    folder: LocalSafFolder,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${folder.displayName} (SAF)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                folder.displayPath,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onRemove) {
            Text("移除", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
        }
    }
}

@Composable
fun LocalTrackInfoDialog(
    track: Track,
    onDismiss: () -> Unit
) {
    val lyricStatus = when {
        track.localHasSidecarLyric && track.localHasEmbeddedLyric -> "同名 .lrc + 内嵌歌词"
        track.localHasSidecarLyric -> "同名 .lrc 文件"
        track.localHasEmbeddedLyric -> "音频内嵌歌词"
        else -> "暂无本地歌词"
    }
    val items = listOf(
        "文件名" to track.localFileName,
        "所在目录" to track.localFolderPath,
        "授权方式" to if (track.localSourceType == LocalSourceType.SAF) "SAF 目录授权" else "MediaStore 设备库",
        "音质格式" to track.localFormatLabel,
        "文件大小" to formatLocalFileSize(track.localFileSizeBytes),
        "本地歌词" to lyricStatus
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本地文件信息", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            value,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("知道了") }
        }
    )
}

@Composable
fun LocalPermissionRationaleDialog(
    onConfirm: () -> Unit,
    onUseSafInstead: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("读取设备音频权限说明", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "XMusic 仅会在本机读取音频文件元数据与歌词，不会上传任何文件或扫描路径。若你不想开放全局音频库权限，也可以直接通过系统文件选择器（SAF）仅授权特定音乐文件夹。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text("继续授权") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onUseSafInstead) { Text("改用文件夹") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}

@Composable
fun LocalPermissionPermanentlyDeniedDialog(
    onOpenSettings: () -> Unit,
    onUseSafInstead: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("音频访问权限已被关闭", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "系统音频读取权限已被永久拒绝，无法弹出系统授权框。你可以前往「应用设置」手动开启音乐和音频权限，或无需全局权限改用「选择文件夹（SAF）」导入本地歌曲。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(onClick = onOpenSettings) { Text("前往系统设置") }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onUseSafInstead) { Text("选择文件夹") }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        }
    )
}
