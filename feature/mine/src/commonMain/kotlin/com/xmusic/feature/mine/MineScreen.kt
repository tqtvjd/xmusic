package com.xmusic.feature.mine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicSearchTitle
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.Track

internal class RecentPlayback(history: List<Track>) {
    val tracks = history.take(10)
    val hasMore = history.size > tracks.size
}

@Composable
fun MineScreen(
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenSearch: ((androidx.compose.ui.geometry.Offset) -> Unit)?,
    favoriteCount: Int,
    songListCount: Int,
    categories: List<FavoriteCategory>,
    historyTracks: List<Track>,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp,
    onOpenFavorites: (String?, Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenFeedback: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onSwitchSource: (Track) -> Unit,
    favoriteCountProvider: (Track) -> Int,
    modifier: Modifier = Modifier
) {
    val recent = remember(historyTracks) { RecentPlayback(historyTracks) }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize().padding(horizontal = XMusicSpacing.lg),
        contentPadding = PaddingValues(bottom = bottomContentPadding)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                XMusicSearchTitle("我的", onOpenSearch)
                if (onOpenFeedback != null) {
                    IconButton(onClick = onOpenFeedback) {
                        Icon(XMusicIcons.Feedback, "意见反馈", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(XMusicIcons.Settings, "设置", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MineCard(true, "我的收藏", "$favoriteCount 首歌曲 · $songListCount 个歌单", Modifier.weight(1f)) {
                    onOpenFavorites(null, false)
                }
                MineCard(false, "试听记录", "${historyTracks.size} 首歌曲", Modifier.weight(1f), onOpenHistory)
            }
        }
        item {
            MineHeading("收藏分组", "新建分组", XMusicIcons.Add) { onOpenFavorites(null, true) }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val gap = 12.dp
                // 留出两个间距，让第三张封面露出一半，提示可以横滑。
                val coverSize = (maxWidth - gap * 2) / 2.5f
                LazyRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    itemsIndexed(categories, key = { _, group -> group.id }) { index, group ->
                        val palette = when (index % 3) {
                            0 -> listOf(MaterialTheme.colorScheme.primary, Color(0xFFFF9658))
                            1 -> listOf(Color(0xFF647DE9), Color(0xFF73459A))
                            else -> listOf(Color(0xFF2EC6BF), Color(0xFF321363))
                        }
                        val interactions = remember { MutableInteractionSource() }
                        val pressed by interactions.collectIsPressedAsState()
                        Column(Modifier.width(coverSize).clickable(interactionSource = interactions, indication = null) {
                            onOpenFavorites(group.id, false)
                        }) {
                            Box(
                                Modifier.size(coverSize).alpha(if (pressed) .75f else 1f)
                                    .clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(palette)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(XMusicIcons.MusicNote, null, Modifier.size(36.dp), tint = Color.White.copy(alpha = .85f))
                            }
                            Text(group.name, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${group.tracks.size} 首", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            if (recent.tracks.isEmpty()) {
                MineHeading("最近播放")
                RecentPlaybackEmpty()
            } else {
                MineHeading("最近播放", "播放全部", XMusicIcons.PlayArrow) { onPlay(recent.tracks, 0) }
            }
        }
        itemsIndexed(recent.tracks) { index, track ->
            XMusicTrackRow(
                track = track, showCover = true, playback = rowPlayback,
                onClick = { onPlay(recent.tracks, index) },
                onAddToQueue = { onAddToQueue(track) },
                onPlayNext = { onPlayNext(track) },
                onManageFavorite = { onManageFavorite(track) },
                onSwitchSource = { onSwitchSource(track) },
                favoriteCategoryCount = favoriteCountProvider(track)
            )
        }
        if (recent.hasMore) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "查看全部试听记录" },
                        contentPadding = PaddingValues(horizontal = 16.dp)
                    ) {
                        val tint = MaterialTheme.colorScheme.onSurfaceVariant
                        Text("查看全部", color = tint, fontSize = 14.sp)
                        Spacer(Modifier.width(2.dp))
                        Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.size(16.dp), tint = tint)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentPlaybackEmpty() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(Modifier.size(144.dp, 72.dp)) {
            scale(size.width / 144f, pivot = Offset.Zero) {
                drawOval(colors.onSurface.copy(alpha = .06f), Offset(40f, 64f), Size(64f, 6f))
                val wave = colors.primary.copy(alpha = .32f)
                val heights = floatArrayOf(1f, 6f, 13f, 8f, 3f)
                heights.forEachIndexed { index, halfHeight ->
                    val x = 8f + index * 7f
                    drawLine(wave, Offset(x, 35f - halfHeight), Offset(x, 35f + halfHeight), 3f, StrokeCap.Round)
                    drawLine(wave, Offset(144f - x, 35f - halfHeight), Offset(144f - x, 35f + halfHeight), 3f, StrokeCap.Round)
                }
                val disc = Offset(72f, 34f)
                drawCircle(colors.onSurface.copy(alpha = .12f), 29f, disc)
                val groove = Stroke(width = 1f, cap = StrokeCap.Round)
                for (radius in 21..25 step 4) {
                    val origin = disc - Offset(radius.toFloat(), radius.toFloat())
                    val bounds = Size(radius * 2f, radius * 2f)
                    for (angle in 0..180 step 180) {
                        drawArc(colors.onSurface.copy(alpha = .22f), angle.toFloat(), 90f, false, origin, bounds, style = groove)
                    }
                }
                drawCircle(colors.primary, 14f, disc)
                drawCircle(colors.surface, 4f, disc)
            }
        }
        Text("听过的歌曲会显示在这里", color = colors.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun MineHeading(title: String, action: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null) {
    Row(Modifier.padding(top = 14.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (action != null && icon != null && onClick != null) {
            TextButton(onClick = onClick) {
                Icon(icon, null, Modifier.size(18.dp))
                Text(action)
            }
        }
    }
}

@Composable
private fun MineCard(favorites: Boolean, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = if (favorites) colors.primary else Color(0xFF7686E8)
    val shape = RoundedCornerShape(20.dp)
    val shadow = if (colors.surface.luminance() < .5f) {
        Modifier.dropShadow(shape, Shadow(10.dp, Color.Black.copy(alpha = .28f), spread = (-2).dp, offset = DpOffset(0.dp, 3.dp)))
    } else {
        val ink = Color(0xFF121316)
        Modifier.dropShadow(shape, Shadow(12.dp, ink.copy(alpha = .12f), spread = (-3).dp, offset = DpOffset(0.dp, 4.dp)))
            .dropShadow(shape, Shadow(3.dp, ink.copy(alpha = .05f), offset = DpOffset(0.dp, 1.dp)))
    }
    Column(
        modifier.then(shadow).clip(shape).background(colors.surface)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = .16f), accent.copy(alpha = .04f))))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (favorites) {
                Box(Modifier.size(38.dp, 36.dp), contentAlignment = Alignment.CenterStart) {
                    val tile = RoundedCornerShape(8.dp)
                    Box(Modifier.align(Alignment.TopEnd).size(28.dp).rotate(12f).background(accent.copy(alpha = .35f), tile))
                    Box(Modifier.size(28.dp).rotate(-8f).background(accent, tile), contentAlignment = Alignment.Center) {
                        Icon(XMusicIcons.Favorite, null, Modifier.size(19.dp), tint = colors.surface)
                    }
                }
            } else {
                Icon(XMusicIcons.ListeningWave, null, Modifier.size(36.dp), tint = accent)
            }
            Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant.copy(alpha = .6f))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(subtitle, fontSize = 12.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
