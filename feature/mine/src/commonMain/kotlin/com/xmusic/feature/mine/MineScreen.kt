package com.xmusic.feature.mine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xmusic.core.designsystem.component.AmbientParticleOverlay
import com.xmusic.core.designsystem.component.HomeSceneTab
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicHomeHeaderContainer
import com.xmusic.core.designsystem.component.homeTabContentEnter
import com.xmusic.core.designsystem.component.parseHexColorOrDefault
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.component.XMusicSearchTitle
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.festivalHeader
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.SkinGradient
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.rememberSceneTokens
import com.xmusic.core.designsystem.theme.sceneCardShadow
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.Track

internal class RecentPlayback(history: List<Track>) {
    val tracks = history.take(10)
    val hasMore = history.size > tracks.size
}

@Composable
fun MineScreen(
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpenSearch: ((Offset) -> Unit)?,
    favoriteCount: Int,
    songListCount: Int,
    categories: List<FavoriteCategory>,
    historyTracks: List<Track>,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp,
    onOpenFavorites: (String?, Boolean) -> Unit,
    cacheSubtitle: String,
    onOpenCache: () -> Unit,
    onOpenLocalMusic: () -> Unit = {},
    localMusicCount: Int = 0,
    localCoverUrls: List<String?> = emptyList(),
    onOpenHistory: () -> Unit,
    onOpenFeedback: (() -> Unit)? = null,
    onOpenSettings: () -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onSwitchSource: (Track) -> Unit,
    favoriteCountProvider: (Track) -> Int,
    favoriteCoverUrls: List<String?> = emptyList(),
    modifier: Modifier = Modifier
) {
    val recent = remember(historyTracks) { RecentPlayback(historyTracks) }
    val scene = rememberSceneTokens()
    val skin = LocalFestivalSkin.current
    val motionGate = LocalSceneMotionGate.current
    val ambientPolicy = skin?.scenes?.ambientOverlay
    val pinnedAmbient = ambientPolicy?.takeIf {
        it.preset != "none" && "minePinned" in it.targets
    }
    var showAllGroupsSheet by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth()) {
            Column {
                XMusicHomeHeaderContainer(sceneTab = HomeSceneTab.MINE, scroll = listState) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        XMusicSearchTitle("我的", onOpenSearch, art = "headerLibrary")
                        if (onOpenFeedback != null) {
                            IconButton(onClick = onOpenFeedback) {
                                Icon(
                                    XMusicIcons.Feedback,
                                    "意见反馈",
                                    tint = skin?.colorOrNull("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(
                                XMusicIcons.Settings,
                                "设置",
                                tint = skin?.colorOrNull("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            if (pinnedAmbient != null) {
                AmbientParticleOverlay(
                    preset = pinnedAmbient.preset,
                    active = motionGate.animationsAllowed && motionGate.homeVisible && !motionGate.isTransitioning,
                    tintColor = parseHexColorOrDefault(pinnedAmbient.color, Color.White),
                    visible = true,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().homeTabContentEnter(listState, HomeSceneTab.MINE),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                top = 6.dp,
                end = XMusicSpacing.lg,
                bottom = bottomContentPadding
            )
        ) {
            item(key = "mine_shortcuts") {
                MineShortcuts(
                    favoriteCount, songListCount, favoriteCoverUrls,
                    localMusicCount, localCoverUrls,
                    libraryDecorUri = skin?.imageUri("libraryDecor"),
                    onFavorites = { onOpenFavorites(null, false) },
                    onLocalMusic = onOpenLocalMusic
                )
            }
            item(key = "mine_cache") {
                val shape = RoundedCornerShape(19.dp)
                val colors = MaterialTheme.colorScheme
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).sceneCardShadow(shape).clip(shape)
                        .background(colors.surface).clickable(role = Role.Button, onClick = onOpenCache)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(36.dp).background(scene.heroBrush, RoundedCornerShape(12.dp)), Alignment.Center) {
                        Icon(XMusicIcons.Storage, null, Modifier.size(22.dp), tint = scene.highlight)
                    }
                    Text("已缓存歌曲", Modifier.padding(horizontal = 10.dp), color = colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(cacheSubtitle, Modifier.weight(1f), color = colors.onSurfaceVariant, fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.padding(start = 4.dp).size(16.dp), colors.onSurfaceVariant)
                }
            }
            item(key = "mine_groups") {
                MineGroupHeading(
                    count = categories.size,
                    onOpenAll = { showAllGroupsSheet = true },
                    onCreate = { onOpenFavorites(null, true) }
                )
                if (categories.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 24.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "新建分组，整理喜欢的歌曲",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val gap = 12.dp
                        val coverSize = (maxWidth - gap * 2) / 3f
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            itemsIndexed(categories, key = { _, group -> group.id }) { _, group ->
                                MineGroupCard(
                                    group = group,
                                    coverSize = coverSize,
                                    onClick = { onOpenFavorites(group.id, false) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "mine_recent_heading") {
                MineRecentHeading(
                    totalCount = historyTracks.size,
                    showPlayAll = recent.tracks.isNotEmpty(),
                    onOpenHistory = onOpenHistory,
                    onPlayAll = { onPlay(historyTracks, 0) }
                )
            }

            if (recent.tracks.isEmpty()) {
                item(key = "mine_recent_empty") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(19.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, scene.stroke, RoundedCornerShape(19.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        RecentPlaybackEmpty(emptyDecorUri = skin?.imageUri("emptyDecor"))
                    }
                }
            } else {
                itemsIndexed(
                    items = recent.tracks,
                    key = { idx, t -> "recent_${t.platform.id}_${t.id}_$idx" },
                    contentType = { _, _ -> "recent_track" }
                ) { index, track ->
                    val isFirst = index == 0
                    val isLast = index == recent.tracks.lastIndex
                    val rowShape = when {
                        isFirst && isLast -> RoundedCornerShape(19.dp)
                        isFirst -> RoundedCornerShape(topStart = 19.dp, topEnd = 19.dp)
                        isLast -> RoundedCornerShape(bottomStart = 19.dp, bottomEnd = 19.dp)
                        else -> RoundedCornerShape(0.dp)
                    }
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 10.dp)
                            .padding(
                                top = if (isFirst) 6.dp else 0.dp,
                                bottom = if (isLast) 6.dp else 0.dp
                            )
                    ) {
                        if (!isFirst) {
                            HorizontalDivider(Modifier.padding(horizontal = 4.dp), color = scene.stroke)
                        }
                        XMusicTrackRow(
                            track = track,
                            showCover = true,
                            playback = rowPlayback,
                            onClick = { onPlay(recent.tracks, index) },
                            onAddToQueue = { onAddToQueue(track) },
                            onPlayNext = { onPlayNext(track) },
                            onManageFavorite = { onManageFavorite(track) },
                            onSwitchSource = { onSwitchSource(track) },
                            favoriteCategoryCount = favoriteCountProvider(track)
                        )
                    }
                }
            }

            if (recent.hasMore) {
                item(key = "mine_recent_more") {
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

    if (showAllGroupsSheet) {
        MineAllGroupsSheet(
            categories = categories,
            onSelectGroup = { groupId ->
                showAllGroupsSheet = false
                onOpenFavorites(groupId, false)
            },
            onCreateGroup = {
                showAllGroupsSheet = false
                onOpenFavorites(null, true)
            },
            onDismiss = { showAllGroupsSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MineAllGroupsSheet(
    categories: List<FavoriteCategory>,
    onSelectGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MaterialTheme.colorScheme
    var groupSearch by remember { mutableStateOf("") }
    val trimmedGroupSearch = groupSearch.trim()
    val shownCategories = remember(categories, trimmedGroupSearch) {
        if (trimmedGroupSearch.isBlank()) categories
        else categories.filter { it.name.contains(trimmedGroupSearch, ignoreCase = true) }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = XMusicSpacing.lg)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("全部收藏分组（${categories.size}）", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onCreateGroup) {
                    Icon(XMusicIcons.Add, null, Modifier.size(18.dp))
                    Text("新建分组")
                }
            }
            if (categories.size > 6) {
                com.xmusic.core.designsystem.component.XMusicInlineSearchBar(
                    query = groupSearch,
                    placeholder = "搜索分组",
                    onQueryChange = { groupSearch = it },
                    onClear = { groupSearch = "" },
                    accessibilityLabel = "搜索分组",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            }
            if (shownCategories.isEmpty()) {
                Text(
                    text = "未找到相关分组",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(shownCategories, key = { _, group -> group.id }) { _, group ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectGroup(group.id) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            XMusicCoverImage(
                                coverUrl = group.tracks.firstOrNull()?.coverUrl,
                                contentDescription = group.name,
                                shape = RoundedCornerShape(10.dp),
                                placeholderSeed = group.id,
                                modifier = Modifier.size(44.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (group.isDefault) "${group.tracks.size} 首歌曲 · 默认分组" else "${group.tracks.size} 首歌曲",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            Icon(XMusicIcons.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** 与 mine.css 的封套相同，位移按各自未缩放的边长计算。 */
@Composable
private fun FavoriteShortcutArt(coverUrls: List<String?>, highlight: Color, width: Dp) {
    val height = width * .8f
    val sleeve = height * .88f
    val shape = RoundedCornerShape(10.dp)
    val outline = MaterialTheme.colorScheme.surface
    val heart = remember { PathParser().parsePathString(XMusicIcons.HeartActionPath).toPath() }
    val silhouette = remember(heart) {
        GenericShape { size, _ ->
            addPath(heart)
            transform(Matrix().apply { scale(size.width / 24f, size.height / 24f) })
        }
    }
    Box(Modifier.size(width, height), contentAlignment = Alignment.Center) {
        // 先画后封，第一首收藏始终位于前景。
        for (index in minOf(1, coverUrls.lastIndex) downTo 0) {
            val front = index == 0
            XMusicCoverImage(
                coverUrl = coverUrls[index],
                contentDescription = null,
                shape = shape,
                borderWidth = 0.dp,
                modifier = Modifier
                    .size(sleeve)
                    .graphicsLayer {
                        translationX = size.width * if (front) -.33f else .20f
                        translationY = if (front) 0f else size.height * -.03f
                        rotationZ = if (front) -10f else 11f
                        scaleX = if (front) 1f else .92f
                        scaleY = scaleX
                    }
                    .border(1.dp, Color.White.copy(alpha = .6f), shape)
                    .shadow(4.dp, shape)
            )
        }
        val hasSleeve = coverUrls.isNotEmpty()
        Canvas(
            Modifier
                .size(height * if (hasSleeve) .78f else .92f)
                .graphicsLayer {
                    if (hasSleeve) {
                        translationX = size.width * .44f
                        translationY = size.height * .22f
                        rotationZ = 9f
                    }
                }
                .dropShadow(silhouette, androidx.compose.ui.graphics.shadow.Shadow(
                    radius = 3.dp, color = Color.Black.copy(alpha = .2f), offset = DpOffset(0.dp, 2.dp)
                ))
        ) {
            scale(size.width / 24f, pivot = Offset.Zero) {
                drawPath(heart, highlight)
                drawPath(heart, outline, style = Stroke(width = 1.2f))
            }
        }
    }
}

@Composable
private fun MusicFolderArt(coverUrls: List<String?>, width: Dp) {
    val scene = rememberSceneTokens()
    val paper = MaterialTheme.colorScheme.surface
    // 与 H5 的 60 × 48 图标共用坐标，封面夹在两层路径之间。
    val back = remember { PathParser().parsePathString(
        "M3 12Q3 6 9 6h12q3 0 5 3l2 3h22q6 0 6 6v20q0 7-7 7H10q-7 0-7-7Z"
    ).toPath() }
    val front = remember { PathParser().parsePathString(
        "M2 23q-.6-5 5-5h14q3 0 5 2l2 2h25q6 0 5 6l-2 12q-1 6-7 6H11q-6 0-7-6Z"
    ).toPath() }
    val note = remember { PathParser().parsePathString(
        "M26 27.5 39 25v11c0 4.5-8 5.4-8 1 0-2.3 3-3.8 5-3v-4.6l-7 1.4V38c0 4.5-8 5.4-8 1 0-2.3 3-3.8 5-3Z"
    ).toPath() }
    Box(Modifier.size(width, width * .8f)) {
        Canvas(Modifier.matchParentSize()) {
            scale(size.width / 60f, pivot = Offset.Zero) {
                drawPath(back, lerp(scene.highlight, scene.onHero, .35f))
            }
        }
        val shape = RoundedCornerShape(18)
        coverUrls.take(2).forEachIndexed { index, url ->
            val first = index == 0
            XMusicCoverImage(
                coverUrl = url,
                contentDescription = null,
                placeholderSeed = "local-$index",
                placeholderIconSize = width * .24f,
                shape = shape,
                borderWidth = 0.dp,
                modifier = Modifier
                    .offset(width * (if (first) .16f else .36f), width * (if (first) .048f else .08f))
                    .size(width * .52f)
                    .graphicsLayer { rotationZ = if (first) -10f else 11f }
                    .border(1.dp, paper, shape)
            )
        }
        Canvas(Modifier.matchParentSize()) {
            scale(size.width / 60f, pivot = Offset.Zero) {
                drawPath(front, scene.highlight)
                drawPath(front, paper, style = Stroke(width = 1.2f))
                drawPath(note, scene.start)
            }
        }
    }
}

@Composable
private fun MineShortcuts(
    favoriteCount: Int,
    songListCount: Int,
    favoriteCovers: List<String?>,
    localCount: Int,
    localCovers: List<String?>,
    libraryDecorUri: String?,
    onFavorites: () -> Unit,
    onLocalMusic: () -> Unit
) {
    val scene = rememberSceneTokens()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = maxWidth <= 356.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val artWidth = if (stacked) 44.dp else (maxWidth * .14f).coerceAtMost(60.dp)
        val padding = (maxWidth * .03f).coerceIn(8.dp, 16.dp)
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val tile = Modifier.weight(1f).fillMaxHeight()
            MineShortcutCard(
                "我的收藏", "$favoriteCount 首 · $songListCount 个歌单", tile, stacked, padding,
                libraryDecorUri, reversed = false, onClick = onFavorites
            ) { FavoriteShortcutArt(favoriteCovers, scene.highlight, artWidth) }
            MineShortcutCard(
                "本地音乐", "$localCount 首歌曲", tile, stacked, padding,
                libraryDecorUri, reversed = true, onClick = onLocalMusic
            ) { MusicFolderArt(localCovers, artWidth) }
        }
    }
}

@Composable
private fun MineShortcutCard(
    title: String,
    subtitle: String,
    modifier: Modifier,
    stacked: Boolean,
    padding: Dp,
    libraryDecorUri: String?,
    reversed: Boolean,
    onClick: () -> Unit,
    art: @Composable () -> Unit
) {
    val scene = rememberSceneTokens()
    val brush = if (reversed) remember(scene) {
        SkinGradient(listOf(scene.end, scene.start), 117.0)
    } else scene.heroBrush
    val shape = RoundedCornerShape(19.dp)
    Box(
        modifier = modifier
            .sceneCardShadow(shape)
            .clip(shape)
            .background(brush)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (libraryDecorUri != null) {
            AsyncImage(
                model = libraryDecorUri,
                contentDescription = null,
                contentScale = ContentScale.FillHeight,
                alignment = Alignment.CenterEnd,
                modifier = Modifier.align(if (reversed) Alignment.BottomEnd else Alignment.TopEnd)
                    .fillMaxWidth().height(42.dp)
            )
        }
        val labels: @Composable () -> Unit = {
            Column(
                horizontalAlignment = if (stacked) Alignment.CenterHorizontally else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, color = scene.onHero, fontSize = 16.sp, lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false))
                    Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.size(16.dp), tint = scene.onHero.copy(alpha = .75f))
                }
                Text(subtitle, color = scene.onHero.copy(alpha = .88f), fontSize = 12.sp,
                    lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val content = Modifier.fillMaxWidth().heightIn(min = 84.dp).padding(horizontal = padding, vertical = 16.dp)
        if (stacked) {
            Column(content, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                art()
                labels()
            }
        } else {
            Row(content, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                art()
                labels()
            }
        }
    }
}

@Composable
private fun MineGroupCard(
    group: FavoriteCategory,
    coverSize: Dp,
    onClick: () -> Unit
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val firstTrack = group.tracks.firstOrNull()
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .width(coverSize)
            .clickable(interactionSource = interactions, indication = null, onClick = onClick)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .alpha(if (pressed) 0.8f else 1f)
        ) {
            // 顶部书脊叠层
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(0.82f)
                    .height(14.dp)
                    .offset(y = (-5).dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(lerp(colors.surface, colors.primary, 0.24f))
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(16.dp))
            ) {
                if (firstTrack != null) {
                    XMusicCoverImage(
                        coverUrl = firstTrack.coverUrl,
                        contentDescription = group.name,
                        shape = RoundedCornerShape(16.dp),
                        borderWidth = 0.dp,
                        placeholderSeed = group.id,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(colors.surfaceContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = XMusicIcons.FavoriteBorder,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(coverSize * 0.36f)
                        )
                    }
                }
                Text(
                    text = "${group.tracks.size} 首",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            text = group.name,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
            color = colors.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MineGroupHeading(
    count: Int,
    onOpenAll: () -> Unit,
    onCreate: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "收藏分组",
                color = colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            if (count > 0) {
                Text(
                    "$count",
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        if (count > 3) {
            TextButton(onClick = onOpenAll) {
                Text("全部", color = colors.primary)
                Icon(XMusicIcons.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.primary)
            }
        }
        TextButton(onClick = onCreate) {
            Icon(XMusicIcons.Add, null, Modifier.size(18.dp), tint = colors.primary)
            Text("新建分组", color = colors.primary)
        }
    }
}

@Composable
private fun MineRecentHeading(
    totalCount: Int,
    showPlayAll: Boolean,
    onOpenHistory: () -> Unit,
    onPlayAll: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClick = onOpenHistory)
                .padding(vertical = 6.dp, horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "最近播放",
                color = colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "$totalCount",
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Icon(
                XMusicIcons.KeyboardArrowRight,
                contentDescription = "查看全部试听记录",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.weight(1f))
        if (showPlayAll) {
            TextButton(onClick = onPlayAll) {
                Icon(XMusicIcons.PlayArrow, null, Modifier.size(18.dp), tint = colors.primary)
                Text("播放全部", color = colors.primary)
            }
        }
    }
}

@Composable
private fun RecentPlaybackEmpty(emptyDecorUri: String?) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            Modifier.size(160.dp, 72.dp),
            contentAlignment = Alignment.Center
        ) {
            if (emptyDecorUri != null) {
                AsyncImage(
                    model = emptyDecorUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Canvas(Modifier.size(144.dp, 72.dp)) {
                scale(size.width / 144f, pivot = Offset.Zero) {
                    drawOval(colors.onSurface.copy(alpha = .06f), Offset(40f, 64f), Size(64f, 6f))
                    if (emptyDecorUri == null) {
                        val wave = colors.primary.copy(alpha = .32f)
                        val heights = floatArrayOf(1f, 6f, 13f, 8f, 3f)
                        heights.forEachIndexed { index, halfHeight ->
                            val x = 8f + index * 7f
                            drawLine(wave, Offset(x, 35f - halfHeight), Offset(x, 35f + halfHeight), 3f, StrokeCap.Round)
                            drawLine(wave, Offset(144f - x, 35f - halfHeight), Offset(144f - x, 35f + halfHeight), 3f, StrokeCap.Round)
                        }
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
        }
        Text("听过的歌曲会显示在这里", color = colors.onSurfaceVariant, fontSize = 14.sp, lineHeight = 20.sp)
    }
}
