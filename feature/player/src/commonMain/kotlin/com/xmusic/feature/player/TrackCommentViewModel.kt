package com.xmusic.feature.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentItem
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.Track
import com.xmusic.core.source.comment.TrackCommentGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 歌曲评论区状态控制器：
 * - 独立于 500ms 播放进度轮询，避免无谓重组；
 * - 支持热门/最新懒加载、切歌防打断提示、分页去重与并发代次防串台；
 * - 在后台预展平多层盖楼结构（[CommentDisplayRow]）保障 LazyColumn 滚动帧率。
 */
class TrackCommentViewModel(
    private val commentGateway: TrackCommentGateway,
    private val scope: CoroutineScope
) {
    internal data class ReplyExpansionState(
        val isExpanded: Boolean = false,
        val remoteItems: List<CommentItem> = emptyList(),
        val nextCursor: String? = null,
        val remoteTotalCount: Int? = null,
        val hasMoreRemote: Boolean = false,
        val remoteExhausted: Boolean = false,
        val isLoading: Boolean = false,
        val errorMessage: String? = null
    )

    private val _state = MutableStateFlow(CommentSheetUiState())
    val state: StateFlow<CommentSheetUiState> = _state.asStateFlow()

    private val replyStates = mutableMapOf<String, ReplyExpansionState>()
    private val replyJobs = mutableMapOf<String, Job>()
    private var hotJob: Job? = null
    private var newJob: Job? = null
    private var hotGeneration: Long = 0L
    private var newGeneration: Long = 0L
    private var sessionGeneration: Long = 0L

    fun open(track: Track) {
        cancelPendingJobs()
        sessionGeneration++
        hotGeneration++
        newGeneration++
        replyStates.clear()
        val supported = commentGateway.isSupported(track.platform)
        _state.value = CommentSheetUiState(
            isOpen = true,
            lockedTrack = track,
            currentPlayingTrack = track,
            activeSort = CommentSort.HOT,
            isSupported = supported,
            hotTab = CommentTabUiState(),
            newTab = CommentTabUiState()
        )
        if (supported) {
            fetchTab(CommentSort.HOT, reset = true)
        }
    }

    fun close() {
        cancelPendingJobs()
        sessionGeneration++
        hotGeneration++
        newGeneration++
        replyStates.clear()
        _state.update { it.copy(isOpen = false) }
    }

    fun selectSort(sort: CommentSort) {
        val current = _state.value
        if (!current.isOpen || current.activeSort == sort) return
        _state.update { it.copy(activeSort = sort) }
        val targetTab = if (sort == CommentSort.HOT) current.hotTab else current.newTab
        if (current.isSupported && !targetTab.loaded && !targetTab.isLoading) {
            fetchTab(sort, reset = false)
        }
    }

    fun onCurrentTrackChanged(track: Track?) {
        _state.update { current ->
            if (!current.isOpen) return@update current
            current.copy(currentPlayingTrack = track)
        }
    }

    fun syncToCurrentTrack() {
        val nextTrack = _state.value.currentPlayingTrack ?: return
        open(nextTrack)
    }

    fun refresh() {
        val current = _state.value
        if (!current.isOpen || !current.isSupported) return
        val track = current.lockedTrack
        val supportsRemote = track != null && commentGateway.supportsReplies(track)
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
        replyStates.clear()
        sessionGeneration++
        val otherSort = if (current.activeSort == CommentSort.HOT) CommentSort.NEW else CommentSort.HOT
        updateTab(otherSort) { prev ->
            if (prev.rawItems.isEmpty()) prev
            else prev.copy(displayRows = flattenComments(prev.rawItems, emptyMap(), supportsRemote))
        }
        fetchTab(current.activeSort, reset = true)
    }

    fun loadMore() {
        val current = _state.value
        if (!current.isOpen || !current.isSupported) return
        val tab = current.currentTab
        if (tab.isLoading || tab.isLoadingMore || !tab.hasMore) return
        fetchTab(current.activeSort, reset = false, append = true)
    }

    fun toggleRepliesExpanded(rootId: String) {
        val current = _state.value
        val track = current.lockedTrack ?: return
        val fallbackTab = if (current.activeSort == CommentSort.HOT) current.newTab else current.hotTab
        val rootItem = current.currentTab.rawItems.firstOrNull { it.id == rootId }
            ?: fallbackTab.rawItems.firstOrNull { it.id == rootId }
            ?: return

        val prev = replyStates[rootId] ?: ReplyExpansionState()
        if (prev.isLoading) return

        val supportsRemote = commentGateway.supportsReplies(track)
        val mergedCount = mergeRepliesById(rootItem.replies, prev.remoteItems).size
        val hasUnfetchedRemote = supportsRemote &&
            !prev.remoteExhausted &&
            (prev.hasMoreRemote || (prev.remoteItems.isEmpty() && rootItem.replyTotalCount > mergedCount))

        // 1. 失败重试，或首次展开但本地仅有 <=2 条且远端还有更多时：直接拉取远端
        if (prev.errorMessage != null ||
            (!prev.isExpanded && hasUnfetchedRemote && mergedCount <= INITIAL_VISIBLE_REPLIES) ||
            (prev.isExpanded && hasUnfetchedRemote)
        ) {
            fetchMoreReplies(track, rootItem, prev)
            return
        }

        // 2. 否则纯本地展开/收起（已拉取的远端缓存保留在 remoteItems 中，二次展开免重复请求）
        val nextExpanded = !prev.isExpanded
        replyStates[rootId] = prev.copy(isExpanded = nextExpanded, errorMessage = null)
        refreshFlattenedForRoot(rootId, supportsRemote)
    }

    fun collapseReplies(rootId: String) {
        val track = _state.value.lockedTrack ?: return
        replyJobs.remove(rootId)?.cancel()
        val prev = replyStates[rootId] ?: ReplyExpansionState()
        replyStates[rootId] = prev.copy(isExpanded = false, isLoading = false, errorMessage = null)
        refreshFlattenedForRoot(rootId, commentGateway.supportsReplies(track))
    }

    private fun fetchMoreReplies(
        track: Track,
        rootItem: CommentItem,
        prev: ReplyExpansionState
    ) {
        val rootId = rootItem.id
        val targetId = rootItem.replyTargetId?.takeIf { it.isNotBlank() } ?: rootId
        val sessionGen = sessionGeneration
        val supportsRemote = commentGateway.supportsReplies(track)
        replyJobs.remove(rootId)?.cancel()
        replyStates[rootId] = prev.copy(isExpanded = true, isLoading = true, errorMessage = null)
        refreshFlattenedForRoot(rootId, supportsRemote)

        var launchedJob: Job? = null
        val job = scope.launch {
            try {
                val result = commentGateway.getReplies(
                    track = track,
                    rootCommentId = targetId,
                    cursor = prev.nextCursor,
                    limit = REPLY_PAGE_LIMIT
                )
                ensureActive()
                val latest = _state.value
                val locked = latest.lockedTrack
                if (!latest.isOpen ||
                    sessionGeneration != sessionGen ||
                    locked == null ||
                    locked.id != track.id ||
                    locked.platform != track.platform
                ) {
                    return@launch
                }

                val latestState = replyStates[rootId] ?: prev
                when (result) {
                    is AppResult.Success -> {
                        val page = result.data
                        val mergedRemote = mergeRepliesById(latestState.remoteItems, page.items)
                        val noProgress = page.items.isEmpty() ||
                            mergedRemote.size == latestState.remoteItems.size ||
                            (page.nextCursor != null && page.nextCursor == latestState.nextCursor)
                        val totalMerged = mergeRepliesById(rootItem.replies, mergedRemote).size
                        val pageTotal = page.totalCount
                        val updatedRemoteTotal = maxOf(
                            latestState.remoteTotalCount ?: 0,
                            pageTotal ?: 0
                        ).takeIf { it > 0 }
                        val hasAuthoritativeTotal = pageTotal != null && pageTotal > 0
                        val serverTotal = maxOf(rootItem.replyTotalCount, updatedRemoteTotal ?: 0)
                        val exhausted = !page.hasMore ||
                            noProgress ||
                            (hasAuthoritativeTotal && serverTotal > 0 && totalMerged >= serverTotal)
                        replyStates[rootId] = latestState.copy(
                            isExpanded = true,
                            remoteItems = mergedRemote,
                            nextCursor = if (exhausted) null else page.nextCursor,
                            remoteTotalCount = updatedRemoteTotal,
                            hasMoreRemote = !exhausted && page.hasMore,
                            remoteExhausted = exhausted,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                    is AppResult.Failure -> {
                        replyStates[rootId] = latestState.copy(
                            isExpanded = true,
                            isLoading = false,
                            errorMessage = result.error.message
                        )
                    }
                }
                refreshFlattenedForRoot(rootId, supportsRemote)
            } finally {
                if (launchedJob != null && replyJobs[rootId] === launchedJob) {
                    replyJobs.remove(rootId)
                }
                val latestState = replyStates[rootId]
                if (sessionGeneration == sessionGen && latestState?.isLoading == true) {
                    replyStates[rootId] = latestState.copy(isLoading = false)
                    refreshFlattenedForRoot(rootId, supportsRemote)
                }
            }
        }
        launchedJob = job
        if (!job.isCompleted) {
            replyJobs[rootId] = job
        }
    }

    private fun refreshFlattenedForRoot(rootId: String, supportsRemoteReplies: Boolean) {
        val snapshot = replyStates.toMap()
        _state.update { current ->
            val updateHot = current.hotTab.rawItems.any { it.id == rootId }
            val updateNew = current.newTab.rawItems.any { it.id == rootId }
            current.copy(
                hotTab = if (updateHot) {
                    current.hotTab.copy(
                        displayRows = flattenComments(current.hotTab.rawItems, snapshot, supportsRemoteReplies)
                    )
                } else {
                    current.hotTab
                },
                newTab = if (updateNew) {
                    current.newTab.copy(
                        displayRows = flattenComments(current.newTab.rawItems, snapshot, supportsRemoteReplies)
                    )
                } else {
                    current.newTab
                }
            )
        }
    }

    private fun fetchTab(
        sort: CommentSort,
        reset: Boolean,
        append: Boolean = false
    ) {
        val track = _state.value.lockedTrack ?: return
        val activeJob = if (sort == CommentSort.HOT) hotJob else newJob
        activeJob?.cancel()

        val gen = if (sort == CommentSort.HOT) ++hotGeneration else ++newGeneration
        val cursor = if (append) {
            if (sort == CommentSort.HOT) _state.value.hotTab.nextCursor else _state.value.newTab.nextCursor
        } else {
            null
        }

        updateTab(sort) { prev ->
            if (append) {
                prev.copy(isLoadingMore = true, errorMessage = null)
            } else if (reset && prev.rawItems.isEmpty()) {
                CommentTabUiState(isLoading = true)
            } else {
                prev.copy(isLoading = true, errorMessage = null)
            }
        }

        val job = scope.launch {
            val result = commentGateway.getComments(
                track = track,
                sort = sort,
                cursor = cursor,
                limit = PAGE_LIMIT
            )
            ensureActive()
            val latest = _state.value
            val locked = latest.lockedTrack
            if (!latest.isOpen || locked == null || locked.id != track.id || locked.platform != track.platform) {
                return@launch
            }
            val currentTabGen = if (sort == CommentSort.HOT) hotGeneration else newGeneration
            if (gen != currentTabGen) {
                return@launch
            }
            val expandedSnapshot = replyStates.toMap()
            val supportsRemote = commentGateway.supportsReplies(track)
            when (result) {
                is AppResult.Success -> {
                    val page = result.data
                    updateTab(sort) { prev ->
                        val merged = if (append) {
                            mergeRepliesById(prev.rawItems, page.items)
                        } else {
                            mergeRepliesById(emptyList(), page.items)
                        }
                        val noProgress = append && (
                            page.items.isEmpty() ||
                                merged.size == prev.rawItems.size ||
                                page.nextCursor == prev.nextCursor
                            )
                        val effectiveHasMore = page.hasMore && !noProgress
                        val effectiveNextCursor = if (effectiveHasMore) page.nextCursor else null
                        prev.copy(
                            loaded = true,
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = null,
                            totalCount = if (append) (page.totalCount ?: prev.totalCount) else page.totalCount,
                            nextCursor = effectiveNextCursor,
                            hasMore = effectiveHasMore,
                            rawItems = merged,
                            displayRows = flattenComments(merged, expandedSnapshot, supportsRemote)
                        )
                    }
                }
                is AppResult.Failure -> {
                    updateTab(sort) { prev ->
                        prev.copy(
                            loaded = prev.rawItems.isNotEmpty(),
                            isLoading = false,
                            isLoadingMore = false,
                            errorMessage = result.error.message
                        )
                    }
                }
            }
        }

        if (sort == CommentSort.HOT) {
            hotJob = job
        } else {
            newJob = job
        }
    }

    private fun updateTab(
        sort: CommentSort,
        transform: (CommentTabUiState) -> CommentTabUiState
    ) {
        _state.update { current ->
            when (sort) {
                CommentSort.HOT -> current.copy(hotTab = transform(current.hotTab))
                CommentSort.NEW -> current.copy(newTab = transform(current.newTab))
            }
        }
    }

    private fun cancelPendingJobs() {
        hotJob?.cancel()
        hotJob = null
        newJob?.cancel()
        newJob = null
        replyJobs.values.forEach { it.cancel() }
        replyJobs.clear()
    }

    companion object {
        private const val PAGE_LIMIT = 20
        private const val REPLY_PAGE_LIMIT = 10
        private const val INITIAL_VISIBLE_REPLIES = 2
        private const val MAX_TREE_DEPTH = 12

        internal fun flattenComments(
            items: List<CommentItem>,
            replyStates: Map<String, ReplyExpansionState> = emptyMap(),
            supportsRemoteReplies: Boolean = false
        ): List<CommentDisplayRow> {
            if (items.isEmpty()) return emptyList()
            val rows = ArrayList<CommentDisplayRow>(items.size * 2)
            for (root in items) {
                val rState = replyStates[root.id] ?: ReplyExpansionState()
                val mergedTopReplies = mergeRepliesById(root.replies, rState.remoteItems)
                val allKnownFloors = mutableListOf<PendingFloor>()
                val visitedIds = hashSetOf(root.id)
                for (reply in mergedTopReplies) {
                    collectFloorNodes(
                        node = reply,
                        rootAuthorName = root.userName,
                        depth = 1,
                        visitedIds = visitedIds,
                        out = allKnownFloors
                    )
                }

                val hasAnyReplies = allKnownFloors.isNotEmpty() || (supportsRemoteReplies && root.replyTotalCount > 0)
                rows += CommentDisplayRow.RootRow(
                    rowKey = "root:${root.id}",
                    item = root,
                    hasReplies = hasAnyReplies
                )
                if (!hasAnyReplies) continue

                val isExpanded = rState.isExpanded
                // 酷我仅提供最多三条内嵌预览，直接显示，避免让用户为最后一条预览再展开一次。
                val previewOnly = !supportsRemoteReplies && root.replyTotalCount > 0 && allKnownFloors.size <= 3
                val visibleFloors = if (isExpanded || previewOnly) {
                    allKnownFloors
                } else {
                    allKnownFloors.take(INITIAL_VISIBLE_REPLIES)
                }

                val effectiveTotal = maxOf(root.replyTotalCount, rState.remoteTotalCount ?: 0)
                val serverRemaining = if (supportsRemoteReplies && !rState.remoteExhausted) {
                    (effectiveTotal - allKnownFloors.size).coerceAtLeast(0)
                } else {
                    0
                }
                val canLoadMoreRemote = supportsRemoteReplies &&
                    !rState.remoteExhausted &&
                    (rState.hasMoreRemote || (rState.remoteItems.isEmpty() && serverRemaining > 0))
                val hiddenCount = (maxOf(allKnownFloors.size, if (supportsRemoteReplies && !rState.remoteExhausted) effectiveTotal else 0) - visibleFloors.size)
                    .coerceAtLeast(0)
                val showToggleRow = canLoadMoreRemote ||
                    hiddenCount > 0 ||
                    (isExpanded && !previewOnly && allKnownFloors.size > INITIAL_VISIBLE_REPLIES) ||
                    rState.isLoading ||
                    rState.errorMessage != null

                visibleFloors.forEachIndexed { idx, floor ->
                    rows += CommentDisplayRow.ReplyFloorRow(
                        rowKey = "floor:${root.id}:${floor.item.id}:$idx",
                        rootId = root.id,
                        item = floor.item,
                        isOp = floor.isOp,
                        isFirstInRoot = idx == 0,
                        isLastInRoot = !showToggleRow && idx == visibleFloors.lastIndex
                    )
                }

                if (showToggleRow) {
                    rows += CommentDisplayRow.ReplyToggleRow(
                        rowKey = "toggle:${root.id}",
                        rootId = root.id,
                        hiddenCount = hiddenCount,
                        isExpanded = isExpanded,
                        isLoading = rState.isLoading,
                        errorMessage = rState.errorMessage,
                        canLoadMoreRemote = canLoadMoreRemote,
                        hasVisibleFloors = visibleFloors.isNotEmpty()
                    )
                }
            }
            return rows
        }

        private fun mergeRepliesById(
            preview: List<CommentItem>,
            remote: List<CommentItem>
        ): List<CommentItem> {
            if (remote.isEmpty()) return preview
            val seen = LinkedHashSet<String>(preview.size + remote.size)
            val merged = ArrayList<CommentItem>(preview.size + remote.size)
            for (item in preview) {
                if (seen.add(item.id)) merged += item
            }
            for (item in remote) {
                if (seen.add(item.id)) merged += item
            }
            return merged
        }

        private data class PendingFloor(
            val item: CommentItem,
            val isOp: Boolean
        )

        private fun collectFloorNodes(
            node: CommentItem,
            rootAuthorName: String,
            depth: Int,
            visitedIds: MutableSet<String>,
            out: MutableList<PendingFloor>
        ) {
            if (depth > MAX_TREE_DEPTH || !visitedIds.add(node.id)) return
            val validRootAuthor = rootAuthorName.isNotBlank() &&
                rootAuthorName != "匿名用户" &&
                rootAuthorName != "原评论"
            out += PendingFloor(
                item = node,
                isOp = validRootAuthor && node.userName == rootAuthorName
            )
            for (child in node.replies) {
                collectFloorNodes(
                    node = child,
                    rootAuthorName = rootAuthorName,
                    depth = depth + 1,
                    visitedIds = visitedIds,
                    out = out
                )
            }
        }
    }
}
