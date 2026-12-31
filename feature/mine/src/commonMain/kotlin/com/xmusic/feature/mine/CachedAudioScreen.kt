package com.xmusic.feature.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.sceneCardShadow
import com.xmusic.core.model.PlaybackPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.xmusic.core.designsystem.component.*
import com.xmusic.core.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class ConfirmCache { ALL, OTHER, SELECTED }

@Composable
fun CachedAudioScreen(
    state: CachedAudioState,
    limit: Long,
    fromSettings: Boolean,
    playback: TrackRowPlayback?,
    bottomPadding: Dp,
    interceptBack: Boolean,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onLimit: (Long) -> Unit,
    onClearAll: () -> Unit,
    onClearOther: () -> Unit,
    onDelete: (List<CachedSong>) -> Unit,
    onDeleteFragment: (CachedFragmentItem) -> Unit,
    onClearFragments: () -> Unit,
    onPlayFragment: (Track) -> Unit,
    onPlay: (List<Track>, Int) -> Unit,
    onNext: (Track) -> Unit,
    onQueue: (Track) -> Unit,
    onFavorite: (Track) -> Unit,
    favoriteCount: (Track) -> Int
) {
    var managing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirm by remember { mutableStateOf<ConfirmCache?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(CacheFilter.ALL) }
    var sort by remember { mutableStateOf(CacheSort.RECENT) }
    // 与收藏列表一致，大列表在后台排序；保留上一份结果直到新排序完成，避免触发淘汰时闪现骨架屏。
    var sorted by remember { mutableStateOf(if (state.songs.size <= 200) state.songs.sortedCache(sort) else null) }
    LaunchedEffect(state.songs, sort) {
        sorted = if (state.songs.size <= 200) {
            state.songs.sortedCache(sort)
        } else {
            withContext(Dispatchers.Default) { state.songs.sortedCache(sort) }
        }
    }
    val songs = remember(sorted, query, filter) { sorted.orEmpty().matchingSongs(query, filter) }
    val chosen = remember(state.songs, selected) { state.songs.filter { it.key in selected } }
    val allSelected = remember(songs, selected) { songs.isNotEmpty() && songs.all { it.key in selected } }
    val colors = MaterialTheme.colorScheme
    val ink = LocalFestivalSkin.current?.colorOrNull("header.foreground") ?: colors.onSurface
    val disabled = limit == PlaybackPreferences.CACHE_DISABLED
    val list = rememberLazyListState()
    fun toggleManage() {
        managing = !managing
        selected = emptySet()
    }
    fun play(index: Int) = onPlay(songs.map { it.track }, index)
    FavoriteTrackEditBackHandler(interceptBack && (managing || searching)) {
        if (managing) toggleManage() else {
            searching = false
            query = ""
        }
    }
    LaunchedEffect(state.songs.isEmpty(), disabled) {
        if (managing && (state.songs.isEmpty() || disabled)) toggleManage()
    }
    LaunchedEffect(query, filter, sort, managing, searching) {
        // 短列表保持概览完整，深滚动时回到第一条结果。
        if (managing || list.firstVisibleItemIndex > 0) list.scrollToItem(if (managing) 0 else 1)
    }
    LaunchedEffect(searching, managing, list) {
        if (searching && !managing) {
            // 键盘动画改变可见高度后再定位，首帧短列表还没有滚动空间。
            snapshotFlow { list.layoutInfo.viewportSize.height }.collect {
                if (list.firstVisibleItemIndex == 0) list.scrollToItem(1)
            }
        }
    }
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().secondaryHeader().height(48.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (managing) toggleManage() else onBack() }) {
                    Icon(if (managing) XMusicIcons.Close else XMusicIcons.ArrowBack,
                        if (managing) "退出管理" else if (fromSettings) "返回设置" else "返回我的", tint = ink)
                }
                Text(when {
                    managing -> "已选择 ${chosen.size} 首"
                    fromSettings -> "本地缓存"
                    else -> "已缓存歌曲"
                }, Modifier.weight(1f), color = ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                if (managing || state.songs.isNotEmpty() && !state.failed && !disabled) {
                    TextButton(enabled = !state.busy && (!managing || songs.isNotEmpty()), onClick = {
                        if (!managing) toggleManage() else {
                            val keys = songs.map { it.key }.toSet()
                            selected = if (allSelected) selected - keys else selected + keys
                        }
                    }) {
                        Text(if (!managing) "管理" else if (allSelected) "取消全选" else "全选",
                            color = if (managing && songs.isEmpty()) ink.copy(alpha = .38f) else ink, fontSize = 13.sp)
                    }
                }
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp,
                    bottom = if (managing) 12.dp else bottomPadding)) {
                if (state.loading || state.failed) {
                    item {
                        if (state.loading) XMusicTrackSkeletonList(modifier = Modifier.padding(top = 16.dp))
                        else XMusicEmptyState(XMusicIcons.PlaybackWarning, "缓存索引读取失败",
                            "请稍后重试", "重新加载", onReload, isError = true)
                    }
                    return@LazyColumn
                }
                if (!managing) item(key = "usage") {
                    CacheSummarySection(
                        state = state,
                        limit = limit,
                        onLimit = onLimit,
                        onClearOther = { confirm = ConfirmCache.OTHER },
                        onClearAll = { confirm = ConfirmCache.ALL },
                        onDeleteFragment = onDeleteFragment,
                        onClearFragments = onClearFragments,
                        onPlayFragment = onPlayFragment
                    )
                }
                if (disabled || state.songs.isEmpty()) {
                    item {
                        if (disabled) XMusicEmptyState(XMusicIcons.Storage, "音频缓存已关闭",
                            "开启后，完整缓存的歌曲可离线播放。", "开启缓存",
                            { onLimit(PlaybackPreferences.DEFAULT_MAX_CACHE_BYTES) })
                        else XMusicEmptyState(XMusicIcons.Storage, "暂无已缓存歌曲", "完整播放歌曲后会自动缓存，离线也能重听。")
                    }
                    return@LazyColumn
                }
                stickyHeader(key = "toolbar") {
                    Column(Modifier.fillMaxWidth().background(colors.background).padding(vertical = 6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                val label = if (query.isBlank() && filter == CacheFilter.ALL) "播放全部" else "播放结果"
                                XMusicPlayAllButton("$label (${songs.size})", { play(0) }, enabled = songs.isNotEmpty(),
                                    modifier = Modifier.height(36.dp).clip(CircleShape))
                            }

                            IconButton(onClick = { searching = !searching }) {
                                BadgedBox(badge = { if (query.isNotBlank() && !searching) Badge() }) {
                                    Icon(XMusicIcons.Search, "筛选已缓存歌曲", Modifier.size(19.dp),
                                        if (searching) colors.primary else colors.onSurfaceVariant)
                                }
                            }
                            TextButton(onClick = { sort = CacheSort.entries[(sort.ordinal + 1) % CacheSort.entries.size] }) {
                                Icon(XMusicIcons.SortLines, "切换排序", Modifier.size(16.dp), colors.onSurfaceVariant)
                                Text(" ${sort.label}", fontSize = 12.sp, color = colors.onSurfaceVariant)
                            }
                        }
                        if (searching) XMusicInlineSearchBar(query, "按歌名、歌手或专辑筛选", { query = it },
                            { query = "" }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), autoFocus = true)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CacheFilter.entries.forEach { value ->
                                FilterChip(selected = filter == value, onClick = { filter = value },
                                    label = { Text(value.label, fontSize = 12.sp) }, shape = CircleShape,
                                    colors = FilterChipDefaults.filterChipColors(containerColor = colors.surface,
                                        selectedContainerColor = colors.primary.copy(alpha = .14f), selectedLabelColor = colors.primary))
                            }
                        }
                    }
                }
                if (sorted == null) item { XMusicTrackSkeletonList() }
                else if (songs.isEmpty()) item {
                    XMusicEmptyState(XMusicIcons.Search, "没有匹配的已缓存歌曲", "", "重置筛选", {
                        query = ""
                        filter = CacheFilter.ALL
                    })
                }
                itemsIndexed(songs, key = { _, song -> song.key }) { index, song ->
                    val track = song.track
                    val checked = song.key in selected
                    val top = if (index == 0) 19.dp else 0.dp
                    val bottom = if (index == songs.lastIndex) 19.dp else 0.dp
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
                        .background(if (checked) colors.primaryContainer else colors.surface)
                        .clickable {
                            if (managing) selected = if (checked) selected - song.key else selected + song.key
                            else play(index)
                        }) {
                        if (index > 0) HorizontalDivider(color = colors.onSurface.copy(alpha = .09f))
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (managing) {
                                Box(Modifier.size(22.dp).clip(CircleShape)
                                    .background(if (checked) colors.primary else colors.onSurfaceVariant)
                                    .padding(2.dp).background(if (checked) colors.primary else colors.surface, CircleShape),
                                    Alignment.Center) {
                                    if (checked) Icon(XMusicIcons.Check, "已选中", Modifier.size(14.dp), colors.onPrimary)
                                }
                            }
                            CachedSongDetails(song, playback?.platform == track.platform && playback.id == track.id)
                            if (!managing) XMusicMoreMenu("更多操作", 4) { dismiss ->
                                XMusicMenuItem(XMusicIcons.PlayArrow, "下一首播放") { dismiss(); onNext(track) }
                                XMusicMenuItem(XMusicIcons.Add, "加入播放队列末尾") { dismiss(); onQueue(track) }
                                val count = favoriteCount(track)
                                XMusicMenuItem(if (count > 0) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                                    if (count > 0) "收藏到分组 ($count)" else "添加到收藏") { dismiss(); onFavorite(track) }
                                XMusicMenuItem(XMusicIcons.DeleteOutline, "删除此缓存", colors.error) {
                                    dismiss()
                                    onDelete(listOf(song))
                                }
                            }
                        }
                    }
                }
            }
            if (managing) {
                val shape = RoundedCornerShape(18.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = bottomPadding)
                    .sceneCardShadow(shape).background(colors.surface, shape).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("已选 ${chosen.size} 首", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("预计释放 ${cacheSize(chosen.sumOf { it.bytes })}", fontSize = 11.sp, color = colors.onSurfaceVariant)
                    }
                    Button(onClick = { confirm = ConfirmCache.SELECTED }, enabled = chosen.isNotEmpty() && !state.busy,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)) {
                        Text("删除缓存")
                    }
                }
            }
        }
    }
    when (confirm) {
        ConfirmCache.ALL -> XMusicClearDialog("清空全部缓存？", "将删除全部 ${state.songs.size} 首已缓存歌曲、未识别音频、临时片段及图片歌词等缓存（共 ${cacheSize(state.audioBytes + state.otherBytes)}），不影响收藏和试听记录。",
            { confirm = null }, onClearAll)
        ConfirmCache.OTHER -> XMusicClearDialog("清理碎片与其他缓存？",
            "将清理 ${cacheSize(state.fragmentBytes)} 临时片段和 ${cacheSize(state.otherBytes)} 图片与歌词等缓存，保留完整歌曲。",
            { confirm = null }, onClearOther, confirmLabel = "确认清理")
        ConfirmCache.SELECTED -> {
            val hidden = chosen.size - songs.count { it.key in selected }
            val warning = if (hidden > 0) "包含当前筛选未显示的 ${hidden} 首。" else ""
            XMusicClearDialog("删除选中的 ${chosen.size} 首缓存？",
                "${warning}将释放约 ${cacheSize(chosen.sumOf { it.bytes })} 存储空间，不影响收藏和试听记录。",
                { confirm = null }, { onDelete(chosen); toggleManage() }, confirmLabel = "确认删除")
        }
        null -> Unit
    }
}

@Composable
private fun RowScope.CachedSongDetails(song: CachedSong, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    val track = song.track
    val badge = qualityBadgeLabel(song.quality)
    val time = relativeTouchLabel(song.touchedMs)
    XMusicCoverImage(track.coverUrl, null, RoundedCornerShape(10.dp), Modifier.size(50.dp), placeholderSeed = track.name)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(track.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, lineHeight = 18.sp,
            color = if (current) colors.primary else colors.onSurface, overflow = TextOverflow.Ellipsis)
        Text(listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
            fontSize = 12.sp, lineHeight = 16.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val tint = if (song.quality.isLossless) colors.primary else colors.onSurfaceVariant
            Text(badge, Modifier.background(tint.copy(alpha = .12f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 15.sp, color = tint)
            Text(listOf(cacheSize(song.bytes), track.platform.displayName, time).filter { it.isNotBlank() }.joinToString(" · "),
                color = colors.onSurfaceVariant, fontSize = 11.sp, lineHeight = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
