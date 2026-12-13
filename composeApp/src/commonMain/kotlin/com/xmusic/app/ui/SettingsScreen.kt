package com.xmusic.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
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
    widgetAdded: Boolean,
    onPinWidget: (Boolean) -> Unit,
    onOpenAutoStart: () -> Unit,
    appVersionName: String?,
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
    allowBackgroundAutoStart: Boolean = false,
    onSelectMaxCacheSize: (Long) -> Unit,
    onClearAudioCache: () -> Unit,
    onOpenWebDavSettings: () -> Unit,
    onOpenAgreement: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showQualityDialog by remember { mutableStateOf(false) }
    var showWidgetDialog by rememberSaveable { mutableStateOf(false) }
    var showCacheDialog by remember { mutableStateOf(false) }

    val appTitle = if (appVersionName.isNullOrBlank()) AppInfo.NAME else "${AppInfo.NAME} v$appVersionName"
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
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回我的",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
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
                        icon = XMusicIcons.Palette,
                        title = "显示设置",
                        subtitle = displaySummary,
                        onClick = onOpenDisplaySettings
                    )
                }

                SettingsGroupLabel("音源与播放")
                SettingsGroupCard {
                    SettingsRow(
                        icon = XMusicIcons.Extension,
                        title = "自定义音源管理",
                        subtitle = activeSourceName?.let { "当前启用：$it" } ?: "未导入音源（点击导入 .js 脚本）",
                        onClick = onOpenSourceManager
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsRow(
                        icon = XMusicIcons.GraphicEq,
                        title = "偏好音质",
                        subtitle = "当前选择：${currentQuality.displayName}",
                        onClick = { showQualityDialog = true }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsSwitchRow(
                        icon = XMusicIcons.PlayCircleOutline,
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
                        icon = XMusicIcons.Storage,
                        title = "本地音频缓存",
                        subtitle = cacheSummary,
                        onClick = { showCacheDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg))
                    SettingsRow(
                        icon = XMusicIcons.Add,
                        title = "桌面播放挂件",
                        subtitle = "4×1 紧凑版 · 4×2 展开版",
                        widgetAdded = widgetAdded,
                        onClick = { showWidgetDialog = true }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg))
                    SettingsStatusRow(
                        icon = XMusicIcons.Power,
                        title = "允许后台自启动",
                        subtitle = "未允许时划掉即停止，小组件会在下次交互时纠正；开启后开机或系统恢复自动校正",
                        enabled = allowBackgroundAutoStart,
                        actionLabel = "去配置",
                        onClick = onOpenAutoStart
                    )
                }

                SettingsGroupLabel("云端同步")
                SettingsGroupCard {
                    SettingsRow(
                        icon = XMusicIcons.CloudSync,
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
                        icon = XMusicIcons.Info,
                        title = appTitle,
                        subtitle = "KMP + Compose Multiplatform · 空壳本地沙箱播放器",
                        showArrow = false,
                        onClick = null
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                    )
                    SettingsRow(
                        icon = XMusicIcons.Agreement,
                        title = "用户许可协议",
                        subtitle = "许可协议、免责声明与缓存规则",
                        onClick = onOpenAgreement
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

    if (showWidgetDialog) {
        PlaybackWidgetDialog(
            onOpenAutoStart = onOpenAutoStart,
            onDismiss = { showWidgetDialog = false },
            onAdd = { expanded ->
                showWidgetDialog = false
                onPinWidget(expanded)
            }
        )
    }
    if (showCacheDialog) {
        AudioCacheDialog(
            currentUsage = formatByteSize(currentCacheSizeBytes),
            selectedLimit = playbackPreferences.maxCacheSizeBytes,
            onSelectLimit = onSelectMaxCacheSize,
            onClearCache = onClearAudioCache,
            onDismiss = { showCacheDialog = false }
        )
    }
}

@Composable
private fun PlaybackWidgetDialog(onOpenAutoStart: () -> Unit, onDismiss: () -> Unit, onAdd: (Boolean) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text("桌面播放挂件", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard("4×1 紧凑版", !expanded, Modifier.weight(1f)) { expanded = false }
                    ChoiceCard("4×2 展开版", expanded, Modifier.weight(1f)) { expanded = true }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "部分手机划掉 XMusic 后会停止播放，桌面小组件会在下次操作时同步。想继续播放，可尝试在最近任务中锁定 XMusic，并允许后台运行。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    Modifier.clickable(role = Role.Button, onClick = onOpenAutoStart).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("去配置允许后台自启动", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(4.dp))
                    Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Button(onClick = { onAdd(expanded) }) { Text("添加到桌面") }
                }
            }
        }
    }
}

@Composable
private fun AudioCacheDialog(
    currentUsage: String,
    selectedLimit: Long,
    onSelectLimit: (Long) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outlineVariant),
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "本地音频缓存设置",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = XMusicIcons.Close,
                                contentDescription = "关闭弹窗",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "当前已占用",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = currentUsage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PlaybackPreferences.CACHE_SIZE_OPTIONS.chunked(2).forEach { options ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                options.forEach { option ->
                                    ChoiceCard(
                                        label = option.label,
                                        selected = option.bytes == selectedLimit,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            onSelectLimit(option.bytes)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    TextButton(
                        onClick = {
                            onClearCache()
                            onDismiss()
                        },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("清空缓存")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoiceCard(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainer)
            .border(1.5.dp, if (selected) colors.primary else Color.Transparent, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface
        )
        if (selected) {
            Box(
                modifier = Modifier.size(16.dp).background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = XMusicIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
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
    widgetAdded: Boolean? = null,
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
            modifier = Modifier.size(32.dp).padding(2.dp)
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
        if (widgetAdded != null) {
            Text(
                if (widgetAdded) "已添加" else "未添加",
                style = MaterialTheme.typography.bodySmall,
                color = if (widgetAdded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        if (showArrow) {
            Icon(
                imageVector = XMusicIcons.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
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
            modifier = Modifier.size(32.dp).padding(2.dp)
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

/**
 * 只读状态行：系统自启动权限无法读取，这里只展示应用记录的状态，配置入口统一跳系统设置。
 */
@Composable
private fun SettingsStatusRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    actionLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(32.dp).padding(2.dp)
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (enabled) "已开启" else "未开启",
            style = MaterialTheme.typography.bodySmall,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )
    }
}
