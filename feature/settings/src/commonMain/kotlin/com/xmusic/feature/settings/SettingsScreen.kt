package com.xmusic.feature.settings

import com.xmusic.feature.settings.UpdateUiState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.theme.rememberSceneTokens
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
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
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
    onOpenSkinSettings: () -> Unit,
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
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val trimmedQuery = remember(searchQuery) { searchQuery.trim() }

    val appTitle = if (appVersionName.isNullOrBlank()) AppInfo.NAME else "${AppInfo.NAME} v$appVersionName"
    val activeSkin = LocalFestivalSkin.current
    val sceneTokens = rememberSceneTokens()
    val skinName = activeSkin?.name ?: "默认主题"
    val displaySummary = "歌单 ${displayPreferences.playlistColumns} 列 · ${if (displayPreferences.compactNavigationBar) "精简" else "普通"}"
    val cacheSummary = if (playbackPreferences.maxCacheSizeBytes <= 0L) {
        "总计已用 ${formatByteSize(currentCacheSizeBytes)} · 音频缓存已关闭"
    } else {
        "总计已用 ${formatByteSize(currentCacheSizeBytes)} · 音频上限 ${
            PlaybackPreferences.formatCacheLimit(playbackPreferences.maxCacheSizeBytes)
        }"
    }

    fun matchesQuery(group: String, title: String, subtitle: String): Boolean {
        if (trimmedQuery.isEmpty()) return true
        return group.contains(trimmedQuery, ignoreCase = true) ||
            title.contains(trimmedQuery, ignoreCase = true) ||
            subtitle.contains(trimmedQuery, ignoreCase = true)
    }

    val showDisplayTile = matchesQuery("外观与显示", "显示设置", displaySummary)
    val showSkinTile = matchesQuery("外观与显示", "主题皮肤", skinName)

    val audioEffectsActive = playbackPreferences.audioEffects.isAnyEnabled
    val desktopLyric = displayPreferences.desktopLyric
    val desktopLyricSubtitle = when {
        desktopLyric.enabled && desktopLyric.locked -> "已锁定 · 触摸穿透底层应用"
        desktopLyric.enabled -> "${if (desktopLyric.doubleLine) "双行" else "单行"} · ${desktopLyric.fontSizeSp}sp · 回到前台自动暂隐"
        else -> "退至后台时悬浮于其他应用上层"
    }
    val desktopLyricStatus = when {
        desktopLyric.enabled && desktopLyric.locked -> "已锁定"
        desktopLyric.enabled -> "已开启"
        else -> "已关闭"
    }

    val groups = listOf(
        "音源与音质" to listOf(
            SettingsItemSpec.Action(
                icon = XMusicIcons.Extension,
                title = "自定义音源管理",
                subtitle = activeSourceName ?: "未导入音源（点击导入 .js 脚本）",
                onClick = onOpenSourceManager
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.GraphicEq,
                title = "偏好音质",
                subtitle = currentQuality.displayName,
                onClick = { showQualityDialog = true }
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.MobileQuality,
                title = "移动网络音质",
                subtitle = playbackPreferences.mobileNetworkQuality.summaryText(currentQuality),
                onClick = { showMobileQualityDialog = true }
            )
        ),
        "播放与缓存" to listOf(
            SettingsItemSpec.Action(
                icon = XMusicIcons.AudioEffects,
                title = "播放音效",
                subtitle = playbackPreferences.audioEffects.summaryText(),
                statusText = if (audioEffectsActive) "已开启" else "未开启",
                statusHighlighted = audioEffectsActive,
                onClick = onOpenAudioEffects
            ),
            SettingsItemSpec.Toggle(
                icon = XMusicIcons.AudioOffload,
                title = "省电播放",
                subtitle = "设备支持时优先使用低功耗播放",
                checked = playbackPreferences.audioOffload,
                onCheckedChange = onToggleAudioOffload
            ),
            SettingsItemSpec.Toggle(
                icon = XMusicIcons.PlayCircleOutline,
                title = "下次进入自动播放",
                subtitle = "启动时恢复进度并自动续播",
                checked = playbackPreferences.autoPlayOnLaunch,
                onCheckedChange = onToggleAutoPlayOnLaunch
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.AutoSwitchSource,
                title = "自动换源播放",
                subtitle = playbackPreferences.effectiveAutoSwitchSourceMode.displayName,
                onClick = { showAutoSwitchSourceDialog = true }
            ),
            SettingsItemSpec.Toggle(
                icon = XMusicIcons.SmartSkip,
                title = "智能跳过",
                subtitle = "时长相差 30 秒及以上且重试失败时跳过",
                checked = playbackPreferences.smartSkipDurationMismatch,
                onCheckedChange = onToggleSmartSkipDurationMismatch
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.Storage,
                title = "本地缓存",
                subtitle = cacheSummary,
                onClick = { showCacheDialog = true }
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.BackgroundProtection,
                title = "后台播放保护",
                subtitle = backgroundProtectionStatus.summaryText,
                statusText = if (backgroundProtectionStatus.isReady) "已保护" else "待配置",
                statusHighlighted = backgroundProtectionStatus.isReady,
                onClick = onOpenBackgroundProtection
            )
        ),
        "桌面与车载" to listOf(
            SettingsItemSpec.Action(
                icon = XMusicIcons.DesktopWidget,
                title = "桌面播放挂件",
                subtitle = "4×1 紧凑版 · 4×2 展开版",
                widgetAdded = widgetAdded,
                onClick = { showWidgetDialog = true }
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.DesktopLyric,
                title = "桌面歌词",
                subtitle = desktopLyricSubtitle,
                statusText = desktopLyricStatus,
                statusHighlighted = desktopLyric.enabled,
                onClick = { showDesktopLyricDialog = true }
            ),
            SettingsItemSpec.Toggle(
                icon = XMusicIcons.BluetoothLyric,
                title = "蓝牙车载歌词",
                subtitle = "连接蓝牙播放时通过 AVRCP 推送歌词（同步显示于通知栏）",
                checked = displayPreferences.bluetoothLyricEnabled,
                onCheckedChange = onToggleBluetoothLyric
            )
        ),
        "数据与同步" to listOf(
            SettingsItemSpec.Action(
                icon = XMusicIcons.CloudSync,
                title = "WebDAV 备份与恢复",
                subtitle = if (webDavConfigured) "已配置 · 管理备份与恢复" else "未配置 · 设置服务器与备份",
                onClick = onOpenWebDavSettings
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.BackupTransfer,
                title = "本地导入与导出",
                subtitle = "本地备份恢复，兼容洛雪歌单",
                onClick = onOpenLocalBackup
            )
        ),
        "关于" to listOf(
            SettingsItemSpec.Action(
                icon = XMusicIcons.Info,
                title = appTitle,
                subtitle = "KMP + Compose Multiplatform · 空壳本地沙箱播放器",
                showArrow = false,
                onClick = null
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.CheckUpdate,
                title = "检查更新",
                subtitle = updateState.status,
                onClick = onCheckUpdate
            ),
            SettingsItemSpec.Toggle(
                icon = XMusicIcons.AutoUpdate,
                title = "自动检查更新",
                subtitle = "启动时检查，每 24 小时最多一次",
                checked = updateState.enabled,
                onCheckedChange = onAutoUpdateChange
            ),
            SettingsItemSpec.Action(
                icon = XMusicIcons.Agreement,
                title = "用户许可协议",
                subtitle = "许可协议、免责声明与缓存规则",
                onClick = onOpenAgreement
            )
        )
    )

    val filteredGroups = groups.mapNotNull { (label, items) ->
        val matched = items.filter { matchesQuery(label, it.title, it.subtitle) }
        if (matched.isEmpty()) null else label to matched
    }
    val hasAnyMatch = showDisplayTile || showSkinTile || filteredGroups.isNotEmpty()

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            SettingsTopHeaderBar(
                searchExpanded = searchExpanded,
                searchQuery = searchQuery,
                onBack = {
                    if (searchExpanded) {
                        searchExpanded = false
                    } else {
                        onBack()
                    }
                },
                onToggleSearch = { searchExpanded = !searchExpanded },
                onQueryChange = { searchQuery = it },
                onClearQuery = { searchQuery = "" }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg)
            ) {
                if (showDisplayTile || showSkinTile) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (showDisplayTile) {
                            SettingsHeroTile(
                                icon = XMusicIcons.Palette,
                                title = "显示设置",
                                subtitle = displaySummary,
                                previewColors = null,
                                onClick = onOpenDisplaySettings,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (showSkinTile) {
                            SettingsHeroTile(
                                icon = XMusicIcons.Skin,
                                title = "主题皮肤",
                                subtitle = skinName,
                                previewColors = listOf(
                                    sceneTokens.highlight,
                                    MaterialTheme.colorScheme.primary,
                                    sceneTokens.end
                                ),
                                onClick = onOpenSkinSettings,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                filteredGroups.forEach { (label, items) ->
                    SettingsGroupLabel(label)
                    SettingsGroupCard {
                        items.forEachIndexed { idx, item ->
                            when (item) {
                                is SettingsItemSpec.Action -> SettingsRow(
                                    icon = item.icon,
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    showArrow = item.showArrow,
                                    widgetAdded = item.widgetAdded,
                                    statusText = item.statusText,
                                    statusHighlighted = item.statusHighlighted,
                                    onClick = item.onClick
                                )
                                is SettingsItemSpec.Toggle -> SettingsSwitchRow(
                                    icon = item.icon,
                                    title = item.title,
                                    subtitle = item.subtitle,
                                    checked = item.checked,
                                    onCheckedChange = item.onCheckedChange
                                )
                            }
                            if (idx < items.lastIndex) {
                                SettingsDivider()
                            }
                        }
                    }
                }

                if (!hasAnyMatch) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "未找到相关设置，试试其他关键词",
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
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
internal fun SettingsGroupLabel(text: String) {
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
internal fun SettingsGroupCard(content: @Composable () -> Unit) {
    val skin = LocalFestivalSkin.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(XMusicRadius.md),
        border = skin?.let { BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) },
        modifier = Modifier.fillMaxWidth()
    ) {
        val accentWash = skin?.colorOrNull("player.accent")?.copy(alpha = .09f)
        Column(
            if (accentWash == null) Modifier else Modifier.background(
                Brush.verticalGradient(listOf(accentWash, Color.Transparent))
            )
        ) {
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
            .padding(horizontal = 14.dp, vertical = 11.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp)
    }

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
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
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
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

private sealed interface SettingsItemSpec {
    val icon: ImageVector
    val title: String
    val subtitle: String

    data class Action(
        override val icon: ImageVector,
        override val title: String,
        override val subtitle: String,
        val showArrow: Boolean = true,
        val widgetAdded: Boolean? = null,
        val statusText: String? = null,
        val statusHighlighted: Boolean = false,
        val onClick: (() -> Unit)?
    ) : SettingsItemSpec

    data class Toggle(
        override val icon: ImageVector,
        override val title: String,
        override val subtitle: String,
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit
    ) : SettingsItemSpec
}

@Composable
private fun SettingsTopHeaderBar(
    searchExpanded: Boolean,
    searchQuery: String,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val headerInk = LocalFestivalSkin.current?.color("header.foreground") ?: LocalContentColor.current
    val hasHeaderMaterial = LocalFestivalSkin.current?.brushOrNull("header") != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .secondaryHeader()
            .height(52.dp)
            .padding(horizontal = XMusicSpacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = XMusicIcons.ArrowBack,
                contentDescription = if (searchExpanded) "收起搜索" else "返回我的",
                tint = headerInk
            )
        }
        if (searchExpanded) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(if (hasHeaderMaterial) Color.White.copy(alpha = 0.14f) else colors.surfaceContainer)
                    .border(
                        1.dp,
                        if (hasHeaderMaterial) Color.White.copy(alpha = 0.24f) else colors.outlineVariant.copy(alpha = 0.5f),
                        CircleShape
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = null,
                    tint = if (hasHeaderMaterial) headerInk.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "搜索设置",
                            fontSize = 13.5.sp,
                            color = if (hasHeaderMaterial) headerInk.copy(alpha = 0.65f) else colors.onSurfaceVariant.copy(alpha = 0.72f),
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 13.5.sp,
                            color = if (hasHeaderMaterial) headerInk else colors.onSurface
                        ),
                        cursorBrush = SolidColor(if (hasHeaderMaterial) headerInk else colors.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClearQuery),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "清除搜索",
                            tint = if (hasHeaderMaterial) headerInk else colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            TextButton(onClick = onToggleSearch) {
                Text(
                    text = "收起",
                    fontSize = 13.sp,
                    color = headerInk
                )
            }
        } else {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "设置",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = LocalFestivalSkin.current?.color("header.foreground") ?: colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onToggleSearch)
                    .semantics { contentDescription = "搜索设置" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = null,
                    tint = headerInk,
                    modifier = Modifier.size(21.dp)
                )
                if (searchQuery.trim().isNotEmpty()) {
                    val dotColor = if (hasHeaderMaterial) {
                        LocalFestivalSkin.current?.color("scene.highlight") ?: headerInk
                    } else {
                        colors.primary
                    }
                    val ringColor = if (hasHeaderMaterial) Color(0xFF751120) else colors.background
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 7.dp, end = 7.dp)
                            .size(8.dp)
                    ) {
                        drawCircle(ringColor)
                        drawCircle(dotColor, radius = size.minDimension / 2f - 1.5.dp.toPx())
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsHeroTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    previewColors: List<Color>?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(XMusicRadius.lg)
    val bgModifier = if (previewColors != null) {
        Modifier.background(
            Brush.linearGradient(
                listOf(
                    previewColors.first().copy(alpha = 0.14f),
                    colors.surface
                )
            )
        )
    } else {
        Modifier.background(colors.surface)
    }
    Surface(
        shape = shape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(bgModifier)
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.primaryContainer.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (previewColors != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-4).dp)) {
                            previewColors.forEach { dot ->
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(dot)
                                        .border(1.dp, colors.surface, CircleShape)
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
