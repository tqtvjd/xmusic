package com.xmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track

/**
 * 手动换源弹窗不可变 UI 状态。
 */
data class SwitchSourceUiState(
    val targetTrack: Track? = null,
    val isLoading: Boolean = false,
    val candidates: List<SwitchSourceCandidate> = emptyList(),
    val errorMessage: String? = null
)

/**
 * 手动换源居中单选弹窗（24dp 圆角，背景与单选卡片严格对齐 H5 原型与「收藏到分组」弹窗）。
 */
@Composable
fun SwitchSourceDialog(
    state: SwitchSourceUiState,
    showOriginalPlatformName: Boolean,
    onSelectCandidate: (Track) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val target = state.targetTrack ?: return
    val colors = MaterialTheme.colorScheme
    val otherCandidates = remember(state.candidates, target.platform, target.id) {
        state.candidates.filterNot {
            it.track.platform == target.platform && it.track.id == target.id
        }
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
            tonalElevation = 0.dp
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

                Spacer(modifier = Modifier.height(6.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 312.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 当前播放源合并置顶为单选选中项
                    item(key = "current_${target.platform.id}_${target.id}") {
                        SwitchSourceOptionRow(
                            track = target,
                            selected = true,
                            matchLabel = "当前播放",
                            highlightLabel = true,
                            showOriginalPlatformName = showOriginalPlatformName,
                            onClick = onDismiss
                        )
                    }

                    when {
                        state.isLoading -> {
                            item(key = "loading") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.4.dp
                                        )
                                        Text(
                                            text = "正在搜索其他平台同曲…",
                                            fontSize = 12.sp,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        state.errorMessage != null -> {
                            item(key = "error") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = state.errorMessage,
                                            fontSize = 12.sp,
                                            color = colors.onSurfaceVariant
                                        )
                                        TextButton(onClick = onRetry) {
                                            Text("重新搜索")
                                        }
                                    }
                                }
                            }
                        }

                        otherCandidates.isEmpty() -> {
                            item(key = "empty") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(96.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "暂未找到其他平台可替换同曲",
                                        fontSize = 12.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        else -> {
                            items(
                                items = otherCandidates,
                                key = { "${it.track.platform.id}_${it.track.id}" }
                            ) { candidate ->
                                SwitchSourceOptionRow(
                                    track = candidate.track,
                                    selected = false,
                                    matchLabel = candidate.matchLabel,
                                    highlightLabel = candidate.matchLabel == "最佳匹配",
                                    showOriginalPlatformName = showOriginalPlatformName,
                                    onClick = { onSelectCandidate(candidate.track) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        tonalElevation = 0.dp,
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
private fun SwitchSourceOptionRow(
    track: Track,
    selected: Boolean,
    matchLabel: String,
    highlightLabel: Boolean,
    showOriginalPlatformName: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(14.dp)
    val rowBg = if (selected) colors.primaryContainer else colors.surfaceContainer
    val titleColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val subColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    val artistAlbum = remember(track.artist, track.album) {
        if (track.album.isNotBlank()) "${track.artist} · ${track.album}" else track.artist
    }
    val tailMeta = remember(track.platform, track.durationMs, showOriginalPlatformName) {
        val compactPlatform = track.platform.resolveCompactChar(showOriginalPlatformName)
        if (track.durationMs > 0L) {
            "$compactPlatform · ${formatDurationShort(track.durationMs)}"
        } else {
            compactPlatform
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, colors.primary, rowShape)
                } else {
                    Modifier
                }
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 与「收藏到分组」统一的 18dp 圆形单选标
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) colors.primary else Color.Transparent)
                .border(
                    width = 1.6.dp,
                    color = if (selected) {
                        colors.primary
                    } else {
                        colors.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = XMusicIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = track.name,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (matchLabel.isNotBlank()) {
                    Text(
                        text = matchLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (highlightLabel) colors.primary else subColor.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = artistAlbum,
                    fontSize = 11.sp,
                    color = subColor.copy(alpha = 0.86f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = tailMeta,
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    color = subColor.copy(alpha = 0.68f),
                    maxLines = 1
                )
            }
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
