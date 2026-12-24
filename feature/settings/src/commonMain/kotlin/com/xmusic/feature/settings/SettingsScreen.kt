package com.xmusic.feature.settings

import com.xmusic.feature.settings.UpdateUiState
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
import com.xmusic.core.designsystem.component.XMusicClearDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.AppInfo
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.DesktopLyricPreferences
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.MobileNetworkQuality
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
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onAutoUpdateChange: (Boolean) -> Unit,
    activeSourceName: String?,
    currentQuality: AudioQuality,
    displayPreferences: DisplayPreferences,
    playbackPreferences: PlaybackPreferences,
    currentCacheSizeBytes: Long,
    currentAudioCacheSizeBytes: Long = currentCacheSizeBytes,
    currentOtherCacheSizeBytes: Long = 0L,
    webDavConfigured: Boolean,
    onBack: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenSourceManager: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectMobileNetworkQuality: (MobileNetworkQuality) -> Unit = {},
    onToggleAudioOffload: (Boolean) -> Unit,
    onToggleAutoPlayOnLaunch: (Boolean) -> Unit,
    onToggleAutoSwitchSource: (Boolean) -> Unit = {},
    onSelectAutoSwitchSourceMode: (AutoSwitchSourceMode) -> Unit = { mode ->
        onToggleAutoSwitchSource(mode != AutoSwitchSourceMode.DISABLED)
    },
    onToggleSmartSkipDurationMismatch: (Boolean) -> Unit,
    onSelectMaxCacheSize: (Long) -> Unit,
    onClearAudioCache: () -> Unit,
    onOpenWebDavSettings: () -> Unit,
    onOpenLocalBackup: () -> Unit,
    onOpenAgreement: () -> Unit,
    onToggleDesktopLyric: (Boolean) -> Unit = {},
    onUpdateDesktopLyric: ((DesktopLyricPreferences) -> DesktopLyricPreferences) -> Unit = {},
    onToggleBluetoothLyric: (Boolean) -> Unit = {},
    backgroundProtectionStatus: BackgroundProtectionStatus = BackgroundProtectionStatus(),
    onOpenBackgroundProtection: () -> Unit = {},
    onOpenAudioEffects: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showQualityDialog by remember { mutableStateOf(false) }
    var showMobileQualityDialog by remember { mutableStateOf(false) }
    var showAutoSwitchSourceDialog by remember { mutableStateOf(false) }
    var showWidgetDialog by rememberSaveable { mutableStateOf(false) }
    var showDesktopLyricDialog by rememberSaveable { mutableStateOf(false) }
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
    val cacheSummary = if (playbackPreferences.maxCacheSizeBytes <= 0L) {
        "总计已用 ${formatByteSize(currentCacheSizeBytes)} · 音频缓存已关闭"
    } else {
        "总计已用 ${formatByteSize(currentCacheSizeBytes)} · 音频上限 ${
            PlaybackPreferences.formatCacheLimit(playbackPreferences.maxCacheSizeBytes)
        }"
    }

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
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)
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
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.GraphicEq,
                        title = "偏好音质",
                        subtitle = "当前选择：${currentQuality.displayName}",
                        onClick = { showQualityDialog = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.MobileQuality,
                        title = "移动网络音质",
                        subtitle = playbackPreferences.mobileNetworkQuality.summaryText(currentQuality),
                        onClick = { showMobileQualityDialog = true }
                    )
                    SettingsDivider()
                    val audioEffectsActive = playbackPreferences.audioEffects.isAnyEnabled
                    SettingsRow(
                        icon = XMusicIcons.AudioEffects,
                        title = "播放音效",
                        subtitle = playbackPreferences.audioEffects.summaryText(),
                        statusText = if (audioEffectsActive) "已开启" else "未开启",
                        statusHighlighted = audioEffectsActive,
                        onClick = onOpenAudioEffects
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = XMusicIcons.AudioOffload,
                        title = "省电播放",
                        subtitle = "优先用专用音频芯片播放，降低耗电。不支持时自动使用常规播放。",
                        checked = playbackPreferences.audioOffload,
                        onCheckedChange = onToggleAudioOffload
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = XMusicIcons.PlayCircleOutline,
                        title = "下次进入自动播放",
                        subtitle = "启动时恢复进度并自动续播",
                        checked = playbackPreferences.autoPlayOnLaunch,
                        onCheckedChange = onToggleAutoPlayOnLaunch
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.AutoSwitchSource,
                        title = "自动换源播放",
                        subtitle = "当前策略：${playbackPreferences.effectiveAutoSwitchSourceMode.displayName}",
                        onClick = { showAutoSwitchSourceDialog = true }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = XMusicIcons.SmartSkip,
                        title = "智能跳过",
                        subtitle = "时长相差 30 秒及以上且重试失败时跳过",
                        checked = playbackPreferences.smartSkipDurationMismatch,
                        onCheckedChange = onToggleSmartSkipDurationMismatch
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.Storage,
                        title = "本地缓存",
                        subtitle = cacheSummary,
                        onClick = { showCacheDialog = true }
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.DesktopWidget,
                        title = "桌面播放挂件",
                        subtitle = "4×1 紧凑版 · 4×2 展开版",
                        widgetAdded = widgetAdded,
                        onClick = { showWidgetDialog = true }
                    )
                    SettingsDivider()
                    val desktopLyric = displayPreferences.desktopLyric
                    SettingsRow(
                        icon = XMusicIcons.DesktopLyric,
                        title = "桌面歌词",
                        subtitle = when {
                            desktopLyric.enabled && desktopLyric.locked -> "已锁定 · 触摸穿透底层应用"
                            desktopLyric.enabled -> "${if (desktopLyric.doubleLine) "双行" else "单行"} · ${desktopLyric.fontSizeSp}sp · 回到前台自动暂隐"
                            else -> "退至后台时悬浮于其他应用上层"
                        },
                        statusText = when {
                            desktopLyric.enabled && desktopLyric.locked -> "已锁定"
                            desktopLyric.enabled -> "已开启"
                            else -> "已关闭"
                        },
                        statusHighlighted = desktopLyric.enabled,
                        onClick = { showDesktopLyricDialog = true }
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = XMusicIcons.BluetoothLyric,
                        title = "蓝牙车载歌词",
                        subtitle = "连接蓝牙播放时通过 AVRCP 推送歌词（同步显示于通知栏）",
                        checked = displayPreferences.bluetoothLyricEnabled,
                        onCheckedChange = onToggleBluetoothLyric
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.BackgroundProtection,
                        title = "后台播放保护",
                        subtitle = backgroundProtectionStatus.summaryText,
                        statusText = if (backgroundProtectionStatus.isReady) "已保护" else "待配置",
                        statusHighlighted = backgroundProtectionStatus.isReady,
                        onClick = onOpenBackgroundProtection
                    )
                }

                SettingsGroupLabel("数据与同步")
                SettingsGroupCard {
                    SettingsRow(
                        icon = XMusicIcons.CloudSync,
                        title = "WebDAV 备份与恢复",
                        subtitle = if (webDavConfigured) {
                            "已配置 · 管理备份与恢复"
                        } else {
                            "未配置 · 设置服务器与备份"
                        },
                        onClick = onOpenWebDavSettings
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.BackupTransfer,
                        title = "本地导入与导出",
                        subtitle = "本地备份恢复，兼容洛雪歌单",
                        onClick = onOpenLocalBackup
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
                    SettingsDivider()
                    SettingsRow(
                        icon = XMusicIcons.CheckUpdate,
                        title = "检查更新",
                        subtitle = updateState.status,
                        onClick = onCheckUpdate
                    )
                    SettingsDivider()
                    SettingsSwitchRow(
                        icon = XMusicIcons.AutoUpdate,
                        title = "自动检查更新",
                        subtitle = "启动时检查，每 24 小时最多一次",
                        checked = updateState.enabled,
                        onCheckedChange = onAutoUpdateChange
                    )
                    SettingsDivider()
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

    if (showMobileQualityDialog) {
        MobileNetworkQualityDialog(
            selected = playbackPreferences.mobileNetworkQuality,
            onSelect = {
                onSelectMobileNetworkQuality(it)
                showMobileQualityDialog = false
            },
            onDismiss = { showMobileQualityDialog = false }
        )
    }

    if (showAutoSwitchSourceDialog) {
        AutoSwitchSourceDialog(
            selectedMode = playbackPreferences.effectiveAutoSwitchSourceMode,
            onSelectMode = { mode ->
                onSelectAutoSwitchSourceMode(mode)
                showAutoSwitchSourceDialog = false
            },
            onDismiss = { showAutoSwitchSourceDialog = false }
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
    if (showDesktopLyricDialog) {
        DesktopLyricDialog(
            preferences = displayPreferences.desktopLyric,
            onToggleEnabled = onToggleDesktopLyric,
            onUpdate = onUpdateDesktopLyric,
            onDismiss = { showDesktopLyricDialog = false }
        )
    }
    if (showCacheDialog) {
        AudioCacheDialog(
            currentUsage = formatByteSize(currentCacheSizeBytes),
            audioUsage = formatByteSize(currentAudioCacheSizeBytes),
            otherUsage = formatByteSize(currentOtherCacheSizeBytes),
            selectedLimit = playbackPreferences.maxCacheSizeBytes,
            onSelectLimit = onSelectMaxCacheSize,
            onClearCache = onClearAudioCache,
            onDismiss = { showCacheDialog = false }
        )
    }
}

@Composable
private fun MobileNetworkQualityDialog(
    selected: MobileNetworkQuality,
    onSelect: (MobileNetworkQuality) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "移动网络音质",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "仅在使用蜂窝移动网络时生效，Wi-Fi 下仍使用偏好音质",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.selectableGroup()
                ) {
                    MobileNetworkQuality.entries.forEach { option ->
                        val isSelected = option == selected
                        val cardShape = RoundedCornerShape(14.dp)
                        val isRecommended = option == MobileNetworkQuality.STANDARD_128K
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .xmusicChoice(isSelected, cardShape, MaterialTheme.colorScheme)
                                .selectable(
                                    selected = isSelected,
                                    role = Role.RadioButton,
                                    onClick = { onSelect(option) }
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isRecommended) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            ) {
                                Text(
                                    text = option.badge,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRecommended) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isRecommended) "${option.displayName}（推荐）" else option.displayName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = option.description,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = XMusicIcons.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoSwitchSourceDialog(
    selectedMode: AutoSwitchSourceMode,
    onSelectMode: (AutoSwitchSourceMode) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "自动换源策略",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "歌曲无法播放或仅支持试听时的自动处理方式",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.selectableGroup()
                ) {
                    AutoSwitchSourceMode.entries.forEach { mode ->
                        val selected = mode == selectedMode
                        val cardShape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .xmusicChoice(selected, cardShape, MaterialTheme.colorScheme)
                                .selectable(
                                    selected = selected,
                                    role = Role.RadioButton,
                                    onClick = { onSelectMode(mode) }
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.displayName,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = mode.description,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = XMusicIcons.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopLyricDialog(
    preferences: DesktopLyricPreferences,
    onToggleEnabled: (Boolean) -> Unit,
    onUpdate: ((DesktopLyricPreferences) -> DesktopLyricPreferences) -> Unit,
    onDismiss: () -> Unit
) {
    val presetColors = remember {
        listOf(
            DesktopLyricPreferences.COLOR_CORAL_ARGB to "珊瑚红",
            DesktopLyricPreferences.COLOR_SKY_ARGB to "天空蓝",
            DesktopLyricPreferences.COLOR_MINT_ARGB to "翡翠绿",
            DesktopLyricPreferences.COLOR_AMBER_ARGB to "琥珀金",
            DesktopLyricPreferences.COLOR_VIOLET_ARGB to "星云紫"
        )
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Text("桌面歌词", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))

                DesktopLyricSwitchRow(
                    title = "开启桌面歌词",
                    subtitle = "回到应用前台自动暂隐，切出桌面自动显示",
                    checked = preferences.enabled,
                    enabled = true,
                    onCheckedChange = onToggleEnabled
                )
                Spacer(Modifier.height(10.dp))
                DesktopLyricSwitchRow(
                    title = "锁定桌面歌词",
                    subtitle = "锁定后触摸完全穿透，可在通知栏或此处解锁",
                    checked = preferences.locked,
                    enabled = preferences.enabled,
                    onCheckedChange = { locked -> onUpdate { it.copy(locked = locked) } }
                )
                Spacer(Modifier.height(10.dp))
                DesktopLyricSwitchRow(
                    title = "双行显示",
                    subtitle = "关闭后仅展示当前演唱行",
                    checked = preferences.doubleLine,
                    enabled = true,
                    onCheckedChange = { doubleLine -> onUpdate { it.copy(doubleLine = doubleLine) } }
                )
                Spacer(Modifier.height(10.dp))
                DesktopLyricSwitchRow(
                    title = "优先显示译文",
                    subtitle = "双行模式下第二行优先展示当前句译文",
                    checked = preferences.showTranslation,
                    enabled = preferences.doubleLine,
                    onCheckedChange = { showTrans -> onUpdate { it.copy(showTranslation = showTrans) } }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "高亮配色",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        presetColors.forEach { (argb, label) ->
                            val isSelected = preferences.highlightColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .semantics {
                                        contentDescription = "高亮配色$label"
                                        selected = isSelected
                                    }
                                    .clickable(role = Role.RadioButton) {
                                        onUpdate { it.copy(highlightColorArgb = argb) }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = XMusicIcons.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "字号大小 (${preferences.fontSizeSp}sp)",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                onUpdate { it.copy(fontSizeSp = it.fontSizeSp - DesktopLyricPreferences.FONT_SIZE_STEP_SP) }
                            },
                            enabled = preferences.fontSizeSp > DesktopLyricPreferences.MIN_FONT_SIZE_SP
                        ) {
                            Text("T−", fontWeight = FontWeight.Bold)
                        }
                        TextButton(
                            onClick = {
                                onUpdate { it.copy(fontSizeSp = it.fontSizeSp + DesktopLyricPreferences.FONT_SIZE_STEP_SP) }
                            },
                            enabled = preferences.fontSizeSp < DesktopLyricPreferences.MAX_FONT_SIZE_SP
                        ) {
                            Text("T+", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            onUpdate { it.copy(yFraction = DesktopLyricPreferences.DEFAULT_Y_FRACTION) }
                        }
                    ) {
                        Text("重置位置")
                    }
                    Button(onClick = onDismiss) {
                        Text("完成")
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopLyricSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Switch) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null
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
                    "部分手机划掉 XMusic 后会停止播放，桌面小组件会在下次操作时同步。点下方入口会同时开启应用内的挂件自愈（开机、应用更新后自动校正），并打开系统自启动设置。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    Modifier.clickable(role = Role.Button, onClick = onOpenAutoStart).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("开启后台自启并去系统配置", style = MaterialTheme.typography.labelLarge,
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
    audioUsage: String,
    otherUsage: String,
    selectedLimit: Long,
    onSelectLimit: (Long) -> Unit,
    onClearCache: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        XMusicClearDialog(
            "清空缓存？", "将清除音频、图片与歌词等本地缓存，不影响收藏和试听记录。",
            onDismiss = { confirmClear = false },
            onConfirm = { onClearCache(); onDismiss() }
        )
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
            Surface(
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = colors.surface,
                shadowElevation = 8.dp
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "本地缓存设置",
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
                            text = "总计已占用",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = currentUsage,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "音频 $audioUsage · 图片与数据 $otherUsage",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "音频缓存上限",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                        onClick = { confirmClear = true },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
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
            .xmusicChoice(selected, shape, colors)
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
        modifier = Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsDivider() {
    val line = MaterialTheme.colorScheme.outlineVariant
    HorizontalDivider(
        color = line.copy(alpha = line.alpha * 0.65f),
        modifier = Modifier.padding(start = 62.dp, end = XMusicSpacing.lg)
    )
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(XMusicRadius.md),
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
    statusText: String? = null,
    statusHighlighted: Boolean = false,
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
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val resolvedStatusText = statusText ?: widgetAdded?.let { if (it) "已添加" else "未添加" }
        val resolvedStatusHighlight = if (statusText != null) statusHighlighted else (widgetAdded == true)
        if (resolvedStatusText != null) {
            Text(
                resolvedStatusText,
                style = MaterialTheme.typography.bodySmall,
                color = if (resolvedStatusHighlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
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
