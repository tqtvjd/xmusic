package com.xmusic.feature.mine

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.Track

/**
 * 「试听记录」全屏二级页面：支持播放全部、单曲播放、加入队列与二次确认清空。
 */
@Composable
fun ListeningHistoryScreen(
    historyTracks: List<Track>,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 96.dp,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onClearHistory: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }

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
                        contentDescription = "返回我的"
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "返回我的",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (historyTracks.isNotEmpty()) {
                    TextButton(
                        onClick = { showClearConfirm = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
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
                    top = 4.dp,
                    bottom = bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "试听记录",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (historyTracks.isNotEmpty()) {
                            Button(
                                onClick = onPlayAll,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("播放全部", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                if (historyTracks.isEmpty()) {
                    item(key = "empty") {
                        XMusicEmptyState(
                            icon = XMusicIcons.History,
                            title = "暂无试听记录",
                            description = "播放过的歌曲会自动记录在这里。"
                        )
                    }
                } else {
                    itemsIndexed(
                        items = historyTracks,
                        key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                    ) { _, track ->
                        XMusicTrackRow(
                            track = track,
                            showCover = true,
                            playback = rowPlayback,
                            onClick = { onTrackClick(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onPlayNext = { onPlayNext(track) },
                            onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                            onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                            favoriteCategoryCount = favoriteCountProvider(track)
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空试听记录") },
            text = { Text("确定要清空全部试听记录吗？") },
            confirmButton = {
                Button(
                    onClick = {
                        onClearHistory()
                        showClearConfirm = false
                    },
                    shape = CircleShape
                ) {
                    Text("确认清空")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    shape = CircleShape
                ) {
                    Text("取消")
                }
            }
        )
    }
}
