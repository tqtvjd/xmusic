package com.xmusic.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.WaveStyle
import com.xmusic.core.designsystem.component.XMusicClearDialog
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicPlaybackWave
import com.xmusic.core.designsystem.component.festivalPlayingRow
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

/**
 * 播放队列底部弹窗（24.dp 顶部圆角 + 当前播放高亮 + 清空与单行移除）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayQueueSheet(
    playback: PlaybackState,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onClearQueue: () -> Unit
) {
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val filteredEntries = remember(playback.queue, searchOpen, searchQuery) {
        val q = if (searchOpen) searchQuery.trim() else ""
        playback.queue.mapIndexedNotNull { idx, track ->
            val matched = q.isEmpty() ||
                track.name.contains(q, ignoreCase = true) ||
                track.artist.contains(q, ignoreCase = true) ||
                track.album.contains(q, ignoreCase = true)
            if (matched) idx to track else null
        }
    }

    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear && playback.queue.isNotEmpty()) {
        XMusicClearDialog(
            "清空播放队列？", "将移出队列中的全部 ${playback.queue.size} 首歌曲，不影响收藏和试听记录。",
            onDismiss = { confirmClear = false },
            onConfirm = { searchOpen = false; searchQuery = ""; onClearQueue() }
        )
    }

    val skin = LocalFestivalSkin.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                width = 38.dp,
                height = 4.dp,
                color = if (skin == null) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.primary
            )
        },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    skin?.colorOrNull("player.accent")?.let { accent ->
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(accent.copy(alpha = .09f), Color.Transparent),
                                endY = with(androidx.compose.ui.platform.LocalDensity.current) { 82.dp.toPx() }
                            )
                        )
                    } ?: Modifier
                )
                .padding(horizontal = XMusicSpacing.lg)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "播放队列",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${playback.queue.size} 首",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 1.dp)
                    )
                }
                if (playback.queue.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Search,
                            contentDescription = "队列内搜索",
                            tint = if (searchOpen) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable(
                                enabled = playback.queue.isNotEmpty(),
                                role = Role.Button
                            ) { confirmClear = true }
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "清空",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (searchOpen && playback.queue.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                XMusicInlineSearchBar(
                    query = searchQuery,
                    placeholder = "搜索队列内的歌名或歌手...",
                    onQueryChange = { searchQuery = it },
                    onClear = { searchQuery = "" }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (playback.queue.isEmpty()) {
                XMusicEmptyState(XMusicIcons.TrackList, "播放队列为空", "在歌曲的更多菜单中选择「加入播放队列末尾」。")
            } else if (filteredEntries.isEmpty()) {
                XMusicEmptyState(
                    XMusicIcons.Search, "没有找到匹配的歌曲", "换个歌名、歌手或专辑试试。",
                    actionText = "清空搜索", onAction = { searchQuery = "" }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                ) {
                    itemsIndexed(
                        items = filteredEntries,
                        key = { _, (origIdx, track) -> "${origIdx}_${track.platform.id}_${track.id}" }
                    ) { _, (index, track) ->
                        val isCurrent = index == playback.currentIndex
                        val artistText = track.artist.trim().ifEmpty { "未知歌手" }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isCurrent && skin == null) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .festivalPlayingRow(isCurrent)
                                .clickable { onSelectIndex(index) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.width(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isCurrent) {
                                    XMusicPlaybackWave(
                                        active = playback.status == PlaybackStatus.PLAYING,
                                        style = WaveStyle.Index,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = "${index + 1}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = track.name,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = artistText,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = if (isCurrent) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveIndex(index) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.Close,
                                    contentDescription = "移出队列",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
