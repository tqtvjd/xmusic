package com.xmusic.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.AudioEffectPreferences
import com.xmusic.core.model.EqualizerPreset
import com.xmusic.core.model.LoudnessLevel
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 播放音效三级全屏页（均衡器 / 响度均衡 / 切歌渐入渐出），支持从设置页或全屏播放页进入。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioEffectsScreen(
    preferences: AudioEffectPreferences,
    audioOffloadEnabled: Boolean,
    returnLabel: String = "返回设置",
    onUpdate: ((AudioEffectPreferences) -> AudioEffectPreferences) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bands = preferences.normalizedBandLevelsDb()
    val showOffloadNotice = audioOffloadEnabled && preferences.requiresSoftwareAudioPath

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
                        contentDescription = returnLabel
                    )
                }
                Text(
                    text = returnLabel,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = XMusicSpacing.lg, vertical = XMusicSpacing.xs),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "播放音效",
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "实时微调听感曲线、平衡多平台音量落差，并让切歌过渡更顺滑。",
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // 卡片 1：均衡器（EQ）
                AudioEffectCard {
                    AudioEffectCardHeader(
                        title = "均衡器（EQ）",
                        subtitle = "5 段频率微调（-12 dB ~ +12 dB），切换预设即时生效",
                        checked = preferences.equalizerEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate { it.copy(equalizerEnabled = enabled) }
                        }
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (preferences.equalizerEnabled) 1f else 0.48f)
                    ) {
                        Spacer(modifier = Modifier.height(14.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EqualizerPreset.entries.forEach { preset ->
                                val selected = preferences.preset == preset
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
                                        }
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 32.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.RadioButton) {
                                            onUpdate { current ->
                                                val nextBands = if (preset == EqualizerPreset.CUSTOM) {
                                                    current.normalizedBandLevelsDb()
                                                } else {
                                                    preset.defaultBandsDb
                                                }
                                                current.copy(
                                                    equalizerEnabled = true,
                                                    preset = preset,
                                                    bandLevelsDb = nextBands
                                                )
                                            }
                                        }
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = preset.displayName,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 8.dp)) {
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    val dashColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp)
                                            .padding(top = 88.dp)
                                            .height(1.dp)
                                    ) {
                                        drawLine(
                                            color = dashColor,
                                            start = Offset(0f, 0f),
                                            end = Offset(size.width, 0f),
                                            strokeWidth = 1.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        AudioEffectPreferences.BAND_LABELS.forEachIndexed { index, label ->
                                            val db = bands[index]
                                            EqualizerBandSlider(
                                                freqLabel = label,
                                                gainDb = db,
                                                onGainChange = { nextDb ->
                                                    onUpdate { current ->
                                                        val mutable = current.normalizedBandLevelsDb().toMutableList()
                                                        mutable[index] = nextDb
                                                        current.copy(
                                                            equalizerEnabled = true,
                                                            preset = EqualizerPreset.CUSTOM,
                                                            bandLevelsDb = mutable
                                                        )
                                                    }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "单位：dB · 虚线为 0 dB 基准",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    TextButton(
                                        onClick = {
                                            onUpdate { current ->
                                                current.copy(
                                                    preset = EqualizerPreset.CUSTOM,
                                                    bandLevelsDb = List(AudioEffectPreferences.BAND_COUNT) { 0f }
                                                )
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = "归零",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 卡片 2：响度均衡
                AudioEffectCard {
                    AudioEffectCardHeader(
                        title = "响度均衡",
                        subtitle = "温和提升偏小声轨的听感响度，减少多平台混播的音量落差",
                        checked = preferences.loudnessEnabled,
                        onCheckedChange = { enabled ->
                            onUpdate { it.copy(loudnessEnabled = enabled) }
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (preferences.loudnessEnabled) 1f else 0.48f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LoudnessLevel.entries.forEach { level ->
                            val selected = preferences.loudnessLevel == level
                            AudioEffectSegmentTile(
                                title = level.displayName,
                                subtitle = level.badge,
                                selected = selected,
                                onClick = {
                                    onUpdate {
                                        it.copy(
                                            loudnessEnabled = true,
                                            loudnessLevel = level
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 卡片 3：切歌渐入渐出
                AudioEffectCard {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "切歌渐入渐出",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "曲目切换与起播时执行平滑音量过渡，避免生硬中断",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val activeSeconds = preferences.normalizedCrossfadeSeconds
                        AudioEffectPreferences.CROSSFADE_OPTIONS.forEach { (sec, desc) ->
                            AudioEffectSegmentTile(
                                title = if (sec == 0) "关闭" else "$sec 秒",
                                subtitle = desc,
                                selected = activeSeconds == sec,
                                onClick = {
                                    onUpdate { it.copy(crossfadeSeconds = sec) }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (showOffloadNotice) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "提示",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "当前已开启省电播放，启用均衡器或响度均衡期间将自动切回常规音频通路以确保音效生效，关闭音效后自动恢复。",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AudioEffectCard(
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun AudioEffectCardHeader(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun AudioEffectSegmentTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
            }
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EqualizerBandSlider(
    freqLabel: String,
    gainDb: Float,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val latestOnGainChange by rememberUpdatedState(onGainChange)
    var dragging by remember { mutableStateOf(false) }
    var localGainDb by remember { mutableFloatStateOf(gainDb) }
    LaunchedEffect(gainDb, dragging) {
        if (!dragging) {
            localGainDb = gainDb
        }
    }
    val displayGainDb = if (dragging) localGainDb else gainDb
    val dbText = formatGainDb(displayGainDb)
    val isNeutral = abs(displayGainDb) < 0.05f
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = dbText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (isNeutral) MaterialTheme.colorScheme.onSurfaceVariant else primaryColor,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(132.dp)
                .semantics { contentDescription = "$freqLabel 增益 $dbText dB" }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val next = offsetYToGainDb(offset.y, size.height.toFloat())
                        localGainDb = next
                        latestOnGainChange(next)
                    }
                }
                .pointerInput(Unit) {
                    var lastEmitted = Float.NaN
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            dragging = true
                            val next = offsetYToGainDb(startOffset.y, size.height.toFloat())
                            localGainDb = next
                            lastEmitted = next
                            latestOnGainChange(next)
                        },
                        onDragEnd = {
                            dragging = false
                            if (localGainDb != lastEmitted) {
                                latestOnGainChange(localGainDb)
                            }
                        },
                        onDragCancel = {
                            dragging = false
                        }
                    ) { change, _ ->
                        change.consume()
                        val next = offsetYToGainDb(change.position.y, size.height.toFloat())
                        localGainDb = next
                        // 仅在跨越 0.5 dB 离散刻度时才触发外部状态与原生 EQ 下发，消除手抖高频写盘。
                        if (next != lastEmitted) {
                            lastEmitted = next
                            latestOnGainChange(next)
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padY = 10.dp.toPx()
                val trackTop = padY
                val trackBottom = size.height - padY
                val trackHeight = (trackBottom - trackTop).coerceAtLeast(1f)
                val trackWidth = 6.dp.toPx()
                val centerX = size.width / 2f
                val corner = CornerRadius(trackWidth / 2f, trackWidth / 2f)

                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(centerX - trackWidth / 2f, trackTop),
                    size = Size(trackWidth, trackHeight),
                    cornerRadius = corner
                )

                val normalized = ((displayGainDb - AudioEffectPreferences.MIN_GAIN_DB) /
                    (AudioEffectPreferences.MAX_GAIN_DB - AudioEffectPreferences.MIN_GAIN_DB))
                    .coerceIn(0f, 1f)
                val thumbY = trackBottom - normalized * trackHeight
                val zeroY = trackTop + trackHeight / 2f
                val fillTop = minOf(thumbY, zeroY)
                val fillHeight = abs(thumbY - zeroY)
                if (fillHeight > 0.5f) {
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset(centerX - trackWidth / 2f, fillTop),
                        size = Size(trackWidth, fillHeight),
                        cornerRadius = corner
                    )
                }

                val thumbRadius = 9.dp.toPx()
                drawCircle(
                    color = surfaceColor,
                    radius = thumbRadius,
                    center = Offset(centerX, thumbY)
                )
                drawCircle(
                    color = primaryColor,
                    radius = thumbRadius - 2.2.dp.toPx(),
                    center = Offset(centerX, thumbY)
                )
            }
        }
        Text(
            text = freqLabel,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

private fun offsetYToGainDb(y: Float, height: Float): Float {
    val pad = height * 0.08f
    val usable = (height - pad * 2f).coerceAtLeast(1f)
    val normalized = (1f - ((y - pad) / usable)).coerceIn(0f, 1f)
    val raw = AudioEffectPreferences.MIN_GAIN_DB +
        normalized * (AudioEffectPreferences.MAX_GAIN_DB - AudioEffectPreferences.MIN_GAIN_DB)
    // 以 0.5 dB 为步进吸附，避免高频微抖与无意义重复下发原生 EQ IPC。
    return ((raw * 2f).roundToInt() / 2f).coerceIn(
        AudioEffectPreferences.MIN_GAIN_DB,
        AudioEffectPreferences.MAX_GAIN_DB
    )
}

private fun formatGainDb(value: Float): String {
    val snapped = ((value * 10f).roundToInt() / 10f)
    val sign = if (snapped > 0f) "+" else ""
    return "$sign$snapped"
}
