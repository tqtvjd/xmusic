package com.xmusic.feature.mine

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.component.secondaryHeader
import androidx.compose.material3.LocalContentColor
import com.xmusic.core.designsystem.component.festivalSelection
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.Color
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
import com.xmusic.core.designsystem.component.XMusicCoverPlatformCornerBadge
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicMenuItem
import com.xmusic.core.designsystem.component.XMusicMoreMenu
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.XMusicTrackQualityBadge
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.XMusicCategoryDefaults
import androidx.compose.foundation.layout.wrapContentHeight
import com.xmusic.core.designsystem.theme.localizedName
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
    onRemoveTracksFromAllCategories: (Set<FavoriteTrackKey>) -> Boolean = { false },
    onRestoreTracksToCategories: (Map<String, List<Pair<Int, Track>>>) -> Boolean = { false },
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
    var songSearchExpanded by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var sortSheetFeedback by remember { mutableStateOf<String?>(null) }
    var pendingStickTarget by remember { mutableStateOf<Pair<FavoriteSortBy, FavoriteSortOrder>?>(null) }
    var trackEdit by remember { mutableStateOf<FavoriteTrackEdit?>(null) }
    var confirmRemoval by remember { mutableStateOf(false) }
    var multiGroupRemoveTarget by remember { mutableStateOf<FavoriteTrackRemovalSnapshot?>(null) }
    var feedbackSeq by remember { mutableLongStateOf(0L) }
    var notice by remember { mutableStateOf<FavoriteFeedback?>(null) }
    val feedback = remember { SnackbarHostState() }
    LaunchedEffect(notice?.id, trackEdit == null) {
        val current = notice ?: return@LaunchedEffect
        if (trackEdit != null) return@LaunchedEffect
        feedback.currentSnackbarData?.dismiss()
        val result = try {
            feedback.showSnackbar(
                message = current.message,
                actionLabel = if (current.undoAction != null) "撤销" else null,
                duration = if (current.undoAction != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
        } finally {
            if (notice?.id == current.id) {
                notice = null
            }
        }
        if (result == SnackbarResult.ActionPerformed) {
            current.undoAction?.invoke()
        }
    }

    fun postFeedback(message: String, undoAction: (() -> Unit)? = null) {
        feedbackSeq += 1L
        notice = FavoriteFeedback(id = feedbackSeq, message = message, undoAction = undoAction)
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
    val currentAllKeys = remember(allUniqueTracks) {
        allUniqueTracks.mapTo(HashSet()) { it.favoriteTrackKey() }
    }
    val currentEdit = when (val edit = trackEdit) {
        is FavoriteTrackEdit.Dedupe -> {
            val refreshedGroups = remember(edit.groups, allEntries) {
                val entryByKey = allEntries.associateBy { it.track.favoriteTrackKey() }
                edit.groups.mapNotNull { group ->
                    val liveEntries = group.entries.mapNotNull { entryByKey[it.track.favoriteTrackKey()] }
                    if (liveEntries.size < 2) null
                    else group.copy(
                        entries = liveEntries,
                        recommendedKeepKey = pickRecommendedKeepKey(liveEntries)
                    )
                }
            }
            edit.copy(groups = refreshedGroups)
        }
        is FavoriteTrackEdit.Selection -> if (edit.isAllScope) {
            val liveScoped = edit.scopedTracks?.filter { it.favoriteTrackKey() in currentAllKeys }
            edit.copy(scopedTracks = liveScoped)
        } else if (editingCategory != null) {
            edit
        } else {
            null
        }
        is FavoriteTrackEdit.Order -> if (editingCategory != null) edit else null
        null -> null
    }
    val availableSelection = remember(currentEdit, editingCategory, allUniqueTracks) {
        when (currentEdit) {
            is FavoriteTrackEdit.Selection -> if (currentEdit.isAllScope) {
                (currentEdit.scopedTracks ?: allUniqueTracks).map(Track::favoriteTrackKey).toSet()
            } else {
                editingCategory?.tracks.orEmpty().map(Track::favoriteTrackKey).toSet()
            }
            is FavoriteTrackEdit.Dedupe -> currentEdit.groups
                .flatMap { group -> group.entries.map { it.track.favoriteTrackKey() } }
                .toSet()
            else -> emptySet()
        }
    }
    val selectedKeys = when (currentEdit) {
        is FavoriteTrackEdit.Selection -> currentEdit.keys.intersect(availableSelection)
        is FavoriteTrackEdit.Dedupe -> currentEdit.keys.intersect(availableSelection)
        else -> emptySet()
    }

    fun finishEdit(message: String? = null, undoAction: (() -> Unit)? = null) {
        trackEdit = null
        confirmRemoval = false
        if (message != null) {
            postFeedback(message, undoAction)
        } else {
            notice = null
        }
    }

    FavoriteTrackEditBackHandler(enabled = currentEdit != null) { finishEdit() }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .secondaryHeader(showSpringArt = false)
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
                            contentDescription = if (currentEdit != null) "取消管理" else "返回我的",
                            tint = LocalFestivalSkin.current?.color("header.foreground") ?: LocalContentColor.current
                        )
                    }
                    Text(
                        text = when (currentEdit) {
                            is FavoriteTrackEdit.Order -> "调整曲目顺序"
                            is FavoriteTrackEdit.Selection -> "批量移除"
                            is FavoriteTrackEdit.Dedupe -> "清理重复歌曲"
                            null -> "我的收藏"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = if (compactTopBar) 16.sp else 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentEdit is FavoriteTrackEdit.Selection) {
                        val allSelected = availableSelection.isNotEmpty() && selectedKeys == availableSelection
                        TextButton(
                            enabled = availableSelection.isNotEmpty(),
                            colors = ButtonDefaults.textButtonColors(contentColor = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.primary),
                            onClick = { trackEdit = currentEdit.selectAll(availableSelection) }
                        ) { Text(if (allSelected) "取消全选" else "全选") }
                    }
                    if (currentEdit is FavoriteTrackEdit.Dedupe) {
                        TextButton(
                            colors = ButtonDefaults.textButtonColors(contentColor = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.primary),
                            onClick = { trackEdit = currentEdit.smartSelectOrClear() }
                        ) { Text(if (selectedKeys.isNotEmpty()) "清空选择" else "智能勾选") }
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
                                    songSearchExpanded = false
                                    pendingStickTarget = null
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        val showTrackManageMenuItem = !showSongListTab && activeTracks.isNotEmpty()
                        XMusicMoreMenu(
                            description = "更多收藏操作",
                            tint = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant,
                            itemCount = if (showTrackManageMenuItem) 5 else 4
                        ) { dismiss ->
                            if (showTrackManageMenuItem) {
                                XMusicMenuItem(
                                    icon = if (isAllSelected) XMusicIcons.DeleteOutline else XMusicIcons.Edit,
                                    label = if (isAllSelected) "批量移除" else "整理当前分组",
                                    onClick = {
                                        dismiss()
                                        if (isAllSelected) {
                                            notice = null
                                            trackEdit = FavoriteTrackEdit.Selection(
                                                categoryId = ALL_FAVORITES_CATEGORY_ID,
                                                isAllScope = true,
                                                searchQuery = searchQuery.trim(),
                                                scopedTracks = playableTracks
                                            )
                                        } else {
                                            showManageDialog = true
                                        }
                                    }
                                )
                            }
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
                                icon = XMusicIcons.DeleteOutline,
                                label = "清理重复歌曲",
                                onClick = {
                                    dismiss()
                                    val groups = findDuplicateFavoriteGroups(categories)
                                    if (groups.isEmpty()) {
                                        postFeedback("收藏很整洁，未发现重复歌曲")
                                    } else {
                                        notice = null
                                        trackEdit = FavoriteTrackEdit.Dedupe(groups = groups)
                                    }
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

            if (currentEdit is FavoriteTrackEdit.Dedupe) {
                FavoriteDedupeEditor(
                    edit = currentEdit,
                    selectedKeys = selectedKeys,
                    notice = notice?.message,
                    bottomContentPadding = bottomContentPadding,
                    onSelect = { key, checked ->
                        trackEdit = (trackEdit as? FavoriteTrackEdit.Dedupe)?.select(key, checked)
                    },
                    onPlayTrack = { track -> onTrackClick(track, listOf(track)) },
                    onCancel = { finishEdit() },
                    onRemove = { confirmRemoval = true }
                )
            } else if (currentEdit != null && (editingCategory != null || (currentEdit as? FavoriteTrackEdit.Selection)?.isAllScope == true)) {
                val selectionEdit = currentEdit as? FavoriteTrackEdit.Selection
                val isAllScopeEdit = selectionEdit?.isAllScope == true
                val editorTracks = if (isAllScopeEdit) {
                    selectionEdit.scopedTracks ?: allUniqueTracks
                } else {
                    editingCategory?.tracks.orEmpty()
                }
                FavoriteTrackEditor(
                    edit = currentEdit,
                    categoryName = if (isAllScopeEdit) "全部收藏" else editingCategory?.name.orEmpty(),
                    tracks = editorTracks,
                    trackGroupBadges = if (isAllScopeEdit) trackGroupBadges else emptyMap(),
                    selectedKeys = selectedKeys,
                    notice = notice?.message,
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
                            else postFeedback("未能保存曲目顺序，请重试。")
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
                verticalArrangement = Arrangement.Top
            ) {
                if (showSongListTab) {
                    if (favoriteSongLists.isNotEmpty()) {
                        stickyHeader(key = "fav_sticky_toolbar", contentType = "sticky_toolbar") {
                            FavoriteStickyToolbar(
                                query = searchQuery,
                                placeholder = "歌单名称或作者",
                                sortBy = FavoriteSortBy.MANUAL,
                                sortOrder = FavoriteSortOrder.ASC,
                                isStuck = isToolbarStuck,
                                showSortButton = false,
                                isSongTab = false,
                                onQueryChange = { searchQuery = it },
                                onClearQuery = { searchQuery = "" },
                                onOpenSortSheet = {}
                            )
                        }
                        if (hasSearchQuery) {
                            item(key = "fav_toolbar_meta", contentType = "toolbar_meta") {
                                FavoriteToolbarMetaRow(
                                    query = searchQuery,
                                    filteredCount = filteredSongLists.size,
                                    totalCount = favoriteSongLists.size,
                                    isSongTab = false,
                                    unitLabel = "个歌单"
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
                        ) { index, songList ->
                            Box(modifier = Modifier.favoriteListSurface(index, filteredSongLists.lastIndex)) {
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
                            "歌名、歌手或专辑"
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
                                isSongTab = true,
                                playLabel = if (hasSearchQuery) "播放匹配" else "播放全部",
                                playEnabled = playableTracks.isNotEmpty(),
                                onPlayAll = { if (playableTracks.isNotEmpty()) onPlayAll(playableTracks) },
                                searchExpanded = songSearchExpanded,
                                onToggleSearch = { songSearchExpanded = !songSearchExpanded },
                                onQueryChange = { searchQuery = it },
                                onClearQuery = { searchQuery = "" },
                                onOpenSortSheet = {
                                    sortSheetFeedback = null
                                    showSortSheet = true
                                }
                            )
                        }

                        if (hasSearchQuery) {
                            item(key = "fav_toolbar_meta", contentType = "toolbar_meta") {
                                FavoriteToolbarMetaRow(
                                    query = searchQuery,
                                    filteredCount = filteredTracks.size,
                                    totalCount = sortedTracks.size,
                                    isSongTab = true,
                                    showClearFilter = !songSearchExpanded,
                                    onClearFilter = { searchQuery = "" }
                                )
                            }
                        }
                        if (extraMatchesInOtherCategories > 0) {
                            item(key = "fav_other_matches", contentType = "other_matches") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = XMusicSpacing.lg, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            selectedCategoryId = ALL_FAVORITES_CATEGORY_ID
                                            postFeedback("已切换到全部收藏")
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        modifier = Modifier.heightIn(min = 32.dp)
                                    ) {
                                        Text(
                                            text = "其他分组 +$extraMatchesInOtherCategories · 搜全部",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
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
                                                postFeedback("已切换到全部收藏")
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
                        ) { index, track ->
                            val trackKey = track.favoriteTrackKey()
                            val catCount = categoryCountByTrack[trackKey] ?: 0
                            XMusicTrackRow(
                                track = track,
                                showCover = true,
                                showCoverPlatformBadge = true,
                                removeFromCategoryLabel = if (isAllSelected) "取消收藏" else "从当前分组移除",
                                playback = rowPlayback,
                                extraTag = if (isAllSelected) trackGroupBadges[trackKey] else null,
                                onClick = { onTrackClick(track, playableTracks) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onManageFavorite = { onManageTrackCategories(track) },
                                onRemoveFromCategory = if (isAllSelected) {
                                    {
                                        val snaps = captureTrackRemovalSnapshots(categories, setOf(trackKey))
                                        val snapshot = snaps.firstOrNull()
                                        if (snapshot != null && snapshot.placements.size <= 1) {
                                            val restoration = buildRestorationMap(snaps)
                                            if (onRemoveTracksFromAllCategories(setOf(trackKey))) {
                                                val groupName = snapshot.placements.firstOrNull()?.categoryName ?: "收藏"
                                                postFeedback("已从「$groupName」移除") {
                                                    if (!onRestoreTracksToCategories(restoration)) {
                                                        postFeedback("原分组已不存在，无法撤销")
                                                    }
                                                }
                                            }
                                        } else if (snapshot != null) {
                                            multiGroupRemoveTarget = snapshot
                                        }
                                    }
                                } else {
                                    activeCategory?.let { cat ->
                                        {
                                            val snap = captureSingleCategoryRemovalSnapshot(cat, trackKey)
                                            val restoration = buildRestorationMap(listOfNotNull(snap))
                                            onRemoveFromCategory(track, cat.id)
                                            postFeedback("已从「${cat.name}」移除") {
                                                if (!onRestoreTracksToCategories(restoration)) {
                                                    postFeedback("原分组已不存在，无法撤销")
                                                }
                                            }
                                        }
                                    }
                                },
                                onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                                favoriteCategoryCount = catCount,
                                modifier = Modifier.favoriteListSurface(index, filteredTracks.lastIndex)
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
        var groupSearch by remember { mutableStateOf("") }
        val trimmedGroupSearch = groupSearch.trim()
        val shownCategories = remember(categories, trimmedGroupSearch) {
            if (trimmedGroupSearch.isBlank()) categories
            else categories.filter { it.name.contains(trimmedGroupSearch, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { showGroups = false },
            title = { Text("管理分组") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (categories.size > 6) {
                        XMusicInlineSearchBar(
                            query = groupSearch,
                            placeholder = "搜索分组",
                            onQueryChange = { groupSearch = it },
                            onClear = { groupSearch = "" },
                            accessibilityLabel = "搜索分组",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (shownCategories.isEmpty()) {
                        Text(
                            text = "未找到相关分组",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(shownCategories, key = { _, category -> category.id }) { _, category ->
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
                                        Text(
                                            text = if (category.isDefault) {
                                                "${category.tracks.size} 首 · 默认分组"
                                            } else {
                                                "${category.tracks.size} 首"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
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
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showGroups = false }) { Text("取消") }
            },
            confirmButton = {
                Button(onClick = {
                    showGroups = false
                    createInput = ""
                    showCreateDialog = true
                }) { Text("新建分组") }
            }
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
                        postFeedback("已切换为手动排序")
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
                        postFeedback("已切换为${selected.fullLabel(FavoriteSortOrder.ASC)}")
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
                            postFeedback("已切回手动排序，调整并保存后应用新顺序")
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

    if (confirmRemoval && currentEdit is FavoriteTrackEdit.Dedupe) {
        val fullySelectedGroups = currentEdit.groups.count { group ->
            group.entries.all { it.track.favoriteTrackKey() in selectedKeys }
        }
        val warningText = if (fullySelectedGroups > 0) {
            "注意：有 $fullySelectedGroups 组重复歌曲已全部勾选，移除后将不再保留。"
        } else {
            "将从所有所属分组中取消收藏所选的重复歌曲。"
        }
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text("移除 ${selectedKeys.size} 首重复歌曲？") },
            text = { Text(warningText) },
            confirmButton = {
                Button(
                    colors = removalColors(),
                    enabled = selectedKeys.isNotEmpty(),
                    onClick = {
                        confirmRemoval = false
                        val snaps = captureTrackRemovalSnapshots(categories, selectedKeys)
                        val restoration = buildRestorationMap(snaps)
                        val count = selectedKeys.size
                        if (onRemoveTracksFromAllCategories(selectedKeys)) {
                            finishEdit("已清理 $count 首重复歌曲") {
                                if (!onRestoreTracksToCategories(restoration)) {
                                    postFeedback("原分组已不存在，无法撤销")
                                }
                            }
                        } else {
                            postFeedback("未能移除曲目，请重试。")
                        }
                    }
                ) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) { Text("取消") }
            }
        )
    }

    if (confirmRemoval && currentEdit is FavoriteTrackEdit.Selection && (currentEdit.isAllScope || editingCategory != null)) {
        val isAllScopeEdit = currentEdit.isAllScope
        AlertDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text(if (isAllScopeEdit) "取消收藏 ${selectedKeys.size} 首曲目？" else "移除 ${selectedKeys.size} 首曲目？") },
            text = {
                Text(
                    when {
                        isAllScopeEdit -> "将从所有所属分组中取消收藏所选的 ${selectedKeys.size} 首曲目。"
                        editingCategory?.isDefault == true -> "将取消这些曲目的默认收藏。它们在其他分组中的收藏会保留。"
                        else -> "将从「${editingCategory?.name.orEmpty()}」移除所选曲目。它们在其他分组中的收藏会保留。"
                    }
                )
            },
            confirmButton = {
                Button(
                    colors = removalColors(),
                    enabled = selectedKeys.isNotEmpty(),
                    onClick = {
                        confirmRemoval = false
                        if (isAllScopeEdit) {
                            val snaps = captureTrackRemovalSnapshots(categories, selectedKeys)
                            val restoration = buildRestorationMap(snaps)
                            val count = selectedKeys.size
                            if (onRemoveTracksFromAllCategories(selectedKeys)) {
                                finishEdit("已从全部收藏移除 $count 首曲目") {
                                    if (!onRestoreTracksToCategories(restoration)) {
                                        postFeedback("原分组已不存在，无法撤销")
                                    }
                                }
                            } else {
                                postFeedback("未能移除曲目，请重试。")
                            }
                        } else if (editingCategory != null) {
                            val snaps = selectedKeys.mapNotNull { key ->
                                captureSingleCategoryRemovalSnapshot(editingCategory, key)
                            }
                            val restoration = buildRestorationMap(snaps)
                            val count = selectedKeys.size
                            if (onRemoveTracksFromCategory(currentEdit.categoryId, selectedKeys)) {
                                finishEdit("已从当前分组移除 $count 首曲目") {
                                    if (!onRestoreTracksToCategories(restoration)) {
                                        postFeedback("原分组已不存在，无法撤销")
                                    }
                                }
                            } else {
                                postFeedback("未能移除曲目，请重试。")
                            }
                        }
                    }
                ) { Text("移除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemoval = false }) { Text("取消") }
            }
        )
    }

    multiGroupRemoveTarget?.let { target ->
        val groupNames = target.placements.joinToString("、") { it.categoryName }
        AlertDialog(
            onDismissRequest = { multiGroupRemoveTarget = null },
            title = { Text("移除收藏？") },
            text = {
                Text("《${target.track.name}》同时收藏在「$groupNames」等 ${target.placements.size} 个分组中，确定从全部收藏移除吗？")
            },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = {
                        val track = target.track
                        multiGroupRemoveTarget = null
                        onManageTrackCategories(track)
                    }) { Text("调整分组", maxLines = 1, softWrap = false) }
                    Button(
                        colors = removalColors(),
                        onClick = {
                            val restoration = buildRestorationMap(listOf(target))
                            val trackKey = target.track.favoriteTrackKey()
                            val count = target.placements.size
                            multiGroupRemoveTarget = null
                            if (onRemoveTracksFromAllCategories(setOf(trackKey))) {
                                postFeedback("已从 $count 个分组移除收藏") {
                                    if (!onRestoreTracksToCategories(restoration)) {
                                        postFeedback("原分组已不存在，无法撤销")
                                    }
                                }
                            }
                        }
                    ) { Text("全部移除", maxLines = 1, softWrap = false) }
                }
            },
            dismissButton = {
                TextButton(onClick = { multiGroupRemoveTarget = null }) { Text("取消") }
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
    categoryName: String,
    tracks: List<Track>,
    trackGroupBadges: Map<FavoriteTrackKey, String>,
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
    val selection = edit as? FavoriteTrackEdit.Selection
    val isAllScope = selection?.isAllScope == true
    val displayTracks = order?.draft ?: tracks
    val rowKeys = remember(displayTracks) {
        val occurrences = mutableMapOf<FavoriteTrackKey, Int>()
        displayTracks.map { track ->
            val key = track.favoriteTrackKey()
            val occurrence = occurrences[key] ?: 0
            occurrences[key] = occurrence + 1
            "${key.platform.id}:${key.id}:$occurrence"
        }
    }
    val captionText = when {
        order != null -> "使用上移、下移按钮，保存后应用新顺序。"
        isAllScope && selection.searchQuery.isNotEmpty() ->
            "搜索「${selection.searchQuery}」匹配 ${displayTracks.size} 首 · 将从所有所属分组中取消收藏。"
        isAllScope -> "将从所有所属分组中取消收藏。"
        else -> "只从当前分组移除，其他分组中的收藏会保留。"
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
            .padding(bottom = bottomContentPadding)
    ) {
        Text(
            text = categoryName,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = captionText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(displayTracks, key = { index, _ -> rowKeys[index] }) { index, track ->
                val key = track.favoriteTrackKey()
                FavoriteTrackEditRow(
                    track = track,
                    sorting = order != null,
                    selected = key in selectedKeys,
                    groupBadge = trackGroupBadges[key],
                    canMoveUp = index > 0,
                    canMoveDown = index < displayTracks.lastIndex,
                    onSelect = { onSelect(key, it) },
                    onMoveUp = { onMove(index, index - 1) },
                    onMoveDown = { onMove(index, index + 1) }
                )
            }
            if (displayTracks.isEmpty()) {
                item(key = "track_editor_empty") {
                    Text(
                        text = if (isAllScope) "暂无收藏" else "该分组暂无歌曲",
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
    groupBadge: String?,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSelect: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val trackLabel = "${track.name}，${track.artist}，${track.platform.localizedName()}"
    val subtitle = buildList {
        add(track.artist)
        if (track.album.isNotBlank()) add(track.album)
        if (!groupBadge.isNullOrBlank()) add(groupBadge)
    }.joinToString(" · ")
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
                    Box {
                        XMusicCoverImage(
                            coverUrl = track.coverUrl,
                            contentDescription = null,
                            shape = RoundedCornerShape(XMusicRadius.sm),
                            placeholderIconSize = 20.dp,
                            borderWidth = 0.dp,
                            modifier = Modifier.size(44.dp)
                        )
                        XMusicCoverPlatformCornerBadge(
                            platform = track.platform,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 4.dp, bottom = 3.dp)
                        )
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(text = track.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = subtitle,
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
private fun FavoriteDedupeEditor(
    edit: FavoriteTrackEdit.Dedupe,
    selectedKeys: Set<FavoriteTrackKey>,
    notice: String?,
    bottomContentPadding: Dp,
    onSelect: (FavoriteTrackKey, Boolean) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit
) {
    val totalCount = remember(edit.groups) { edit.groups.sumOf { it.entries.size } }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
            .padding(bottom = bottomContentPadding)
    ) {
        Text(
            text = "发现 ${edit.groups.size} 组疑似重复（共 $totalCount 首）",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )
        Text(
            text = "每组建议保留 1 首。点击封面可试听辨别版本，移除后将从所有所属分组取消收藏。",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            itemsIndexed(edit.groups, key = { _, group -> group.key }) { _, group ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp)
                                .padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${group.displayTitle} · ${group.displayArtist}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${group.entries.size} 首",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurfaceVariant
                            )
                        }
                        group.entries.forEach { entry ->
                            val track = entry.track
                            val key = track.favoriteTrackKey()
                            val checked = key in selectedKeys
                            val isKeep = key == group.recommendedKeepKey
                            val groupBadge = when {
                                entry.categoryNames.isEmpty() -> ""
                                entry.categoryNames.size == 1 -> entry.categoryNames.first()
                                else -> "${entry.categoryNames.first()} 等${entry.categoryNames.size}个"
                            }
                            val durationText = formatTrackDuration(track.durationMs)
                            val metaText = listOfNotNull(
                                durationText.takeIf { it.isNotEmpty() },
                                track.album.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            val trackA11y = "${track.name}，${track.platform.localizedName()}"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (checked) colors.primaryContainer else Color.Transparent)
                                    .toggleable(value = checked, role = Role.Checkbox) { onSelect(key, it) }
                                    .semantics { contentDescription = "选择 $trackA11y" }
                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null)
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(XMusicRadius.sm))
                                        .clickable(role = Role.Button, onClickLabel = "试听 ${track.name}") {
                                            onPlayTrack(track)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box {
                                        XMusicCoverImage(
                                            coverUrl = track.coverUrl,
                                            contentDescription = "试听 ${track.name}",
                                            shape = RoundedCornerShape(XMusicRadius.sm),
                                            placeholderIconSize = 20.dp,
                                            borderWidth = 0.dp,
                                            modifier = Modifier.size(46.dp)
                                        )
                                        XMusicCoverPlatformCornerBadge(
                                            platform = track.platform,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(start = 4.dp, bottom = 3.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = track.name,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                            color = if (checked) colors.onPrimaryContainer else colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isKeep) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(colors.primary.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = "建议保留",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.primary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        XMusicTrackQualityBadge(qualities = track.availableQualities)
                                        if (metaText.isNotEmpty()) {
                                            Text(
                                                text = metaText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                        }
                                        if (groupBadge.isNotEmpty()) {
                                            Box(
                                                modifier = Modifier
                                                    .widthIn(max = 108.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(colors.surface)
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = groupBadge,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.onSurfaceVariant,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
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
        }
        notice?.let { FavoriteNotice(it) }
        HorizontalDivider(color = colors.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) {
                Text("取消", maxLines = 1, softWrap = false)
            }
            Button(
                onClick = onRemove,
                colors = removalColors(),
                enabled = selectedKeys.isNotEmpty(),
                modifier = Modifier.height(48.dp)
            ) {
                Text(
                    text = if (selectedKeys.isEmpty()) "移除所选" else "移除所选（${selectedKeys.size}）",
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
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

/** 每行独立复用，只在首尾留圆角，滚动时呈现一张连续的列表卡片。 */
@Composable
private fun Modifier.favoriteListSurface(index: Int, lastIndex: Int): Modifier {
    val top = if (index == 0) 19.dp else 0.dp
    val bottom = if (index == lastIndex) 19.dp else 0.dp
    return padding(horizontal = XMusicSpacing.lg)
        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(top, top, bottom, bottom))
        .padding(
            start = 6.dp, end = 6.dp,
            top = if (index == 0) 6.dp else 1.dp,
            bottom = if (index == lastIndex) 6.dp else 1.dp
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
                item.author.takeIf { it.isNotBlank() },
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
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, CircleShape)
            .festivalSelection(selected, CircleShape)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) {
                LocalFestivalSkin.current?.color("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class FavoriteFeedback(
    val id: Long,
    val message: String,
    val undoAction: (() -> Unit)? = null
)

private const val LARGE_FAVORITE_SORT_THRESHOLD = 200
