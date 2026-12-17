package com.xmusic.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track

/**
 * 手动换源弹窗不可变 UI 状态。
 */
data class SwitchSourceUiState(
    val targetTrack: Track? = null,
    val isLoading: Boolean = false,
    val candidates: List<SwitchSourceCandidate> = emptyList(),
    val selectedPlatformFilter: MusicPlatform? = null,
    val errorMessage: String? = null
)

private val SWITCH_SOURCE_PLATFORMS = listOf(
    MusicPlatform.WY,
    MusicPlatform.TX,
    MusicPlatform.KW,
    MusicPlatform.KG,
    MusicPlatform.MG,
    MusicPlatform.QS
)

/**
 * 手动换源居中弹窗（24dp 圆角，与「收藏到分组」保持统一视觉语言）。
 */
@Composable
fun SwitchSourceDialog(
    state: SwitchSourceUiState,
    showOriginalPlatformName: Boolean,
    onSelectPlatformFilter: (MusicPlatform?) -> Unit,
    onSelectCandidate: (Track) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val target = state.targetTrack ?: return
    val colors = MaterialTheme.colorScheme
    val visibleCandidates = remember(state.candidates, state.selectedPlatformFilter) {
        val filter = state.selectedPlatformFilter
        if (filter == null) state.candidates else state.candidates.filter { it.track.platform == filter }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 360.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "换源播放",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭换源弹窗",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // 当前曲目淡主色胶囊条
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = target.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = "·",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                        Text(
                            text = target.artist,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        PlatformBadge(
                            text = target.platform.resolveDisplayName(showOriginalPlatformName)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 平台筛选胶囊行
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChipPill(
                        label = "全部平台",
                        selected = state.selectedPlatformFilter == null,
                        onClick = { onSelectPlatformFilter(null) }
                    )
                    SWITCH_SOURCE_PLATFORMS.forEach { platform ->
                        if (platform != target.platform) {
                            FilterChipPill(
                                label = platform.resolveDisplayName(showOriginalPlatformName),
                                selected = state.selectedPlatformFilter == platform,
                                onClick = { onSelectPlatformFilter(platform) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when {
                    state.isLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.6.dp
                                )
                                Text(
                                    text = "正在搜索其他平台同曲…",
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                    state.errorMessage != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = state.errorMessage,
                                    fontSize = 13.sp,
                                    color = colors.onSurfaceVariant
                                )
                                TextButton(onClick = onRetry) {
                                    Text("重新搜索")
                                }
                            }
                        }
                    }
                    visibleCandidates.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "暂未找到可替换的同曲候选",
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 256.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                items = visibleCandidates,
                                key = { "${it.track.platform.id}_${it.track.id}" }
                            ) { candidate ->
                                val item = candidate.track
                                val meta = buildString {
                                    append(item.artist)
                                    if (item.album.isNotBlank()) {
                                        append(" · ")
                                        append(item.album)
                                    }
                                    if (item.durationMs > 0L) {
                                        append(" · ")
                                        append(formatDurationShort(item.durationMs))
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectCandidate(item) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        PlatformBadge(
                                            text = item.platform.resolveDisplayName(showOriginalPlatformName)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.name,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = meta,
                                                fontSize = 11.sp,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = candidate.matchLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "关闭",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformBadge(text: String) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.primary.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            maxLines = 1
        )
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainer,
        border = if (selected) BorderStroke(1.2.dp, colors.primary) else null,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

private fun formatDurationShort(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    val mStr = if (min < 10L) "0$min" else "$min"
    val sStr = if (sec < 10L) "0$sec" else "$sec"
    return "$mStr:$sStr"
}
