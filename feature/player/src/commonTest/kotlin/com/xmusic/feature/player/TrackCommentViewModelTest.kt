package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentItem
import com.xmusic.core.model.CommentPage
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.source.comment.TrackCommentGateway
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TrackCommentViewModelTest {

    @Test
    fun `仅有预览时直接展示三条且不影响可分页平台`() {
        val root = CommentItem(
            id = "主评", userName = "甲", content = "主评内容", replyTotalCount = 45,
            replies = (1..3).map { CommentItem(id = "回复$it", userName = "乙", content = "内容$it") }
        )
        val preview = TrackCommentViewModel.flattenComments(listOf(root))
        assertEquals(3, preview.filterIsInstance<CommentDisplayRow.ReplyFloorRow>().size)
        assertTrue((preview.last() as CommentDisplayRow.ReplyFloorRow).isLastInRoot)
        assertTrue(preview.none { it is CommentDisplayRow.ReplyToggleRow })
        val remote = TrackCommentViewModel.flattenComments(listOf(root), supportsRemoteReplies = true)
        assertEquals(2, remote.filterIsInstance<CommentDisplayRow.ReplyFloorRow>().size)
        assertEquals(43, (remote.last() as CommentDisplayRow.ReplyToggleRow).hiddenCount)
    }

    private class FakeCommentGateway(
        private val supported: Set<MusicPlatform> = setOf(MusicPlatform.WY, MusicPlatform.TX),
        private val remoteRepliesSupported: Set<MusicPlatform> = emptySet(),
        private val replyHandler: suspend (Track, String, String?) -> AppResult<CommentPage> = { track, _, _ ->
            AppResult.Failure(AppError.UnsupportedAction("不支持"))
        },
        private val handler: suspend (Track, CommentSort, String?) -> AppResult<CommentPage>
    ) : TrackCommentGateway {
        val calls = mutableListOf<Triple<String, CommentSort, String?>>()
        val replyCalls = mutableListOf<Pair<String, String?>>()

        override fun isSupported(platform: MusicPlatform): Boolean = platform in supported
        override fun supportsReplies(platform: MusicPlatform): Boolean = platform in remoteRepliesSupported
        override fun supportedPlatforms(): Set<MusicPlatform> = supported

        override suspend fun getComments(
            track: Track,
            sort: CommentSort,
            cursor: String?,
            limit: Int
        ): AppResult<CommentPage> {
            calls += Triple(track.id, sort, cursor)
            return handler(track, sort, cursor)
        }

        override suspend fun getReplies(
            track: Track,
            rootCommentId: String,
            cursor: String?,
            limit: Int
        ): AppResult<CommentPage> {
            replyCalls += rootCommentId to cursor
            return replyHandler(track, rootCommentId, cursor)
        }
    }

    private fun wyTrack(id: String = "1") = Track(
        id = id,
        songMid = id,
        name = "歌曲$id",
        artist = "歌手",
        platform = MusicPlatform.WY
    )

    @Test
    fun `lazy loads new tab only when selected and supports track change prompt`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway { track, sort, _ ->
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(CommentItem(id = "${track.id}_${sort.name}_1", userName = "用户", content = "正文")),
                    totalCount = 10,
                    nextCursor = null,
                    hasMore = false
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)

        val t1 = wyTrack("1")
        val t2 = wyTrack("2")
        vm.open(t1)
        vmScope.advanceUntilIdle()

        assertTrue(vm.state.value.isOpen)
        assertEquals(1, gateway.calls.size)
        assertEquals(CommentSort.HOT, gateway.calls.first().second)

        // 后台切歌不打断当前阅读，只亮起提示
        vm.onCurrentTrackChanged(t2)
        assertTrue(vm.state.value.hasTrackChanged)
        assertEquals("1", vm.state.value.lockedTrack?.id)

        // 切换到最新 Tab 才发起懒加载
        vm.selectSort(CommentSort.NEW)
        vmScope.advanceUntilIdle()
        assertEquals(2, gateway.calls.size)
        assertEquals(CommentSort.NEW, gateway.calls.last().second)

        // 手动同步至新曲目
        vm.syncToCurrentTrack()
        vmScope.advanceUntilIdle()
        assertFalse(vm.state.value.hasTrackChanged)
        assertEquals("2", vm.state.value.lockedTrack?.id)
    }

    @Test
    fun `deduplicates paginated items and handles unsupported platform`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway { track, sort, cursor ->
            if (cursor == null) {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(
                            CommentItem(id = "c1", userName = "A", content = "第一条"),
                            CommentItem(id = "c2", userName = "B", content = "第二条")
                        ),
                        totalCount = 3,
                        nextCursor = "2",
                        hasMore = true
                    )
                )
            } else {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(
                            CommentItem(id = "c2", userName = "B", content = "重复的第二条"),
                            CommentItem(id = "c3", userName = "C", content = "第三条")
                        ),
                        totalCount = 3,
                        nextCursor = null,
                        hasMore = false
                    )
                )
            }
        }
        val vm = TrackCommentViewModel(gateway, vmScope)

        vm.open(wyTrack("1"))
        vmScope.advanceUntilIdle()
        assertEquals(2, vm.state.value.hotTab.rawItems.size)

        vm.loadMore()
        vmScope.advanceUntilIdle()
        assertEquals(listOf("c1", "c2", "c3"), vm.state.value.hotTab.rawItems.map { it.id })
        assertFalse(vm.state.value.hotTab.hasMore)

        vm.open(wyTrack("local").copy(platform = MusicPlatform.LOCAL))
        assertFalse(vm.state.value.isSupported)
    }

    @Test
    fun `flattens nested replies safely with collapse and cycle guard`() {
        val nested = CommentItem(
            id = "root",
            userName = "楼主",
            content = "主评",
            replies = listOf(
                CommentItem(
                    id = "r1",
                    userName = "甲",
                    content = "2楼",
                    replies = listOf(
                        CommentItem(
                            id = "r1_1",
                            userName = "楼主",
                            replyToUser = "甲",
                            content = "",
                            images = listOf("https://example.com/reply.jpg")
                        )
                    )
                ),
                CommentItem(id = "r2", userName = "乙", content = "另一条2楼"),
                CommentItem(id = "r3", userName = "丙", content = "第三条2楼")
            )
        )

        val collapsed = TrackCommentViewModel.flattenComments(listOf(nested))
        // 1 Root + 2 ReplyFloors (r1, r1_1) + 1 ReplyToggleRow
        assertEquals(4, collapsed.size)
        val toggle = collapsed.last() as CommentDisplayRow.ReplyToggleRow
        assertEquals(2, toggle.hiddenCount)
        assertFalse(toggle.isExpanded)

        val expanded = TrackCommentViewModel.flattenComments(
            listOf(nested),
            mapOf("root" to TrackCommentViewModel.ReplyExpansionState(isExpanded = true))
        )
        // 1 Root + 4 ReplyFloors + 1 ReplyToggleRow
        assertEquals(6, expanded.size)
        val opFloor = expanded[2] as CommentDisplayRow.ReplyFloorRow
        assertTrue(opFloor.isOp)
        assertEquals(listOf("https://example.com/reply.jpg"), opFloor.item.images)
    }

    @Test
    fun `stale loadMore response cannot overwrite refreshed or switched tab`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        var callCount = 0
        val gateway = FakeCommentGateway { track, sort, cursor ->
            callCount++
            if (cursor == "page2") {
                // 模拟慢请求被取消/过期
                kotlinx.coroutines.delay(500)
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(CommentItem(id = "stale_p2", userName = "旧页", content = "不应写入")),
                        totalCount = 99,
                        hasMore = false
                    )
                )
            } else {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(CommentItem(id = "fresh_${callCount}", userName = "新", content = "最新")),
                        totalCount = 2,
                        nextCursor = "page2",
                        hasMore = true
                    )
                )
            }
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("1"))
        vmScope.advanceUntilIdle()
        vm.loadMore()
        // 在 loadMore 尚未完成时立即刷新
        vm.refresh()
        vmScope.advanceUntilIdle()
        assertEquals(1, vm.state.value.hotTab.rawItems.size)
        assertFalse(vm.state.value.hotTab.rawItems.any { it.id == "stale_p2" })
    }

    @Test
    fun `placeholder author name does not mark reply as OP and failure allows retry on tab switch`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        var failFirstHot = true
        val gateway = FakeCommentGateway { track, sort, _ ->
            if (sort == CommentSort.HOT && failFirstHot) {
                failFirstHot = false
                AppResult.Failure(AppError.Network("临时失败"))
            } else {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(
                            CommentItem(
                                id = "anon_root",
                                userName = "匿名用户",
                                content = "主评",
                                replies = listOf(CommentItem(id = "r1", userName = "匿名用户", content = "回复"))
                            )
                        )
                    )
                )
            }
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("1"))
        vmScope.advanceUntilIdle()
        // 首次失败不应标记 loaded=true，切走再切回可自动重试
        assertFalse(vm.state.value.hotTab.loaded)
        vm.selectSort(CommentSort.NEW)
        vmScope.advanceUntilIdle()
        vm.selectSort(CommentSort.HOT)
        vmScope.advanceUntilIdle()
        assertTrue(vm.state.value.hotTab.loaded)
        val floor = vm.state.value.hotTab.displayRows[1] as CommentDisplayRow.ReplyFloorRow
        assertFalse(floor.isOp)
    }

    @Test
    fun `fetches remote sub-replies on demand with dedupe pagination and cached collapse`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway(
            supported = setOf(MusicPlatform.TX),
            remoteRepliesSupported = setOf(MusicPlatform.TX),
            replyHandler = { track, _, cursor ->
                if (cursor == null) {
                    AppResult.Success(
                        CommentPage(
                            platform = track.platform,
                            sort = CommentSort.HOT,
                            items = listOf(
                                CommentItem(id = "r1", userName = "预览者", content = "预览重复"),
                                CommentItem(id = "r2", userName = "二号", content = "新拉取1")
                            ),
                            totalCount = 3,
                            nextCursor = "2",
                            hasMore = true
                        )
                    )
                } else {
                    AppResult.Success(
                        CommentPage(
                            platform = track.platform,
                            sort = CommentSort.HOT,
                            items = listOf(CommentItem(id = "r3", userName = "三号", content = "新拉取2")),
                            totalCount = 3,
                            nextCursor = null,
                            hasMore = false
                        )
                    )
                }
            }
        ) { track, sort, _ ->
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(
                        CommentItem(
                            id = "root_1",
                            userName = "楼主",
                            content = "主评",
                            replies = listOf(CommentItem(id = "r1", userName = "预览者", content = "预览")),
                            replyTotalCount = 3,
                            replyTargetId = "1!root"
                        )
                    )
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("t1").copy(platform = MusicPlatform.TX))
        vmScope.advanceUntilIdle()

        // 初始有 1 条预览 + 1 个展开按钮（提示剩余 2 条）
        val initialToggle = vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow
        assertEquals(2, initialToggle.hiddenCount)
        assertTrue(initialToggle.canLoadMoreRemote)

        // 第一次点击：拉取第 1 页并去重合并（r1, r2）
        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertEquals(1, gateway.replyCalls.size)
        assertEquals("1!root", gateway.replyCalls.first().first)
        val afterP1Toggle = vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow
        assertTrue(afterP1Toggle.canLoadMoreRemote)

        // 第二次点击：拉取第 2 页（r1, r2, r3），已全部拉完
        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertEquals(2, gateway.replyCalls.size)
        val afterP2Toggle = vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow
        assertFalse(afterP2Toggle.canLoadMoreRemote)
        assertTrue(afterP2Toggle.isExpanded)

        // 第三次点击：收起；第四次点击：直接展开缓存，不再发网络请求
        vm.toggleRepliesExpanded("root_1")
        assertFalse((vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow).isExpanded)
        vm.toggleRepliesExpanded("root_1")
        assertTrue((vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow).isExpanded)
        assertEquals(2, gateway.replyCalls.size)
    }

    @Test
    fun `switching tabs while sub-reply is loading does not wedge isLoading or drop result`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway(
            supported = setOf(MusicPlatform.TX),
            remoteRepliesSupported = setOf(MusicPlatform.TX),
            replyHandler = { track, _, _ ->
                kotlinx.coroutines.delay(200)
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = CommentSort.HOT,
                        items = listOf(
                            CommentItem(id = "r2", userName = "二号", content = "迟到但有效1"),
                            CommentItem(id = "r3", userName = "三号", content = "迟到但有效2")
                        ),
                        totalCount = 3,
                        hasMore = false
                    )
                )
            }
        ) { track, sort, _ ->
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(
                        CommentItem(
                            id = "root_1",
                            userName = "楼主",
                            content = "主评",
                            replies = listOf(CommentItem(id = "r1", userName = "一楼", content = "预览")),
                            replyTotalCount = 3
                        )
                    )
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("t1").copy(platform = MusicPlatform.TX))
        vmScope.advanceUntilIdle()

        vm.toggleRepliesExpanded("root_1")
        vm.selectSort(CommentSort.NEW)
        vmScope.advanceUntilIdle()
        vm.selectSort(CommentSort.HOT)

        val rows = vm.state.value.hotTab.displayRows
        val toggle = rows.last() as CommentDisplayRow.ReplyToggleRow
        assertFalse(toggle.isLoading)
        assertTrue(toggle.isExpanded)
        assertEquals(5, rows.size) // 1 Root + 3 Floors + 1 Toggle
    }

    @Test
    fun `refresh clears reply cache and collapseReplies keeps cached items collapsed`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        var refreshRound = 0
        val gateway = FakeCommentGateway(
            supported = setOf(MusicPlatform.TX),
            remoteRepliesSupported = setOf(MusicPlatform.TX),
            replyHandler = { track, _, _ ->
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = CommentSort.HOT,
                        items = listOf(CommentItem(id = "r2_$refreshRound", userName = "二号", content = "第${refreshRound}轮")),
                        totalCount = 5,
                        nextCursor = "2",
                        hasMore = true
                    )
                )
            }
        ) { track, sort, _ ->
            refreshRound++
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(
                        CommentItem(
                            id = "root_1",
                            userName = "楼主",
                            content = "主评",
                            replyTotalCount = 5
                        )
                    )
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("t1").copy(platform = MusicPlatform.TX))
        vmScope.advanceUntilIdle()

        // 0 预览楼层时 ReplyToggleRow.hasVisibleFloors == false
        val initialToggle = vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow
        assertFalse(initialToggle.hasVisibleFloors)

        // 拉取第 1 页后仍有更多 -> 调用 collapseReplies 收起并保留缓存
        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertTrue((vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow).canLoadMoreRemote)
        vm.collapseReplies("root_1")
        assertFalse((vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow).isExpanded)

        // refresh 应清空旧回复缓存，需要重新发起远端请求
        vm.refresh()
        vmScope.advanceUntilIdle()
        assertEquals(1, gateway.replyCalls.size)
        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertEquals(2, gateway.replyCalls.size)
    }

    @Test
    fun `append page with empty or duplicate items stops pagination to avoid infinite loop`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway { track, sort, cursor ->
            if (cursor == null) {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(CommentItem(id = "c1", userName = "甲", content = "第一页")),
                        totalCount = 10,
                        nextCursor = "2",
                        hasMore = true
                    )
                )
            } else {
                // 上游声称 hasMore=true 但实际只返回重复 ID
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(CommentItem(id = "c1", userName = "甲", content = "重复页")),
                        totalCount = 10,
                        nextCursor = "3",
                        hasMore = true
                    )
                )
            }
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("1"))
        vmScope.advanceUntilIdle()
        assertTrue(vm.state.value.hotTab.hasMore)

        vm.loadMore()
        vmScope.advanceUntilIdle()
        assertFalse(vm.state.value.hotTab.hasMore)
    }

    @Test
    fun `root with more than 2 preview replies can still fetch remote page on second click`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway(
            supported = setOf(MusicPlatform.TX),
            remoteRepliesSupported = setOf(MusicPlatform.TX),
            replyHandler = { track, _, _ ->
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = CommentSort.HOT,
                        items = listOf(CommentItem(id = "r4", userName = "四号", content = "远端追加")),
                        totalCount = 4,
                        hasMore = false
                    )
                )
            }
        ) { track, sort, _ ->
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(
                        CommentItem(
                            id = "root_1",
                            userName = "楼主",
                            content = "主评",
                            replies = listOf(
                                CommentItem(id = "r1", userName = "一", content = "1"),
                                CommentItem(id = "r2", userName = "二", content = "2"),
                                CommentItem(id = "r3", userName = "三", content = "3")
                            ),
                            replyTotalCount = 4
                        )
                    )
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("t1").copy(platform = MusicPlatform.TX))
        vmScope.advanceUntilIdle()

        // 首次点击先本地展开第 3 条预览，不发请求
        vm.toggleRepliesExpanded("root_1")
        assertEquals(0, gateway.replyCalls.size)
        assertTrue((vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow).isExpanded)

        // 再次点击应触发远端拉取第 4 条，而不是收起
        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertEquals(1, gateway.replyCalls.size)
        assertEquals(6, vm.state.value.hotTab.displayRows.size) // 1 Root + 4 Floors + 1 Toggle
    }

    @Test
    fun `sub-reply pagination is not truncated by stale root replyTotalCount when Total is 0`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        val gateway = FakeCommentGateway(
            supported = setOf(MusicPlatform.TX),
            remoteRepliesSupported = setOf(MusicPlatform.TX),
            replyHandler = { track, _, cursor ->
                if (cursor == null) {
                    AppResult.Success(
                        CommentPage(
                            platform = track.platform,
                            sort = CommentSort.HOT,
                            items = listOf(CommentItem(id = "r2", userName = "二", content = "2")),
                            totalCount = null,
                            nextCursor = "2|s2",
                            hasMore = true
                        )
                    )
                } else {
                    AppResult.Success(
                        CommentPage(
                            platform = track.platform,
                            sort = CommentSort.HOT,
                            items = listOf(CommentItem(id = "r3", userName = "三", content = "3")),
                            totalCount = null,
                            nextCursor = null,
                            hasMore = false
                        )
                    )
                }
            }
        ) { track, sort, _ ->
            AppResult.Success(
                CommentPage(
                    platform = track.platform,
                    sort = sort,
                    items = listOf(
                        CommentItem(
                            id = "root_1",
                            userName = "楼主",
                            content = "主评",
                            replies = listOf(CommentItem(id = "r1", userName = "一", content = "1")),
                            replyTotalCount = 2 // 服务端实际有 3 条，旧总数偏小
                        )
                    )
                )
            )
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("t1").copy(platform = MusicPlatform.TX))
        vmScope.advanceUntilIdle()

        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        // 第 1 页拉完已达 2 条，但 page.hasMore == true 且 page.totalCount == null，不应被截断
        val afterP1 = vm.state.value.hotTab.displayRows.last() as CommentDisplayRow.ReplyToggleRow
        assertTrue(afterP1.canLoadMoreRemote)

        vm.toggleRepliesExpanded("root_1")
        vmScope.advanceUntilIdle()
        assertEquals(2, gateway.replyCalls.size)
        assertEquals(5, vm.state.value.hotTab.displayRows.size) // 1 Root + 3 Floors + 1 Toggle
    }

    @Test
    fun `refresh to zero comments does not keep stale totalCount`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val vmScope = TestScope(dispatcher)
        var round = 0
        val gateway = FakeCommentGateway { track, sort, _ ->
            round++
            if (round == 1) {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = listOf(CommentItem(id = "c1", userName = "甲", content = "有评论")),
                        totalCount = 1,
                        hasMore = false
                    )
                )
            } else {
                AppResult.Success(
                    CommentPage(
                        platform = track.platform,
                        sort = sort,
                        items = emptyList(),
                        totalCount = 0,
                        hasMore = false
                    )
                )
            }
        }
        val vm = TrackCommentViewModel(gateway, vmScope)
        vm.open(wyTrack("1"))
        vmScope.advanceUntilIdle()
        assertEquals(1, vm.state.value.hotTab.totalCount)

        vm.refresh()
        vmScope.advanceUntilIdle()
        assertEquals(0, vm.state.value.hotTab.totalCount)
        assertTrue(vm.state.value.hotTab.rawItems.isEmpty())
    }
}
