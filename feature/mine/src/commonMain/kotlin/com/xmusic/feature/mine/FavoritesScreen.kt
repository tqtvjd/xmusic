package com.xmusic.feature.mine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.model.FavoriteSortBy
import com.xmusic.core.model.FavoriteSortOrder
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.favoriteTrackKey
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicMenuItem
import com.xmusic.core.designsystem.component.XMusicMoreMenu
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.XMusicCategoryDefaults
import androidx.compose.foundation.layout.wrapContentHeight
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

/**
 * 「我的收藏」全屏二级页面：支持自定义收藏分组切换、新建/重命名/删除分组、按分组播放与曲目分组管理。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FavoritesScreen(
    categories: List<FavoriteCategory>,
    initialGroupId: String? = null,
    initialCreate: Boolean = false,
    favoriteSongLists: List<SongListItem> = emptyList(),
    sortBy: FavoriteSortBy = FavoriteSortBy.MANUAL,
    sortOrder: FavoriteSortOrder = FavoriteSortOrder.ASC,
    onSortChange: (FavoriteSortBy, FavoriteSortOrder) -> Unit = { _, _ -> },
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 84.dp,
    onBack: () -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onTrackClick: (Track, List<Track>) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onCreateCategory: (String) -> FavoriteCategory?,
    onRenameCategory: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onManageTrackCategories: (Track) -> Unit,
    onRemoveFromCategory: (Track, String) -> Unit,
    onReorderCategoryTracks: (String, List<Track>) -> Boolean,
    onRemoveTracksFromCategory: (String, Set<FavoriteTrackKey>) -> Boolean,
    onOpenSongList: (SongListItem) -> Unit = {},
    onRemoveFavoriteSongList: (SongListItem) -> Unit = {},
    onOpenImportPlaylist: () -> Unit = {},
    onSwitchSource: ((Track) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showSongListTab by remember { mutableStateOf(false) }
    var selectedCategoryId by remember { mutableStateOf(initialGroupId ?: ALL_FAVORITES_CATEGORY_ID) }
    var showGroups by remember { mutableStateOf(false) }
    val isAllSelected = selectedCategoryId == ALL_FAVORITES_CATEGORY_ID
    val activeCategory = if (isAllSelected) {
        null
    } else {
        categories.firstOrNull { it.id == selectedCategoryId }
    }
    val allEntries = remember(categories) { buildAllFavoriteEntries(categories) }
    val allUniqueTracks = remember(allEntries) { allEntries.map { it.track } }
    val trackGroupBadges = remember(allEntries) { buildTrackGroupBadgeMapFromEntries(allEntries) }
    val categoryCountByTrack = remember(allEntries) {
        allEntries.associate { it.track.favoriteTrackKey() to it.categoryIds.size }
    }
    val activeTracks = if (isAllSelected) allUniqueTracks else activeCategory?.tracks.orEmpty()
    val activeCategoryKeys = remember(activeCategory) {
        activeCategory?.tracks?.mapTo(HashSet()) { it.favoriteTrackKey() }.orEmpty()
    }

    var showCreateDialog by remember { mutableStateOf(initialCreate) }
    var createInput by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FavoriteCategory?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<FavoriteCategory?>(null) }
    var showManageDialog by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var sortSheetFeedback by remember { mutableStateOf<String?>(null) }
    var pendingStickTarget by remember { mutableStateOf<Pair<FavoriteSortBy, FavoriteSortOrder>?>(null) }
    var trackEdit by remember { mutableStateOf<FavoriteTrackEdit?>(null) }
    var confirmRemoval by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val feedback = remember { SnackbarHostState() }
    LaunchedEffect(notice, trackEdit == null) {
        if (trackEdit == null) notice?.let {
            feedback.showSnackbar(it)
            notice = null
        }
    }
    var searchQuery by remember { mutableStateOf("") }
    // 如果所选分组被删除，平滑回退到「全部」视图。
    LaunchedEffect(categories, selectedCategoryId) {
        if (selectedCategoryId != ALL_FAVORITES_CATEGORY_ID && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = ALL_FAVORITES_CATEGORY_ID
        }
    }
    // 按 (activeTracks, sortBy) 预建排序索引：小列表同步零首帧闪烁，大列表（>200 首）切 Dispatchers.Default 防主线程掉帧；
    // 仅翻转升/降序时复用已构建的 CollationKey 索引，零 Collator 重建开销。
    val syncSortIndex = remember(activeTracks, sortBy) {
        if (activeTracks.size <= LARGE_FAVORITE_SORT_THRESHOLD || sortBy == FavoriteSortBy.MANUAL) {
            buildFavoriteTrackSortIndex(activeTracks, sortBy)
        } else {
            null
        }
    }
    val asyncSortIndex by produceState<FavoriteTrackSortIndex?>(
        initialValue = syncSortIndex,
        key1 = activeTracks,
        key2 = sortBy
    ) {
        value = syncSortIndex ?: withContext(Dispatchers.Default) {
            buildFavoriteTrackSortIndex(activeTracks, sortBy)
        }
    }
    val sortedTracks = remember(activeTracks, asyncSortIndex, sortBy, sortOrder) {
        if (sortBy == FavoriteSortBy.MANUAL) activeTracks
        else asyncSortIndex?.sort(sortOrder) ?: activeTracks
    }
    val hasSearchQuery = searchQuery.trim().isNotEmpty()
    val filteredTracks = remember(sortedTracks, searchQuery) {
        filterTracksLocally(sortedTracks, searchQuery)
    }
    val filteredSongLists = remember(favoriteSongLists, searchQuery) {
        filterSongListsLocally(favoriteSongLists, searchQuery)
    }
    val extraMatchesInOtherCategories = remember(allUniqueTracks, activeCategoryKeys, searchQuery, isAllSelected, filteredTracks) {
        if (isAllSelected || activeCategory == null || !hasSearchQuery || filteredTracks.isEmpty()) 0
        else countExtraMatchesInOtherTracks(allUniqueTracks, activeCategoryKeys, searchQuery)
    }
    val allCategorySearchHits = remember(allUniqueTracks, searchQuery, isAllSelected, filteredTracks) {
        if (isAllSelected || !hasSearchQuery || filteredTracks.isNotEmpty()) 0
        else countMatchesInTracks(allUniqueTracks, searchQuery)
    }
    val playableTracks = if (hasSearchQuery) filteredTracks else sortedTracks
    val filteredTrackKeys = remember(selectedCategoryId, filteredTracks) {
        val seen = mutableMapOf<FavoriteTrackKey, Int>()
        filteredTracks.map { track ->
            val key = track.favoriteTrackKey()
            val occurrence = seen[key] ?: 0
            seen[key] = occurrence + 1
            "${selectedCategoryId}_${key.platform.id}_${key.id}_$occurrence"
        }
    }
    val tracksListState = rememberLazyListState()
    val songListsListState = rememberLazyListState()
    val activeListState = if (showSongListTab) songListsListState else tracksListState
    val isToolbarStuck by remember(activeListState) {
        derivedStateOf {
            val toolbarItem = activeListState.layoutInfo.visibleItemsInfo.firstOrNull {
                it.key == "fav_sticky_toolbar"
            }
            toolbarItem != null &&
                toolbarItem.offset <= 0 &&
                (activeListState.firstVisibleItemIndex > 0 || activeListState.firstVisibleItemScrollOffset > 4)
        }
    }
    // 仅当目标排序结果真正就绪（含大列表异步索引完成）后锚定在吸顶工具栏（index = 1），避免竞态提前消费。
    LaunchedEffect(sortedTracks, pendingStickTarget, asyncSortIndex, showSongListTab) {
        val target = pendingStickTarget ?: return@LaunchedEffect
        val ready = !showSongListTab &&
            target == (sortBy to sortOrder) &&
            (sortBy == FavoriteSortBy.MANUAL || asyncSortIndex != null)
        if (ready) {
            pendingStickTarget = null
            tracksListState.scrollToItem(index = 1, scrollOffset = 0)
        }
    }
    val editingCategory = categories.firstOrNull { it.id == trackEdit?.categoryId }
    val currentEdit = trackEdit.takeIf { editingCategory != null }
    val availableSelection = remember(editingCategory) {
        editingCategory?.tracks.orEmpty().map(Track::favoriteTrackKey).toSet()
    }
    val selectedKeys = (currentEdit as? FavoriteTrackEdit.Selection)?.keys.orEmpty().intersect(availableSelection)

    fun finishEdit(message: String? = null) {
        trackEdit = null
        confirmRemoval = false
        notice = message
    }

    FavoriteTrackEditBackHandler(enabled = currentEdit != null) { finishEdit() }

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
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = XMusicSpacing.sm)
            ) {
                val compactTopBar = maxWidth < 372.dp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { if (currentEdit != null) finishEdit() else onBack() }) {
                        Icon(
                            imageVector = XMusicIcons.ArrowBack,
                            contentDescription = if (currentEdit != null) "取消管理" else "返回我的"
                        )
                    }
                    Text(
                        text = when (currentEdit) {
                            is FavoriteTrackEdit.Order -> "调整曲目顺序"
                            is FavoriteTrackEdit.Selection -> "批量移除"
                            null -> "我的收藏"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (compactTopBar) 16.sp else 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentEdit is FavoriteTrackEdit.Selection) {
                        val allSelected = availableSelection.isNotEmpty() && selectedKeys == availableSelection
                        TextButton(
                            enabled = availableSelection.isNotEmpty(),
                            onClick = { trackEdit = currentEdit.selectAll(availableSelection) }
                        ) { Text(if (allSelected) "取消全选" else "全选") }
                    }
                    if (currentEdit == null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val tabItems = remember(favoriteSongLists.size) {
                            listOf(
                                XMusicTabItem(false, "歌曲"),
                                XMusicTabItem(true, "歌单 ${favoriteSongLists.size}")
                            )
                        }
                        XMusicSegmentedTabBar(
                            items = tabItems,
                            selectedId = showSongListTab,
                            itemPadding = if (compactTopBar) 9.dp else 11.dp,
                            onSelect = { isSongList ->
                                if (showSongListTab != isSongList) {
                                    showSongListTab = isSongList
                                    searchQuery = ""
                                    pendingStickTarget = null
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        XMusicMoreMenu(
                            description = "更多收藏操作",
                            itemCount = 3
                        ) { dismiss ->
                            XMusicMenuItem(
                                icon = XMusicIcons.ImportLink,
                                label = "导入外部歌单",
                                onClick = {
                                    dismiss()
                                    onOpenImportPlaylist()
                                }
                            )
                            XMusicMenuItem(
                                icon = XMusicIcons.TrackList,
                                label = "管理收藏分组",
                                onClick = {
                                    dismiss()
                                    showGroups = true
                                }
                            )
                            XMusicMenuItem(
                                icon = XMusicIcons.Add,
                                label = "新建收藏分组",
                                onClick = {
                                    dismiss()
                                    createInput = ""
                                    showCreateDialog = true
                                }
                            )
                        }
                    }
                }
            }

            if (currentEdit != null && editingCategory != null) {
                FavoriteTrackEditor(
                    edit = currentEdit,
                    category = editingCategory,
                    selectedKeys = selectedKeys,
                    notice = notice,
                    bottomContentPadding = bottomContentPadding,
                    onMove = { from, to ->
                        val order = trackEdit as? FavoriteTrackEdit.Order
                        if (order != null) {
                            val moved = order.move(from, to)
                            trackEdit = moved
                            if (moved != order) notice = null
                        }
                    },
                    onSelect = { key, checked ->
                        trackEdit = (trackEdit as? FavoriteTrackEdit.Selection)?.select(key, checked)
                    },
                    onCancel = { finishEdit() },
                    onSave = {
                        val order = trackEdit as? FavoriteTrackEdit.Order
                        if (order != null) {
                            if (onReorderCategoryTracks(order.categoryId, order.draft)) finishEdit("已保存曲目顺序")
                            else notice = "未能保存曲目顺序，请重试。"
                        }
                    },
                    onRemove = { confirmRemoval = true }
                )
            } else {
            LazyColumn(
                state = activeListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = 0.dp,
                    bottom = bottomContentPadding
                ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showSongListTab) {
                    if (favoriteSongLists.isNotEmpty()) {
                        stickyHeader(key = "fav_sticky_toolbar", contentType = "sticky_toolbar") {
                            FavoriteStickyToolbar(
                                query = searchQuery,
                                placeholder = "搜索收藏歌单名称或作者",
                                sortBy = FavoriteSortBy.MANUAL,
                                sortOrder = FavoriteSortOrder.ASC,
                                isStuck = isToolbarStuck,
                                showSortButton = false,
                                onQueryChange = { searchQuery = it },
                                onClearQuery = { searchQuery = "" },
                                onOpenSortSheet = {}
                            )
                        }
                        if (hasSearchQuery) {
                            item(key = "fav_toolbar_meta", contentType = "toolbar_meta") {
                                FavoriteToolbarMetaRow(
                                    scopeName = "收藏歌单",
                                    query = searchQuery,
                                    filteredCount = filteredSongLists.size,
                                    totalCount = favoriteSongLists.size,
                                    sortBy = FavoriteSortBy.MANUAL,
                                    sortOrder = FavoriteSortOrder.ASC,
                                    showInlineReset = false,
                                    unitLabel = "个歌单",
                                    onResetManual = {}
                                )
                            }
                        }
                    }

                    if (favoriteSongLists.isEmpty()) {
                        item(key = "empty_songlists", contentType = "empty") {
                            Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                                XMusicEmptyState(
                                    icon = XMusicIcons.LibraryMusic,
                                    title = "暂无收藏歌单",
                                    description = "进入任意歌单详情页点击右上角爱心即可收藏歌单"
                                )
                            }
                        }
                    } else if (filteredSongLists.isEmpty()) {
                        item(key = "filter_empty_songlists", contentType = "empty") {
                            Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                                XMusicEmptyState(
                                    icon = XMusicIcons.Search,
                                    title = "没有找到匹配的收藏歌单",
                                    description = "换个歌单名或作者关键词试试看。",
                                    actionText = "清空搜索",
                                    onAction = { searchQuery = "" }
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredSongLists,
                            key = { idx, s -> "fav_pl_${s.platform.id}_${s.id}_$idx" },
                            contentType = { _, _ -> "songlist" }
                        ) { _, songList ->
                            Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                                FavoriteSongListRow(
                                    item = songList,
                                    onClick = { onOpenSongList(songList) },
                                    onRemove = { onRemoveFavoriteSongList(songList) }
                                )
                            }
                        }
                    }
                } else {
                    item(key = "category_chips", contentType = "category_chips") {
                        val selectedChipIndex = if (isAllSelected) {
                            0
                        } else {
                            (categories.indexOfFirst { it.id == activeCategory?.id } + 1).coerceAtLeast(0)
                        }
                        val strip = rememberLazyListState(selectedChipIndex)
                        LaunchedEffect(selectedChipIndex) {
                            val layout = strip.layoutInfo
                            val visible = layout.visibleItemsInfo.any {
                                it.index == selectedChipIndex && it.offset >= 0 && it.offset + it.size <= layout.viewportEndOffset
                            }
                            if (!visible) strip.animateScrollToItem(selectedChipIndex)
                        }
                        LazyRow(
                            state = strip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp),
                            contentPadding = PaddingValues(horizontal = XMusicSpacing.lg),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            item(key = ALL_FAVORITES_CATEGORY_ID) {
                                CategoryChip(
                                    label = "全部 (${allUniqueTracks.size})",
                                    selected = isAllSelected,
                                    onClick = { selectedCategoryId = ALL_FAVORITES_CATEGORY_ID }
                                )
                            }
                            itemsIndexed(categories, key = { _, category -> category.id }) { _, category ->
                                val selected = !isAllSelected && category.id == activeCategory?.id
                                CategoryChip(
                                    label = "${category.name} (${category.tracks.size})",
                                    selected = selected,
                                    onClick = { selectedCategoryId = category.id }
                                )
                            }
                            item(key = "add_category_inline") {
                                InlineAddCategoryChip(
                                    onClick = {
                                        createInput = ""
                                        showCreateDialog = true
                                    }
                                )
                            }
                        }
                    }

                    if (activeTracks.isNotEmpty() || hasSearchQuery) {
                        val searchPlaceholder = if (isAllSelected) {
                            "搜索全部收藏（歌名、歌手、专辑）"
                        } else {
                            "在「${activeCategory?.name ?: "当前分组"}」中搜索"
                        }
                        stickyHeader(key = "fav_sticky_toolbar", contentType = "sticky_toolbar") {
                            FavoriteStickyToolbar(
                                query = searchQuery,
                                placeholder = searchPlaceholder,
                                sortBy = sortBy,
                                sortOrder = sortOrder,
                                isStuck = isToolbarStuck,
                                showSortButton = activeTracks.isNotEmpty(),
                                onQueryChange = { searchQuery = it },
                                onClearQuery = { searchQuery = "" },
                                onOpenSortSheet = {
                                    sortSheetFeedback = null
                                    showSortSheet = true
                                }
                            )
                        }

                        if (activeTracks.isNotEmpty()) {
                            item(key = "fav_list_action_bar", contentType = "list_action_bar") {
                                val playLabel = if (hasSearchQuery) {
                                    "播放匹配 (${filteredTracks.size})"
                                } else {
                                    "播放全部 (${sortedTracks.size})"
                                }
                                FavoriteListActionBar(
                                    playLabel = playLabel,
                                    playEnabled = playableTracks.isNotEmpty(),
                                    extraOtherMatches = extraMatchesInOtherCategories,
                                    isAutoSort = sortBy != FavoriteSortBy.MANUAL,
                                    isAllSelected = isAllSelected,
                                    onPlayAll = { if (playableTracks.isNotEmpty()) onPlayAll(playableTracks) },
                                    onSwitchToAll = {
                                        selectedCategoryId = ALL_FAVORITES_CATEGORY_ID
                                        notice = "已切换到全部收藏"
                                    },
                                    onResetManual = {
                                        if (isToolbarStuck) {
                                            pendingStickTarget = FavoriteSortBy.MANUAL to FavoriteSortOrder.ASC
                                        }
                                        onSortChange(FavoriteSortBy.MANUAL, FavoriteSortOrder.ASC)
                                        notice = "已恢复手动排序"
                                    },
                                    onManageTracks = { showManageDialog = true },
                                    onManageGroups = { showGroups = true }
                                )
                            }

                            if (sortBy != FavoriteSortBy.MANUAL || hasSearchQuery) {
                                item(key = "fav_toolbar_meta", contentType = "toolbar_meta") {
                                    FavoriteToolbarMetaRow(
                                        scopeName = if (isAllSelected) "全部收藏" else (activeCategory?.name ?: "当前分组"),
                                        query = searchQuery,
                                        filteredCount = filteredTracks.size,
                                        totalCount = sortedTracks.size,
                                        sortBy = sortBy,
                                        sortOrder = sortOrder,
                                        showInlineReset = sortBy != FavoriteSortBy.MANUAL && extraMatchesInOtherCategories > 0,
                                        onResetManual = {
                                            if (isToolbarStuck) {
                                                pendingStickTarget = FavoriteSortBy.MANUAL to FavoriteSortOrder.ASC
                                            }
                                            onSortChange(FavoriteSortBy.MANUAL, FavoriteSortOrder.ASC)
                                            notice = "已恢复手动排序"
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (activeTracks.isEmpty() && !hasSearchQuery) {
                        item(key = "empty", contentType = "empty") {
                            val isDefaultOrAll = isAllSelected || activeCategory?.isDefault != false
                            Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                                XMusicEmptyState(
                                    icon = XMusicIcons.FavoritesShortcut,
                                    title = if (isDefaultOrAll) "暂无收藏" else "该分组暂无歌曲",
                                    description = if (isDefaultOrAll) {
                                        "在全屏播放页点亮爱心，收藏的歌曲会出现在这里。"
                                    } else {
                                        "在全屏播放页长按爱心，即可将歌曲加入这个分组。"
                                    }
                                )
                            }
                        }
                    } else if (filteredTracks.isEmpty()) {
                        item(key = "filter_empty", contentType = "empty") {
                            Box(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                                if (!isAllSelected && allCategorySearchHits > 0) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        XMusicEmptyState(
                                            icon = XMusicIcons.Search,
                                            title = "「${activeCategory?.name ?: "当前分组"}」中未找到匹配歌曲",
                                            description = "但在全部收藏中找到了 $allCategorySearchHits 首相关歌曲，点击下方可直接查看。",
                                            actionText = "在全部收藏中查看 ($allCategorySearchHits 首)",
                                            onAction = {
                                                selectedCategoryId = ALL_FAVORITES_CATEGORY_ID
                                                notice = "已切换到全部收藏"
                                            }
                                        )
                                        TextButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text("清空搜索")
                                        }
                                    }
                                } else {
                                    XMusicEmptyState(
                                        icon = XMusicIcons.Search,
                                        title = "没有找到匹配的收藏歌曲",
                                        description = "换个歌名、歌手或专辑关键词试试看。",
                                        actionText = "清空搜索",
                                        onAction = { searchQuery = "" }
                                    )
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredTracks,
                            key = { idx, _ -> filteredTrackKeys[idx] },
                            contentType = { _, _ -> "track" }
                        ) { _, track ->
                            val trackKey = track.favoriteTrackKey()
                            val catCount = categoryCountByTrack[trackKey] ?: 0
                            XMusicTrackRow(
                                track = track,
                                showCover = true,
                                playback = rowPlayback,
                                extraTag = if (isAllSelected) trackGroupBadges[trackKey] else null,
                                onClick = { onTrackClick(track, playableTracks) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onManageFavorite = { onManageTrackCategories(track) },
                                onRemoveFromCategory = if (isAllSelected) {
                                    null
                                } else {
                                    activeCategory?.let { cat -> { onRemoveFromCategory(track, cat.id) } }
                                },
                                onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                                favoriteCategoryCount = catCount,
                                modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                            )
                        }
                    }
                }
            }
            }
        }
        Box(
            modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = bottomContentPadding),
            contentAlignment = Alignment.BottomCenter
        ) {
            SnackbarHost(hostState = feedback)
        }
    }

    if (showGroups) {
        AlertDialog(
            onDismissRequest = { showGroups = false },
            title = { Text("管理分组") },
            text = {
                LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(categories, key = { _, category -> category.id }) { _, category ->
                        val selected = category.id == activeCategory?.id
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                                .clickable { selectedCategoryId = category.id; showGroups = false }
                                .padding(start = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                                Text(category.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${category.tracks.size} 首", style = MaterialTheme.typography.bodySmall)
                            }
                            if (!category.isDefault) {
                                IconButton(onClick = {
                                    renameInput = category.name
                                    renameTarget = category
                                    showGroups = false
                                }) { Icon(XMusicIcons.Edit, "重命名分组", Modifier.size(20.dp)) }
                                IconButton(onClick = {
                                    deleteTarget = category
                                    showGroups = false
                                }) { Icon(XMusicIcons.DeleteOutline, "删除分组", Modifier.size(22.dp)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGroups = false }) { Text("完成") } }
        )
    }

    if (showSortSheet) {
        FavoriteSortSheet(
            currentSortBy = sortBy,
            currentSortOrder = sortOrder,
            inlineFeedback = sortSheetFeedback,
            onSelect = { selected ->
                when {
                    selected == FavoriteSortBy.MANUAL -> {
                        if (isToolbarStuck) pendingStickTarget = FavoriteSortBy.MANUAL to FavoriteSortOrder.ASC
                        onSortChange(FavoriteSortBy.MANUAL, FavoriteSortOrder.ASC)
                        showSortSheet = false
                        sortSheetFeedback = null
                        notice = "已切换为手动排序"
                    }
                    selected == sortBy -> {
                        val nextOrder = sortOrder.toggled()
                        if (isToolbarStuck) pendingStickTarget = selected to nextOrder
                        onSortChange(selected, nextOrder)
                        sortSheetFeedback = "已切换为${selected.fullLabel(nextOrder)}"
                    }
                    else -> {
                        if (isToolbarStuck) pendingStickTarget = selected to FavoriteSortOrder.ASC
                        onSortChange(selected, FavoriteSortOrder.ASC)
                        showSortSheet = false
                        sortSheetFeedback = null
                        notice = "已切换为${selected.fullLabel(FavoriteSortOrder.ASC)}"
                    }
                }
            },
            onDismiss = {
                showSortSheet = false
                sortSheetFeedback = null
            }
        )
    }

    if (showManageDialog && activeCategory != null) {
        val isAutoSort = sortBy != FavoriteSortBy.MANUAL
        AlertDialog(
            onDismissRequest = { showManageDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("管理曲目", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${activeCategory.name} · ${activeTracks.size} 首",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    ManageTrackChoice(
                        sorting = true,
                        subtitle = if (isAutoSort) {
                            "当前为「${sortBy.fullLabel(sortOrder)}」，进入后将切回手动排序"
                        } else {
                            null
                        }
                    ) {
                        if (isAutoSort) {
                            onSortChange(FavoriteSortBy.MANUAL, FavoriteSortOrder.ASC)
                            notice = "已切回手动排序，调整并保存后应用新顺序"
                        } else {
                            notice = null
                        }
                        trackEdit = FavoriteTrackEdit.Order(activeCategory.id, activeTracks.toList())
                        showManageDialog = false
                    }
                    ManageTrackChoice(sorting = false) {
                        notice = null
                        trackEdit = FavoriteTrackEdit.Selection(activeCategory.id)
                        showManageDialog = false
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showManageDialog = false }) { Text("取消") }
            }
        )
    }

    if (confirmRemoval && currentEdit is FavoriteTrackEdit.Selection && editingCategory != null) {
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text("移除 ${selectedKeys.size} 首曲目？") },
            text = {
                Text(
                    if (editingCategory.isDefault) {
                        "将取消这些曲目的默认收藏。它们在其他分组中的收藏会保留。"
                    } else {
                        "将从「${editingCategory.name}」移除所选曲目。它们在其他分组中的收藏会保留。"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = removalColors(),
                    enabled = selectedKeys.isNotEmpty(),
                    onClick = {
                        confirmRemoval = false
                        if (onRemoveTracksFromCategory(currentEdit.categoryId, selectedKeys)) {
                            finishEdit("已从当前分组移除 ${selectedKeys.size} 首曲目")
                        } else {
                            notice = "未能移除曲目，请重试。"
                        }
                    }
                ) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) { Text("取消") }
            }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建收藏分组") },
            text = {
                OutlinedTextField(
                    value = createInput,
                    onValueChange = { createInput = it },
                    singleLine = true,
                    placeholder = { Text("输入分组名称，如：跑步歌单") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = createInput.isNotBlank(),
                    onClick = {
                        val created = onCreateCategory(createInput)
                        if (created != null) {
                            selectedCategoryId = created.id
                        }
                        showCreateDialog = false
                    }
                ) {
                    Text("创建")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("取消")
                }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名分组") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    placeholder = { Text("输入新的分组名称") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameInput.isNotBlank(),
                    onClick = {
                        onRenameCategory(target.id, renameInput)
                        renameTarget = null
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("取消")
                }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除分组") },
            text = { Text("确定要删除「${target.name}」吗？该分组内的歌曲关联将被移除。") },
            confirmButton = {
                Button(
                    colors = removalColors(),
                    onClick = {
                        onDeleteCategory(target.id)
                        if (selectedCategoryId == target.id) {
                            selectedCategoryId = ALL_FAVORITES_CATEGORY_ID
                        }
                        deleteTarget = null
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun removalColors() = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error,
    contentColor = MaterialTheme.colorScheme.onError
)

@Composable
private fun ManageTrackChoice(
    sorting: Boolean,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (sorting) XMusicIcons.ReorderTracks else XMusicIcons.DeleteOutline,
                contentDescription = null,
                modifier = Modifier.size(if (sorting) 20.dp else 22.dp),
                tint = colors.primary
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                if (sorting) "调整曲目顺序" else "批量移除",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = colors.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun FavoriteTrackEditor(
    edit: FavoriteTrackEdit,
    category: FavoriteCategory,
    selectedKeys: Set<FavoriteTrackKey>,
    notice: String?,
    bottomContentPadding: Dp,
    onMove: (Int, Int) -> Unit,
    onSelect: (FavoriteTrackKey, Boolean) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit
) {
    val order = edit as? FavoriteTrackEdit.Order
    val tracks = order?.draft ?: category.tracks
    val rowKeys = remember(tracks) {
        val occurrences = mutableMapOf<FavoriteTrackKey, Int>()
        tracks.map { track ->
            val key = track.favoriteTrackKey()
            val occurrence = occurrences[key] ?: 0
            occurrences[key] = occurrence + 1
            "${key.platform.id}:${key.id}:$occurrence"
        }
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
            .padding(bottom = bottomContentPadding)
    ) {
        Text(
            text = category.name,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = if (order != null) "使用上移、下移按钮，保存后应用新顺序。"
                else "只从当前分组移除，其他分组中的收藏会保留。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(tracks, key = { index, _ -> rowKeys[index] }) { index, track ->
                val key = track.favoriteTrackKey()
                FavoriteTrackEditRow(
                    track = track,
                    sorting = order != null,
                    selected = key in selectedKeys,
                    canMoveUp = index > 0,
                    canMoveDown = index < tracks.lastIndex,
                    onSelect = { onSelect(key, it) },
                    onMoveUp = { onMove(index, index - 1) },
                    onMoveDown = { onMove(index, index + 1) }
                )
            }
            if (tracks.isEmpty()) {
                item(key = "track_editor_empty") {
                    Text(
                        text = if (category.isDefault) "暂无收藏" else "该分组暂无歌曲",
                        modifier = Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        notice?.let { FavoriteNotice(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) { Text("取消") }
            Button(
                onClick = if (order != null) onSave else onRemove,
                colors = if (order == null) removalColors() else ButtonDefaults.buttonColors(),
                enabled = order?.changed ?: selectedKeys.isNotEmpty(),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    if (order != null) "保存顺序"
                    else if (selectedKeys.isEmpty()) "移除所选"
                    else "移除所选（${selectedKeys.size}）"
                )
            }
        }
    }
}

@Composable
private fun FavoriteTrackEditRow(
    track: Track,
    sorting: Boolean,
    selected: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val trackLabel = "${track.name}，${track.artist}，${track.platform.displayName}"
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) scheme.primaryContainer else scheme.background
    ) {
        val selection = if (sorting) Modifier else Modifier
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onSelect)
            .semantics { contentDescription = "选择$trackLabel" }
        BoxWithConstraints(Modifier.fillMaxWidth().then(selection).padding(horizontal = 6.dp, vertical = 10.dp)) {
            val showArtwork = !sorting || maxWidth >= 310.dp
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!sorting) {
                    Checkbox(checked = selected, onCheckedChange = null, modifier = Modifier.padding(end = 6.dp))
                }
                if (showArtwork) {
                    XMusicCoverImage(
                        coverUrl = track.coverUrl,
                        contentDescription = null,
                        shape = RoundedCornerShape(XMusicRadius.sm),
                        placeholderIconSize = 20.dp,
                        borderWidth = 0.dp,
                        modifier = Modifier.size(44.dp)
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(text = track.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = "${track.artist} · ${track.platform.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (sorting) {
                    IconButton(
                        enabled = canMoveUp,
                        onClick = onMoveUp,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(XMusicIcons.KeyboardArrowDown, "上移$trackLabel", Modifier.rotate(180f))
                    }
                    IconButton(
                        enabled = canMoveDown,
                        onClick = onMoveDown,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(XMusicIcons.KeyboardArrowDown, "下移$trackLabel")
                    }
                }
            }
        }
    }
}

@Composable
private fun FavoriteNotice(message: String) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

@Composable
private fun FavoriteSongListRow(
    item: SongListItem,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.sm))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        XMusicCoverImage(
            coverUrl = item.coverUrl,
            contentDescription = item.name,
            shape = RoundedCornerShape(XMusicRadius.sm),
            placeholderIconSize = 22.dp,
            borderWidth = 0.dp,
            modifier = Modifier.size(52.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            val meta = listOfNotNull(
                item.platform.displayName,
                item.author?.takeIf { it.isNotBlank() },
                item.trackCount.takeIf { it > 0 }?.let { "${it}首" }
            ).joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = XMusicIcons.Favorite,
                contentDescription = "取消收藏歌单",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FavoriteListActionBar(
    playLabel: String,
    playEnabled: Boolean,
    extraOtherMatches: Int,
    isAutoSort: Boolean,
    isAllSelected: Boolean,
    onPlayAll: () -> Unit,
    onSwitchToAll: () -> Unit,
    onResetManual: () -> Unit,
    onManageTracks: () -> Unit,
    onManageGroups: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = XMusicSpacing.lg)
            .padding(top = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        XMusicPlayAllButton(
            label = playLabel,
            onClick = onPlayAll,
            enabled = playEnabled
        )
        when {
            extraOtherMatches > 0 -> {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onSwitchToAll),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .clip(CircleShape)
                            .background(colors.primaryContainer)
                            .border(1.dp, colors.primary.copy(alpha = 0.28f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "其他分组 +$extraOtherMatches · 搜全部",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            isAutoSort -> {
                TextButton(
                    onClick = onResetManual,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "恢复手动",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            !isAllSelected -> {
                TextButton(
                    onClick = onManageTracks,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "整理",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            else -> {
                TextButton(
                    onClick = onManageGroups,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "管理分组",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineAddCategoryChip(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(XMusicCategoryDefaults.touchHeight)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .wrapContentHeight()
            .height(XMusicCategoryDefaults.height)
            .border(1.dp, colors.outline, CircleShape)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "+ 新建",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(XMusicCategoryDefaults.touchHeight)
            .widthIn(max = 182.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .wrapContentHeight()
            .height(XMusicCategoryDefaults.height)
            .xmusicChoice(selected, CircleShape, MaterialTheme.colorScheme)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private const val LARGE_FAVORITE_SORT_THRESHOLD = 200
