package com.xmusic.core.source.comment

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.getOrNull
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackCommentProvidersTest {

    private class FakeHttpClient(
        private val responder: (HttpRequestSpec) -> AppResult<HttpResponseData>
    ) : NetworkHttpClient {
        val requests = mutableListOf<HttpRequestSpec>()
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            requests += request
            return responder(request)
        }
    }

    @Test
    fun `md5Hex matches RFC 1321 test vectors`() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", CommentFormatUtils.md5Hex(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", CommentFormatUtils.md5Hex("abc"))
        assertEquals("5d41402abc4b2a76b9719d911017c592", CommentFormatUtils.md5Hex("hello"))
    }

    @Test
    fun `formatCommentEpochMs formats UTC+8 dates accurately`() {
        // 2024-08-19 12:00:00 UTC+8 = 2024-08-19 04:00:00 UTC = 1724040000_000L
        assertEquals("2024-08-19", CommentFormatUtils.formatCommentEpochMs(1724040000_000L))
        assertEquals("", CommentFormatUtils.formatCommentEpochMs(0L))
    }

    @Test
    fun `gateway routes by platform and rejects unsupported platform`() = runTest {
        val wyClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    statusCode = 200,
                    headers = emptyMap(),
                    body = """{"code":200,"total":1,"hotComments":[{"commentId":"1","content":"好听[大笑]","time":1724040000000,"likedCount":99,"user":{"nickname":"张三","avatarUrl":"http://a.jpg"},"ipLocation":{"location":"浙江"}}]}"""
                )
            )
        }
        val gateway = DefaultTrackCommentGateway(listOf(WyCommentProvider(wyClient)))

        assertTrue(gateway.isSupported(MusicPlatform.WY))
        assertFalse(gateway.isSupported(MusicPlatform.LOCAL))

        val wyTrack = Track(id = "66842", songMid = "66842", name = "十年", artist = "陈奕迅", platform = MusicPlatform.WY)
        val ok = gateway.getComments(wyTrack, CommentSort.HOT)
        assertIs<AppResult.Success<*>>(ok)
        val page = (ok as AppResult.Success).data
        assertEquals(1, page.items.size)
        assertEquals("好听😃", page.items.first().content)
        assertEquals("https://a.jpg", page.items.first().avatarUrl)
        assertEquals("浙江", page.items.first().location)

        val localTrack = wyTrack.copy(platform = MusicPlatform.LOCAL)
        val fail = gateway.getComments(localTrack, CommentSort.HOT)
        assertIs<AppResult.Failure>(fail)
        assertIs<AppError.UnsupportedAction>(fail.error)
    }

    @Test
    fun `tx provider resolves songId and parses emojis and replies`() = runTest {
        val client = FakeHttpClient { req ->
            val body = req.body.orEmpty()
            if (body.contains("get_song_detail_yqq")) {
                AppResult.Success(
                    HttpResponseData(200, emptyMap(), """{"songinfo":{"data":{"track_info":{"id":4830342}}}}""")
                )
            } else {
                AppResult.Success(
                    HttpResponseData(
                        200,
                        emptyMap(),
                        """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":25,"Comments":[{"SeqNo":"10","CmId":"100","Nick":"若","Avatar":"http://tx.jpg","Content":"好听[em]e400846[/em]\\n换行","PubTime":1724040000,"Location":"广东","PraiseNum":4590,"SubComments":[{"SeqNo":"10","CmId":"101","Nick":"回复者","Content":"同感","PubTime":1724040000,"PraiseNum":12}]}]}}}}"""
                    )
                )
            }
        }
        val provider = TxCommentProvider(client)
        val track = Track(id = "001OyHbk2MSIi4", songMid = "001OyHbk2MSIi4", name = "十年", artist = "陈奕迅", platform = MusicPlatform.TX)
        val result = provider.getComments(track, CommentSort.HOT, cursor = null, limit = 20)
        assertIs<AppResult.Success<*>>(result)
        val page = (result as AppResult.Success).data
        assertEquals(25, page.totalCount)
        assertTrue(page.hasMore)
        assertEquals("2|10", page.nextCursor)
        val first = page.items.first()
        assertEquals("好听😘\n换行", first.content)
        assertEquals(1, first.replies.size)
        assertEquals("回复者", first.replies.first().userName)
    }

    @Test
    fun `mg provider uses stateless cursor for new comments`() = runTest {
        val client = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":"000000","data":{"commentNums":"2","comments":[{"commentId":"c_100","commentInfo":"不错","commentTime":"2026-12-27 10:00:00","user":{"nickName":"咪咕用户"},"opNumItem":{"thumbNum":5},"replyComments":[]},{"commentId":"c_99","commentInfo":"打卡","commentTime":"2026-12-27 09:00:00","user":{"nickName":"路人"},"opNumItem":{"thumbNum":1},"replyComments":[]}]}}"""
                )
            )
        }
        val provider = MgCommentProvider(client)
        val track = Track(id = "3726", songMid = "3726", name = "十年", artist = "陈奕迅", platform = MusicPlatform.MG)
        val result = provider.getComments(track, CommentSort.NEW, cursor = null, limit = 2)
        assertIs<AppResult.Success<*>>(result)
        val page = (result as AppResult.Success).data
        assertEquals("c_99", page.nextCursor)
        assertTrue(page.hasMore)
    }

    @Test
    fun `酷狗从列表补全音频编号且中间短页继续加载`() = runTest {
        val client = FakeHttpClient { request ->
            val body = when {
                "getReplyWithLike" !in request.url ->
                    """{"err_code":0,"childrenid":"273409","list":[{"id":478871206,"content":"主评","reply_num":25}]}"""
                "&p=2&" in request.url ->
                    """{"err_code":0,"comments_num":"25","count":1,"list":[{"id":"21","content":"第二页"}]}"""
                else -> """{"err_code":0,"comments_num":25,"list":[{"id":"22","content":"第三页"}]}"""
            }
            AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
        val provider = KgCommentProvider(client)
        val track = Track("1", "5146461A5717B942F4B13125978618E3", "我还想她", "林俊杰", platform = MusicPlatform.KG)
        val root = provider.getComments(track, CommentSort.HOT).getOrNull()!!.items.single()
        val target = requireNotNull(root.replyTargetId)
        val second = provider.getReplies(track, target, "2", 10).getOrNull()!!
        assertTrue(client.requests.last().url.endsWith("&childrenid=273409&tid=478871206"))
        assertEquals(25, second.totalCount)
        assertEquals("3", second.nextCursor)
        assertTrue(second.hasMore)
        val last = provider.getReplies(track, target, second.nextCursor, 10).getOrNull()!!
        assertFalse(last.hasMore)
        assertNull(last.nextCursor)
        assertIs<AppResult.Failure>(provider.getReplies(track, "1&x=2:123"))
        assertEquals(3, client.requests.size)
    }

    @Test
    fun `酷我楼层总数与预览数量分开保留且总数不小于可见回复数`() {
        val provider = KwCommentProvider(FakeHttpClient { error("不应联网") })
        val body = """{"code":200,"hot_comments":[
            {"id":"1","msg":"主评","child_comment_count":"45","child_comments":[
              {"id":"11","msg":"甲"},{"id":"12","msg":"乙"},{"id":"13","msg":"丙"}]},
            {"id":"2","msg":"主评","child_comment_count":0,"child_comments":[{"id":"21","msg":"丁"}]}
        ]}"""
        val items = provider.parseResponse(body, CommentSort.HOT, 1, 20).getOrNull()!!.items
        assertEquals(listOf(45, 1), items.map { it.replyTotalCount })
        assertEquals(listOf("11", "12", "13"), items.first().replies.map { it.id })
    }

    @Test
    fun `kg and kw providers parse replies and tolerate malformed json`() = runTest {
        val kgClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"err_code":0,"count":1,"list":[{"id":"kg1","user_name":"用户A","content":"致敬[at=123]","atlist":[{"id":"123","name":"陈奕迅"}],"addtime":"2026-12-27 08:00:00","location":"山西","like":{"likenum":8},"pcontent":"原评","puser":"楼主"}]}"""
                )
            )
        }
        val kg = KgCommentProvider(kgClient, nowEpochMs = { 1700000000000L })
        val kgRes = kg.getComments(
            Track(id = "kg_1", songMid = "5146461A5717B942F4B13125978618E3", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KG),
            CommentSort.HOT
        )
        assertIs<AppResult.Success<*>>(kgRes)
        val kgPage = kgRes.data as com.xmusic.core.model.CommentPage
        val kgRoot = kgPage.items.first()
        assertEquals("楼主", kgRoot.userName)
        assertEquals("原评", kgRoot.content)
        assertEquals(1, kgRoot.replies.size)
        assertEquals("致敬@陈奕迅 ", kgRoot.replies.first().content)
        assertEquals("楼主", kgRoot.replies.first().replyToUser)
        assertNull(kgPage.nextCursor)

        val badKw = KwCommentProvider(FakeHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{not-json")) })
        val kwRes = badKw.getComments(
            Track(id = "80403", songMid = "80403", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KW),
            CommentSort.NEW
        )
        assertIs<AppResult.Failure>(kwRes)
        assertIs<AppError.ParseError>(kwRes.error)
    }

    @Test
    fun `wy flips beReplied order and kw decodes mpic image url`() = runTest {
        val wyClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":200,"total":1,"comments":[{"commentId":"reply_2","content":"新回复","time":1724040000000,"likedCount":3,"user":{"nickname":"回复者"},"beReplied":[{"beRepliedCommentId":"orig_1","content":"原评论","user":{"nickname":"楼主"}}]}]}"""
                )
            )
        }
        val wyRes = WyCommentProvider(wyClient).getComments(
            Track(id = "66842", songMid = "66842", name = "十年", artist = "陈奕迅", platform = MusicPlatform.WY),
            CommentSort.NEW
        )
        assertIs<AppResult.Success<*>>(wyRes)
        val wyRoot = (wyRes.data as com.xmusic.core.model.CommentPage).items.first()
        assertEquals("楼主", wyRoot.userName)
        assertEquals("原评论", wyRoot.content)
        assertEquals(1, wyRoot.replies.size)
        assertEquals("回复者", wyRoot.replies.first().userName)
        assertEquals("楼主", wyRoot.replies.first().replyToUser)

        val kwClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":"200","comments_counts":1,"comments":[{"id":"k1","u_name":"图片用户","msg":"","mpic":"http%3A%2F%2Fimg.kuwo.cn%2Fpic.jpg","time":1724040000,"like_num":2,"child_comments":[]}]}"""
                )
            )
        }
        val kwImgRes = KwCommentProvider(kwClient).getComments(
            Track(id = "80403", songMid = "80403", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KW),
            CommentSort.NEW
        )
        assertIs<AppResult.Success<*>>(kwImgRes)
        val kwItem = (kwImgRes.data as com.xmusic.core.model.CommentPage).items.first()
        assertEquals(listOf("https://img.kuwo.cn/pic.jpg"), kwItem.images)
    }

    @Test
    fun `mg stops pagination on repeated cursor and kw caps recursion depth`() = runTest {
        val mgProvider = MgCommentProvider(
            FakeHttpClient {
                AppResult.Success(
                    HttpResponseData(
                        200,
                        emptyMap(),
                        """{"code":"000000","data":{"commentNums":"10","comments":[{"commentId":"c_same","commentInfo":"重复末条","user":{"nickName":"用户"},"opNumItem":{"thumbNum":1},"replyComments":[]}]}}"""
                    )
                )
            }
        )
        val mgRes = mgProvider.getComments(
            Track(id = "3726", songMid = "3726", name = "十年", artist = "陈奕迅", platform = MusicPlatform.MG),
            CommentSort.NEW,
            cursor = "c_same",
            limit = 1
        )
        assertIs<AppResult.Success<*>>(mgRes)
        val mgPage = mgRes.data as com.xmusic.core.model.CommentPage
        assertFalse(mgPage.hasMore)
        assertNull(mgPage.nextCursor)

        // 构造 20 层嵌套酷我评论，验证深度封顶不溢出
        var deepNode = """{"id":"leaf","u_name":"末层","msg":"到底了","time":1724040000,"like_num":0,"child_comments":[]}"""
        for (i in 19 downTo 1) {
            deepNode = """{"id":"n$i","u_name":"层$i","msg":"内容$i","time":1724040000,"like_num":1,"child_comments":[$deepNode]}"""
        }
        val kwProvider = KwCommentProvider(
            FakeHttpClient {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":"200","hot_comments_counts":1,"hot_comments":[$deepNode]}"""))
            }
        )
        val kwRes = kwProvider.getComments(
            Track(id = "80403", songMid = "80403", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KW),
            CommentSort.HOT
        )
        assertIs<AppResult.Success<*>>(kwRes)
        var depth = 0
        var cur = (kwRes.data as com.xmusic.core.model.CommentPage).items.firstOrNull()
        while (cur != null && cur.replies.isNotEmpty()) {
            depth++
            cur = cur.replies.first()
        }
        assertEquals(12, depth)
    }

    @Test
    fun `decodeUrlComponent handles multibyte utf8 and emoji without overflow and normalizeImageUrl enforces https`() {
        val mixed = "https%3A%2F%2Fimg.example.com%2F测试中文😀%2Fpic%201.jpg"
        assertEquals("https://img.example.com/测试中文😀/pic 1.jpg", CommentFormatUtils.decodeUrlComponent(mixed))

        assertEquals("https://a.com/1.jpg", CommentFormatUtils.normalizeImageUrl("//a.com/1.jpg"))
        assertEquals("https://a.com/1.jpg", CommentFormatUtils.normalizeImageUrl("HTTP://a.com/1.jpg"))
        assertNull(CommentFormatUtils.normalizeImageUrl("file:///etc/passwd"))
        assertNull(CommentFormatUtils.normalizeImageUrl("javascript:alert(1)"))
        assertNull(CommentFormatUtils.normalizeImageUrl("data:image/png;base64,xxx"))
    }

    @Test
    fun `tx provider deduplicates concurrent songId resolution without returning null`() = runTest {
        var detailCalls = 0
        val client = FakeHttpClient { req ->
            val body = req.body.orEmpty()
            if (body.contains("get_song_detail_yqq")) {
                detailCalls++
                AppResult.Success(
                    HttpResponseData(200, emptyMap(), """{"songinfo":{"data":{"track_info":{"id":4830342}}}}""")
                )
            } else {
                AppResult.Success(
                    HttpResponseData(
                        200,
                        emptyMap(),
                        """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":1,"Comments":[{"SeqNo":"1","CmId":"1","Nick":"用户","Content":"好听","PubTime":1724040000,"PraiseNum":1}]}}}}"""
                    )
                )
            }
        }
        val provider = TxCommentProvider(client)
        val track = Track(id = "001OyHbk2MSIi4", songMid = "001OyHbk2MSIi4", name = "十年", artist = "陈奕迅", platform = MusicPlatform.TX)
        val r1 = provider.getComments(track, CommentSort.HOT)
        val r2 = provider.getComments(track, CommentSort.NEW)
        assertIs<AppResult.Success<*>>(r1)
        assertIs<AppResult.Success<*>>(r2)
        assertEquals(1, detailCalls)
    }

    @Test
    fun `wy handles deleted beReplied and filters blank ghost items`() = runTest {
        val wyClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":200,"total":2,"comments":[{"commentId":"r_del","content":"还在","time":1724040000000,"likedCount":1,"user":{"nickname":"新用户"},"beReplied":[{"beRepliedCommentId":"old","content":null,"status":-5,"user":{"nickname":"已删用户"}}]},{"commentId":"ghost","content":"   ","time":1724040000000,"likedCount":0,"user":{"nickname":"幽灵"}}]}"""
                )
            )
        }
        val res = WyCommentProvider(wyClient).getComments(
            Track(id = "66842", songMid = "66842", name = "十年", artist = "陈奕迅", platform = MusicPlatform.WY),
            CommentSort.NEW
        )
        assertIs<AppResult.Success<*>>(res)
        val items = (res.data as com.xmusic.core.model.CommentPage).items
        assertEquals(1, items.size)
        assertEquals("已删用户", items.first().replyToUser)
    }

    @Test
    fun `tx mg and kg support on-demand sub-replies pagination`() = runTest {
        val txClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":15,"Comments":[{"SeqNo":"2","CmId":"sub_2","Nick":"回复用户","Content":"你好","PubTime":1724040000,"PraiseNum":3}]}}}}"""
                )
            )
        }
        val txReplies = TxCommentProvider(txClient).getReplies(
            Track(id = "4830342", songMid = "001OyHbk2MSIi4", name = "十年", artist = "陈奕迅", platform = MusicPlatform.TX),
            rootCommentId = "1!root",
            cursor = null,
            limit = 10
        )
        assertIs<AppResult.Success<*>>(txReplies)
        val txPage = txReplies.data as com.xmusic.core.model.CommentPage
        assertEquals(15, txPage.totalCount)
        assertTrue(txPage.hasMore)
        assertEquals("2|2", txPage.nextCursor)
        assertEquals("回复用户", txPage.items.first().userName)

        val mgClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":"000000","data":{"replyTotalCount":"12","mainCommentItem":{"replyComments":[{"replyId":"mr1","replyInfo":"咪咕回复","replyTime":"2026-12-28","user":{"nickName":"小咪"}}],"replyTotalCount":12}}}"""
                )
            )
        }
        val mgReplies = MgCommentProvider(mgClient).getReplies(
            Track(id = "3726", songMid = "3726", name = "十年", artist = "陈奕迅", platform = MusicPlatform.MG),
            rootCommentId = "1001",
            cursor = null,
            limit = 10
        )
        assertIs<AppResult.Success<*>>(mgReplies)
        assertEquals("咪咕回复", (mgReplies.data as com.xmusic.core.model.CommentPage).items.first().content)

        val kgClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"err_code":0,"list":[{"id":"kr1","user_name":"酷狗回复者","content":"赞同","addtime":"2026-12-28 10:00:00","like":{"likenum":2}}]}"""
                )
            )
        }
        val kgReplies = KgCommentProvider(kgClient).getReplies(
            Track(id = "kg_1", songMid = "5146461A5717B942F4B13125978618E3", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KG, extra = mapOf("audioId" to "334831")),
            rootCommentId = "393434625",
            cursor = null,
            limit = 10
        )
        assertIs<AppResult.Success<*>>(kgReplies)
        assertEquals("酷狗回复者", (kgReplies.data as com.xmusic.core.model.CommentPage).items.first().userName)
    }

    @Test
    fun `tx sub-comment keeps stable id across preview and remote list and parses replyToUser`() = runTest {
        val txClient = FakeHttpClient { spec ->
            val body = if (spec.body?.contains("GetReplyCommentList") == true) {
                """{"code":0,"req":{"code":0,"data":{"CommentList":{"Comments":[{"CmId":"100","SeqNo":"987","Nick":"回复者","Content":"远端回复","RepliedComments":[{"Nick":"被回复人"}]}],"Total":1}}}}"""
            } else {
                """{"code":0,"req":{"code":0,"data":{"CommentList":{"Comments":[{"CmId":"root1","Nick":"楼主","Content":"主评","ReplyCnt":1,"SubComments":[{"CmId":"100","SeqNo":"","Nick":"回复者","Content":"预览回复","RepliedNick":"被回复人"}]}],"Total":1}}}}"""
            }
            AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
        val provider = TxCommentProvider(txClient)
        val track = Track(id = "999", songMid = "mid999", name = "测试", artist = "歌手", platform = MusicPlatform.TX)

        val previewRes = provider.getComments(track, CommentSort.HOT, null, 20)
        assertIs<AppResult.Success<*>>(previewRes)
        val previewSub = (previewRes.data as com.xmusic.core.model.CommentPage).items.first().replies.first()

        val remoteRes = provider.getReplies(track, "root1", null, 10)
        assertIs<AppResult.Success<*>>(remoteRes)
        val remoteSub = (remoteRes.data as com.xmusic.core.model.CommentPage).items.first()

        assertEquals(previewSub.id, remoteSub.id)
        assertEquals("被回复人", previewSub.replyToUser)
        assertEquals("被回复人", remoteSub.replyToUser)
    }

    @Test
    fun `酷狗有歌曲哈希时允许从评论获取音频编号且子回复不翻转`() = runTest {
        val kgClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"err_code":0,"count":1,"list":[{"id":"sub1","user_name":"乙","content":"回你","puser":"甲","pcontent":"原内容","addtime":"2026-12-28 10:00:00"}]}"""
                )
            )
        }
        val provider = KgCommentProvider(kgClient)
        val trackNoAudio = Track(id = "kg_1", songMid = "5146461A5717B942F4B13125978618E3", name = "十年", artist = "陈奕迅", platform = MusicPlatform.KG)
        val trackWithAudio = trackNoAudio.copy(extra = mapOf("audioId" to "334831"))

        assertTrue(provider.supportsReplies(trackNoAudio))
        assertFalse(provider.supportsReplies(trackNoAudio.copy(songMid = "非法编号")))
        assertTrue(provider.supportsReplies(trackWithAudio))

        val replies = provider.getReplies(trackWithAudio, "393434625", null, 10)
        assertIs<AppResult.Success<*>>(replies)
        val item = (replies.data as com.xmusic.core.model.CommentPage).items.single()
        assertEquals("sub1", item.id)
        assertEquals("甲", item.replyToUser)
        assertTrue(item.replies.isEmpty())
    }

    @Test
    fun `tx getReplies and getComments NEW propagate LastCommentSeqNo cursor on page 2`() = runTest {
        val bodies = mutableListOf<String>()
        val txClient = FakeHttpClient { spec ->
            bodies += spec.body.orEmpty()
            val isPage2 = spec.body?.contains("seq_last_1") == true
            val json = if (isPage2) {
                """{"code":0,"req":{"code":0,"data":{"CommentList":{"Comments":[{"CmId":"200","SeqNo":"seq_last_2","Nick":"二页","Content":"第2页"}],"Total":2}}}}"""
            } else {
                """{"code":0,"req":{"code":0,"data":{"CommentList":{"Comments":[{"CmId":"100","SeqNo":"seq_last_1","Nick":"一页","Content":"第1页"}],"Total":2}}}}"""
            }
            AppResult.Success(HttpResponseData(200, emptyMap(), json))
        }
        val provider = TxCommentProvider(txClient)
        val track = Track(id = "999", songMid = "mid999", name = "测试", artist = "歌手", platform = MusicPlatform.TX)

        val replyP1 = provider.getReplies(track, "root1", cursor = null, limit = 1)
        assertIs<AppResult.Success<*>>(replyP1)
        val p1Cursor = (replyP1.data as com.xmusic.core.model.CommentPage).nextCursor
        assertEquals("2|seq_last_1", p1Cursor)

        val replyP2 = provider.getReplies(track, "root1", cursor = p1Cursor, limit = 1)
        assertIs<AppResult.Success<*>>(replyP2)
        assertEquals("第2页", (replyP2.data as com.xmusic.core.model.CommentPage).items.single().content)
        assertTrue(bodies.last().contains(""""LastCommentSeqNo":"seq_last_1""""))
        assertTrue(bodies.last().contains(""""PageNum":1"""))

        val newP1 = provider.getComments(track, CommentSort.NEW, cursor = null, limit = 1)
        assertIs<AppResult.Success<*>>(newP1)
        val newCursor = (newP1.data as com.xmusic.core.model.CommentPage).nextCursor
        assertEquals("2|seq_last_1", newCursor)

        val newP2 = provider.getComments(track, CommentSort.NEW, cursor = newCursor, limit = 1)
        assertIs<AppResult.Success<*>>(newP2)
        assertEquals("第2页", (newP2.data as com.xmusic.core.model.CommentPage).items.single().content)
    }

    @Test
    fun `tx getReplies continues past page 2 even when server returns Total 0 on subsequent pages`() = runTest {
        val txClient = FakeHttpClient { spec ->
            val body = spec.body.orEmpty()
            val json = when {
                body.contains(""""PageNum":0""") ->
                    """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":52,"Comments":[{"CmId":"c1","SeqNo":"s1","Nick":"一","Content":"1"},{"CmId":"c2","SeqNo":"s2","Nick":"二","Content":"2"}]}}}}"""
                body.contains(""""PageNum":1""") ->
                    """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":0,"Comments":[{"CmId":"c3","SeqNo":"s3","Nick":"三","Content":"3"},{"CmId":"c4","SeqNo":"s4","Nick":"四","Content":"4"}]}}}}"""
                else ->
                    """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":0,"Comments":[{"CmId":"c5","SeqNo":"s5","Nick":"五","Content":"5"}]}}}}"""
            }
            AppResult.Success(HttpResponseData(200, emptyMap(), json))
        }
        val provider = TxCommentProvider(txClient)
        val track = Track(id = "999", songMid = "mid999", name = "测试", artist = "歌手", platform = MusicPlatform.TX)

        val p1 = (provider.getReplies(track, "root1", cursor = null, limit = 2) as AppResult.Success).data
        assertTrue(p1.hasMore)
        assertEquals("2|s2", p1.nextCursor)

        val p2 = (provider.getReplies(track, "root1", cursor = p1.nextCursor, limit = 2) as AppResult.Success).data
        assertTrue(p2.hasMore)
        assertEquals("3|s4", p2.nextCursor)

        val p3 = (provider.getReplies(track, "root1", cursor = p2.nextCursor, limit = 2) as AppResult.Success).data
        assertFalse(p3.hasMore)
        assertEquals("5", p3.items.single().content)
    }

    @Test
    fun `comment format utils formats relative times and omits current year`() {
        // 基准时间：2026-12-28 14:30:00 UTC+8 -> 2026-12-28 06:30:00 UTC
        val nowMs = 1_798_439_400_000L
        assertEquals("刚刚", CommentFormatUtils.formatCommentEpochMs(nowMs - 25_000L, nowMs))
        assertEquals("15分钟前", CommentFormatUtils.formatCommentEpochMs(nowMs - 15 * 60_000L, nowMs))
        assertEquals("3小时前", CommentFormatUtils.formatCommentEpochMs(nowMs - 3 * 3_600_000L, nowMs))
        assertEquals("昨天", CommentFormatUtils.formatCommentEpochMs(nowMs - 20 * 3_600_000L, nowMs))
        assertEquals("08-19", CommentFormatUtils.formatCommentDateString("2026-08-19 10:00:00", nowMs))
        assertEquals("2025-12-28", CommentFormatUtils.formatCommentDateString("2025-12-28 10:00:00", nowMs))
        assertEquals("昨天", CommentFormatUtils.formatCommentDateString("2026-12-27", nowMs))
        assertEquals("05-01", CommentFormatUtils.formatCommentDateString("2026-05-01", nowMs))
        assertEquals("2026-02-31", CommentFormatUtils.formatCommentDateString("2026-02-31", nowMs))
        assertEquals("2025-02-29", CommentFormatUtils.formatCommentDateString("2025-02-29 12:00:00", nowMs))
        assertEquals("08-19", CommentFormatUtils.formatCommentDateString("2026-08-19T10:00:00", nowMs))
    }

    @Test
    fun `tx preserves zero totalCount on empty first page`() = runTest {
        val txClient = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(
                    200,
                    emptyMap(),
                    """{"code":0,"req":{"code":0,"data":{"CommentList":{"Total":0,"Comments":[]}}}}"""
                )
            )
        }
        val provider = TxCommentProvider(txClient)
        val track = Track(id = "999", songMid = "mid999", name = "冷门歌", artist = "歌手", platform = MusicPlatform.TX)
        val page = (provider.getComments(track, CommentSort.HOT, null, 20) as AppResult.Success).data
        assertEquals(0, page.totalCount)
        assertFalse(page.hasMore)
    }
}
