package com.xmusic.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicQualityPickerDialog
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.AppInfo
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.PlaybackPreferences

/**
 * 设置全屏二级页面（外观与显示 / 自定义音源管理 / 播放与缓存 / WebDAV 云同步 / 关于）。
 */
@Composable
fun SettingsScreen(
    activeSourceName: String?,
    currentQuality: AudioQuality,
    displayPreferences: DisplayPreferences,
    playbackPreferences: PlaybackPreferences,
    currentCacheSizeBytes: Long,
    webDavConfigured: Boolean,
    onBack: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenSourceManager: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onToggleAutoPlayOnLaunch: (Boolean) -> Unit,
    onSelectMaxCacheSize: (Long) -> Unit,
    onClearAudioCache: () -> Unit,
    onOpenWebDavSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showQualityDialog by remember { mutableStateOf(false) }
    var showCacheDialog by remember { mutableStateOf(false) }

    val themeSummary = if (displayPreferences.dynamicColorEnabled) {
        "动态取色"
    } else {
        displayPreferences.themePreset.displayName
    }
    val displaySummary = buildString {
        append("歌单 ${displayPreferences.playlistColumns} 列 · $themeSummary")
        if (displayPreferences.compactNavigationBar) {
            append(" · 精简导航")
        }
    }
    val cacheSummary = "已用 ${formatByteSize(currentCacheSizeBytes)} · 上限 ${
        PlaybackPreferences.formatCacheLimit(playbackPreferences.maxCacheSizeBytes)
    }"

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回我的"
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回我的",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg)
            ) {
                Text(
                    text = "设置",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                )

                SettingsGroupLabel("外观与显示")
                SettingsGroupCard {
                    SettingsRow(
                        icon = Icons.Rounded.Palette,
                        title = "显示设置",
                        subtitle = displaySummary,
                        onClick = onOpenDisplaySettings
                    )
                }

                SettingsGroupLabel("音源与播放")
                SettingsGroupCard {
                    SettingsRow(
                        icon = Icons.Rounded.Extension,
                        title = "自定义音源管理",
                        subtitle = activeSourceName?.let { "当前启用：$it" } ?: "未导入音源（点击导入 .js 脚本）",
                        onClick = onOpenSourceManager
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "偏好音质",
                        subtitle = "当前选择：${currentQuality.displayName}",
                        onClick = { showQualityDialog = true }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsSwitchRow(
                        icon = Icons.Rounded.PlayCircleOutline,
                        title = "下次进入自动播放",
                        subtitle = "启动时恢复上次歌曲进度后自动继续播放",
                        checked = playbackPreferences.autoPlayOnLaunch,
                        onCheckedChange = onToggleAutoPlayOnLaunch
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsRow(
                        icon = Icons.Rounded.Storage,
                        title = "本地音频缓存",
                        subtitle = cacheSummary,
                        onClick = { showCacheDialog = true }
                    )
                }

                SettingsGroupLabel("云端同步")
                SettingsGroupCard {
                    SettingsRow(
                        icon = Icons.Rounded.CloudSync,
                        title = "WebDAV 备份与恢复",
                        subtitle = if (webDavConfigured) {
                            "已配置（点击管理配置、备份或恢复数据）"
                        } else {
                            "未配置（点击设置服务器地址与备份）"
                        },
                        onClick = onOpenWebDavSettings
                    )
                }

                SettingsGroupLabel("关于")
                SettingsGroupCard {
                    SettingsRow(
                        icon = Icons.Rounded.Info,
                        title = "${AppInfo.NAME} v${AppInfo.VERSION}",
                        subtitle = "KMP + Compose Multiplatform · 空壳本地沙箱播放器",
                        showArrow = false,
                        onClick = null
                    )
                }

                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }

    if (showQualityDialog) {
        XMusicQualityPickerDialog(
            currentQuality = currentQuality,
            onSelectQuality = onSelectQuality,
            onDismiss = { showQualityDialog = false }
        )
    }

    if (showCacheDialog) {
        AlertDialog(
            onDismissRequest = { showCacheDialog = false },
            title = { Text("本地音频缓存设置") },
            text = {
                Column {
                    Text(
                        text = "当前已占用：${formatByteSize(currentCacheSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    PlaybackPreferences.CACHE_SIZE_OPTIONS.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectMaxCacheSize(option.bytes)
                                    showCacheDialog = false
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = playbackPreferences.maxCacheSizeBytes == option.bytes,
                                onClick = {
                                    onSelectMaxCacheSize(option.bytes)
                                    showCacheDialog = false
                                }
                            )
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCacheDialog = false }) {
                    Text("关闭")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onClearAudioCache()
                        showCacheDialog = false
                    }
                ) {
                    Text("清空缓存")
                }
            }
        )
    }
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        val gb = ((mb / 1024.0) * 10).toInt() / 10.0
        "$gb GB"
    } else {
        val rounded = (mb * 10).toInt() / 10.0
        "$rounded MB"
    }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(XMusicRadius.md),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            content()
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showArrow: Boolean = true,
    onClick: (() -> Unit)?
) {
    val rowModifier = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showArrow) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
