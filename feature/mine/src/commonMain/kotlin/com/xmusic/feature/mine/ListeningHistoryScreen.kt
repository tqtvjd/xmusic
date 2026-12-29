package com.xmusic.feature.mine

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicClearDialog
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.Track

/**
 * 「试听记录」全屏二级页面：合并顶栏标题、支持本地歌名/歌手/专辑筛选、结果播放与卡片化列表。
 */
@Composable
fun ListeningHistoryScreen(
    historyTracks: List<Track>,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 96.dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onPlayTracks: ((List<Track>) -> Unit)? = null,
    onClearHistory: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onTrackClickInQueue: ((List<Track>, Int) -> Unit)? = null,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val trimmedQuery = remember(query) { query.trim() }
    val filteredTracks = remember(historyTracks, trimmedQuery) {
        com.xmusic.core.designsystem.component.filterTracksLocally(historyTracks, trimmedQuery)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .secondaryHeader()
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回我的",
                        tint = LocalFestivalSkin.current?.color("header.foreground") ?: LocalContentColor.current
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "试听记录",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (historyTracks.isNotEmpty()) {
                    TextButton(
                        onClick = { showClearConfirm = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = LocalFestivalSkin.current?.color("header.foreground")
                                ?: MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "清空",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = 8.dp,
                    bottom = bottomContentPadding
                )
            ) {
                if (historyTracks.isEmpty()) {
                    item(key = "empty") {
                        XMusicEmptyState(
                            icon = XMusicIcons.History,
                            title = "暂无试听记录",
                            description = "播放过的歌曲会自动记录在这里。"
                        )
                    }
                } else {
                    item(key = "history_tools") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HistoryFilterBox(
                                    value = query,
                                    onValueChange = { query = it },
                                    modifier = Modifier.weight(1f)
                                )
                                XMusicPlayAllButton(
                                    label = if (trimmedQuery.isNotBlank()) "播放结果" else "播放全部",
                                    enabled = filteredTracks.isNotEmpty(),
                                    onClick = {
                                        if (filteredTracks.isNotEmpty()) {
                                            if (onPlayTracks != null) {
                                                onPlayTracks(filteredTracks)
                                            } else {
                                                onPlayAll()
                                            }
                                        }
                                    }
                                )
                            }
                            Text(
                                text = if (trimmedQuery.isBlank()) {
                                    "最近听过 · ${historyTracks.size} 首"
                                } else {
                                    "找到 ${filteredTracks.size} 首 · 共 ${historyTracks.size} 首"
                                },
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                        }
                    }

                    if (filteredTracks.isEmpty()) {
                        item(key = "no_match") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "没有匹配的歌曲，试试其他关键词",
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredTracks,
                            key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                        ) { index, track ->
                            val isFirst = index == 0
                            val isLast = index == filteredTracks.lastIndex
                            val shape = when {
                                isFirst && isLast -> RoundedCornerShape(18.dp)
                                isFirst -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                                isLast -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                                else -> RoundedCornerShape(0.dp)
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = shape,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    XMusicTrackRow(
                                        track = track,
                                        showCover = true,
                                        playback = rowPlayback,
                                        onClick = {
                                            if (onTrackClickInQueue != null) {
                                                onTrackClickInQueue(filteredTracks, index)
                                            } else {
                                                onTrackClick(track)
                                            }
                                        },
                                        onAddToQueue = { onAddToQueue(track) },
                                        onPlayNext = { onPlayNext(track) },
                                        onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                                        onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                                        favoriteCategoryCount = favoriteCountProvider(track),
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    if (!isLast) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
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

    if (showClearConfirm) {
        XMusicClearDialog(
            "清空试听记录？", "将删除全部试听记录，不影响收藏和播放队列。",
            onDismiss = { showClearConfirm = false }, onConfirm = onClearHistory
        )
    }
}

@Composable
private fun HistoryFilterBox(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                CircleShape
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = XMusicIcons.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = "歌名、歌手、专辑",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            androidx.compose.material3.IconButton(
                onClick = { onValueChange("") },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Close,
                    contentDescription = "清除筛选",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
