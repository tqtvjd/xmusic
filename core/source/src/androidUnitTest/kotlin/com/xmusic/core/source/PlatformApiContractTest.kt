package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.KtorNetworkHttpClient
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.comment.KgCommentProvider
import com.xmusic.core.source.comment.KwCommentProvider
import com.xmusic.core.source.comment.MgCommentProvider
import com.xmusic.core.source.comment.TxCommentProvider
import com.xmusic.core.source.comment.WyCommentProvider
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Test
import java.io.File
import java.time.OffsetDateTime
import kotlin.test.assertTrue

/**
 * 发布前各平台内置元数据接口契约验证。
 *
 * 仅在显式传入 `-Dxmusic.apiTest=true` 时联网执行；常规 `testDebugUnitTest` 自动跳过，保持离线确定性。
 * 测试位于 androidUnitTest 源集，不会参与 APK 编译与打包。
 */
class PlatformApiContractTest {

    private val apiTestEnabled: Boolean
        get() = System.getProperty("xmusic.apiTest")?.trim().equals("true", ignoreCase = true)

    @Test
    fun `各平台内置接口契约验证`() = runBlocking {
        if (!apiTestEnabled) {
            println("跳过各平台接口契约测试：传入 -Dxmusic.apiTest=true 启用")
            return@runBlocking
        }

        val keyword = System.getProperty("xmusic.apiTest.keyword")?.trim().orEmpty().ifEmpty { "晴天" }
        val fullLeaderboard = System.getProperty("xmusic.apiTest.full")?.trim().equals("true", ignoreCase = true)
        val platforms = resolvePlatforms()
        val httpClient = KtorNetworkHttpClient()
        val providers = listOf(
            TxMetadataProvider(httpClient),
            KwMetadataProvider(httpClient),
            KgMetadataProvider(httpClient),
            WyMetadataProvider(httpClient),
            MgMetadataProvider(httpClient)
        ).associateBy { it.platform }

        val results = mutableListOf<ApiCaseResult>()
        val recorder = ContractRecorder(results)

        println("==================================================")
        println("XMusic 各平台接口契约测试")
        println("平台=${platforms.joinToString { it.id }} 关键词=$keyword 全量榜单=$fullLeaderboard")
        println("==================================================")

        for (platform in platforms) {
            val provider = providers[platform]
            if (provider == null) {
                recorder.skip(platform, "初始化", "内置适配器", "未注册该平台适配器")
                continue
            }
            verifyPlatform(
                provider = provider,
                httpClient = httpClient,
                keyword = keyword,
                fullLeaderboard = fullLeaderboard,
                recorder = recorder
            )
        }

        val passed = results.count { it.status == ApiStatus.PASS }
        val failed = results.count { it.status == ApiStatus.FAIL }
        val skipped = results.count { it.status == ApiStatus.SKIPPED }
        val reportDir = File(
            System.getProperty("xmusic.apiTest.reportDir")?.trim().orEmpty().ifEmpty { "build/reports/api-contract" }
        )
        writeReports(
            reportDir = reportDir,
            results = results,
            keyword = keyword,
            fullLeaderboard = fullLeaderboard,
            platforms = platforms
        )

        println("--------------------------------------------------")
        println("汇总：通过 $passed / 失败 $failed / 跳过 $skipped / 共 ${results.size}")
        println("报告：${File(reportDir, "api-report.md").absolutePath}")
        println("==================================================")

        assertTrue(
            failed == 0,
            "接口契约测试失败 $failed 项：" + results.filter { it.status == ApiStatus.FAIL }
                .take(5)
                .joinToString("；") { "${it.platform}/${it.api}(${it.message})" }
        )
    }

    private suspend fun verifyPlatform(
        provider: MusicMetadataProvider,
        httpClient: NetworkHttpClient,
        keyword: String,
        fullLeaderboard: Boolean,
        recorder: ContractRecorder
    ) {
        val platform = provider.platform
        println("\n>>> ${platform.displayName}(${platform.id})")

        val searchTracks = recorder.run(
            platform = platform,
            api = "搜索",
            detail = keyword,
            summarize = { "${it.size} 首" }
        ) {
            val result = provider.search(keyword, page = 1, limit = 5).apiSuccess("搜索")
            validateTracks(result.tracks, platform, "搜索")
            result.tracks
        }

        verifyComments(provider, httpClient, searchTracks.orEmpty(), recorder)
        if (System.getProperty("xmusic.apiTest.commentsOnly").toBoolean()) return

        if (platform in HOT_AND_SUGGEST_UNSUPPORTED) {
            recorder.skip(platform, "热搜", "无关键字", "该平台未实现热门搜索接口")
            recorder.skip(platform, "联想", keyword, "该平台未实现搜索联想接口")
        } else {
            recorder.run(
                platform = platform,
                api = "热搜",
                detail = "无关键字",
                summarize = { "${it.size} 条" }
            ) {
                val items = provider.getHotSearchKeywords().apiSuccess("热搜")
                expect(items.isNotEmpty(), "热搜返回空列表")
                expect(items.all { it.keyword.isNotBlank() }, "热搜存在空关键词")
                items
            }
            recorder.run(
                platform = platform,
                api = "联想",
                detail = keyword,
                summarize = { "${it.size} 条" }
            ) {
                val items = provider.getSearchSuggestions(keyword).apiSuccess("联想")
                expect(items.isNotEmpty(), "搜索联想返回空列表")
                expect(items.all { it.isNotBlank() }, "搜索联想存在空关键词")
                items
            }
        }

        recorder.run(
            platform = platform,
            api = "歌单搜索",
            detail = "周杰伦",
            summarize = { "${it.items.size} 个" }
        ) {
            val pageResult = provider.searchSongLists("周杰伦", page = 1, limit = 5).apiSuccess("歌单搜索")
            validateSongLists(pageResult.items, platform, "歌单搜索")
            pageResult
        }

        var detailCandidate: SongListItem? = null
        for (sort in provider.getSongListSorts()) {
            recorder.run(
                platform = platform,
                api = "歌单广场",
                detail = "sort=${sort.id}",
                summarize = { "${it.items.size} 个" }
            ) {
                val pageResult = provider.getSongLists(
                    sort = if (sort.id == "new") SongListSort.NEW else SongListSort.HOT,
                    page = 1,
                    limit = 30,
                    sortId = sort.id,
                    tagId = null
                ).apiSuccess("歌单广场")
                validateSongLists(pageResult.items, platform, "歌单广场")
                if (detailCandidate == null) detailCandidate = pageResult.items.first()
                pageResult
            }
        }

        val firstTag = provider.getSongListTags().hotTags.firstOrNull()
        if (firstTag != null) {
            recorder.run(
                platform = platform,
                api = "歌单广场",
                detail = "tag=${firstTag.id}(${firstTag.name})",
                summarize = { "${it.items.size} 个" }
            ) {
                val pageResult = provider.getSongLists(
                    sort = SongListSort.HOT,
                    page = 1,
                    limit = 30,
                    sortId = provider.getSongListSorts().firstOrNull()?.id,
                    tagId = firstTag.id
                ).apiSuccess("歌单广场分类筛选")
                validateSongLists(pageResult.items, platform, "歌单广场分类筛选")
                pageResult
            }
        }

        val candidate = detailCandidate
        recorder.run(
            platform = platform,
            api = "歌单详情",
            detail = candidate?.let { "id=${it.id}" } ?: "前置歌单广场无数据",
            summarize = { "${it.tracks.size} 首" }
        ) {
            val item = candidate ?: throw ApiAssertionException("前置歌单广场未取得可用歌单")
            val detail = provider.getSongListDetail(item.id, page = 1, limit = 30).apiSuccess("歌单详情")
            expect(detail.tracks.isNotEmpty(), "歌单详情返回空曲目")
            validateTracks(detail.tracks, platform, "歌单详情")
            detail
        }

        val boards = recorder.run(
            platform = platform,
            api = "排行榜目录",
            detail = "本地目录",
            summarize = { "${it.size} 个" }
        ) {
            val list = provider.getLeaderboards()
            expect(list.isNotEmpty(), "排行榜目录为空")
            expect(list.all { it.bangId.isNotBlank() && it.name.isNotBlank() }, "排行榜目录存在空字段")
            list
        }.orEmpty()
        val targetBoards = if (fullLeaderboard) boards else boards.take(1)
        for (board in targetBoards) {
            verifyLeaderboard(provider, board, recorder)
        }

        val lyricCandidates = searchTracks.orEmpty().take(2)
        recorder.run(
            platform = platform,
            api = "歌词",
            detail = "搜索首曲(最多2首)",
            summarize = { "行数=${it.lines.size} 逐字=${it.isWordByWord}" }
        ) {
            expect(lyricCandidates.isNotEmpty(), "前置搜索无可用曲目")
            var lastError: String? = null
            var found: LyricData? = null
            for (track in lyricCandidates) {
                when (val result = provider.getLyric(track)) {
                    is AppResult.Success -> {
                        if (result.data.lines.isNotEmpty()) {
                            found = result.data
                            break
                        }
                        lastError = "${track.name}: 歌词行数为空"
                    }
                    is AppResult.Failure -> lastError = "${track.name}: ${result.error.message}"
                }
            }
            found ?: throw ApiAssertionException(lastError ?: "未取得有效歌词")
        }

        recorder.run(
            platform = platform,
            api = "封面",
            detail = "搜索首曲",
            summarize = { it }
        ) {
            val track = searchTracks?.firstOrNull() ?: throw ApiAssertionException("前置搜索无可用曲目")
            val coverUrl = provider.getCover(track).apiSuccess("封面获取").trim()
            expect(
                coverUrl.startsWith("http://") || coverUrl.startsWith("https://"),
                "封面地址格式无效: $coverUrl"
            )
            probeCover(httpClient, coverUrl)
        }
    }

    private suspend fun verifyComments(
        metadata: MusicMetadataProvider,
        client: NetworkHttpClient,
        tracks: List<Track>,
        recorder: ContractRecorder
    ) {
        val platform = metadata.platform
        val comments = when (platform) {
            MusicPlatform.KG -> KgCommentProvider(client)
            MusicPlatform.KW -> KwCommentProvider(client)
            MusicPlatform.TX -> TxCommentProvider(client)
            MusicPlatform.WY -> WyCommentProvider(client)
            MusicPlatform.MG -> MgCommentProvider(client)
            else -> return
        }
        // 使用曾出现短页和预览截断的曲目，其他平台优先使用当前搜索结果。
        val sample = if (platform == MusicPlatform.KG || platform == MusicPlatform.KW) {
            recorder.run(platform, "评论样本", "我还想她", { it.artist }) {
                metadata.search("我还想她", 1, 5).apiSuccess("评论样本").tracks
                    .first { it.name == "我还想她" && "林俊杰" in it.artist }
            }
        } else tracks.firstOrNull()
        if (sample == null) {
            recorder.skip(platform, "评论与回复", "无歌曲", "搜索未提供可验证的曲目")
            return
        }
        val pages = CommentSort.entries.mapNotNull { sort ->
            val label = if (sort == CommentSort.HOT) "热门评论" else "最新评论"
            recorder.run(platform, label, sample.name, { "首屏 ${it.items.size} 条，总数 ${it.totalCount}" }) {
                val page = comments.getComments(sample, sort).apiSuccess(label)
                expect(page.platform == platform && page.sort == sort, "评论平台或排序不符")
                expect(page.items.isNotEmpty(), "评论样本为空")
                expect(page.items.all { it.id.isNotBlank() }, "缺少评论编号")
                expect(!page.hasMore || !page.nextCursor.isNullOrBlank(), "缺少评论分页游标")
                page
            }
        }
        val roots = pages.flatMap { it.items }
        if (platform == MusicPlatform.WY || platform == MusicPlatform.KW) {
            recorder.run(platform, "内嵌回复", sample.name, { it }) {
                val root = roots.filter { it.replies.isNotEmpty() }.maxByOrNull { it.replyTotalCount }
                    ?: throw ApiAssertionException("未找到内嵌回复样本")
                val ids = root.replies.map { it.id }
                expect(ids.all { it.isNotBlank() && it != root.id } && ids.distinct().size == ids.size, "回复编号异常")
                if (platform == MusicPlatform.KW) {
                    expect(root.replyTotalCount > ids.size, "酷我未识别超过预览数的楼层总数")
                }
                "预览 ${ids.size} 条，楼层总数 ${root.replyTotalCount.takeIf { it > 0 } ?: "未知"}"
            }
            return
        }
        recorder.run(platform, "楼内回复分页", sample.name, { it }) {
            val root = roots.firstOrNull { it.replyTotalCount > 20 }
                ?: roots.maxByOrNull { it.replyTotalCount }
                ?: throw ApiAssertionException("未找到可验证的主评论")
            expect(root.replyTotalCount > 0 && comments.supportsReplies(sample), "样本无法加载楼内回复")
            val seen = root.replies.map { it.id }.toMutableSet()
            val sizes = mutableListOf<Int>()
            var cursor: String? = null
            for (index in 1..3) {
                val page = comments.getReplies(sample, root.replyTargetId ?: root.id, cursor, 10)
                    .apiSuccess("回复第 ${index} 页")
                val ids = page.items.map { it.id }
                expect(ids.all { it.isNotBlank() && it != root.id }, "回复编号异常")
                expect(ids.isNotEmpty() && (seen.addAll(ids) || index == 1 && seen.size >= root.replyTotalCount),
                    "回复第 ${index} 页为空或无新增")
                sizes += ids.size
                if (platform == MusicPlatform.KG) {
                    expect((page.totalCount ?: 0) > 0, "酷狗回复缺少 comments_num")
                }
                if (root.replyTotalCount > index * 10) expect(page.hasMore, "回复第 ${index} 页提前结束")
                if (!page.hasMore) break
                expect(!page.nextCursor.isNullOrBlank() && page.nextCursor != cursor, "回复游标未推进")
                cursor = page.nextCursor
            }
            "标称 ${root.replyTotalCount} 条，各页 $sizes，含预览去重后 ${seen.size} 条"
        }
    }

    private suspend fun verifyLeaderboard(
        provider: MusicMetadataProvider,
        board: LeaderboardItem,
        recorder: ContractRecorder
    ) {
        val platform = provider.platform
        recorder.run(
            platform = platform,
            api = "排行榜",
            detail = "${board.name}(${board.bangId})",
            summarize = { "${it.tracks.size} 首" }
        ) {
            val result = provider.getLeaderboardTracks(board.bangId, page = 1, limit = 20)
                .apiSuccess("排行榜曲目")
            expect(result.tracks.isNotEmpty(), "排行榜返回空曲目")
            validateTracks(result.tracks, platform, "排行榜")
            result
        }
    }

    private suspend fun probeCover(httpClient: NetworkHttpClient, initialUrl: String): String {
        var currentUrl = initialUrl
        var hops = 0
        while (true) {
            val response = httpClient.execute(
                HttpRequestSpec(
                    url = currentUrl,
                    method = "GET",
                    headers = mapOf(
                        "Range" to "bytes=0-1023",
                        "User-Agent" to DEFAULT_UA
                    )
                )
            ).apiSuccess("封面探测")
            if (response.statusCode in REDIRECT_STATUS_CODES && hops < MAX_REDIRECTS) {
                val location = response.headers.entries
                    .firstOrNull { it.key.equals("Location", ignoreCase = true) }
                    ?.value
                    ?.trim()
                    .orEmpty()
                val nextUrl = resolveRedirectUrl(currentUrl, location)
                expect(!nextUrl.isNullOrBlank(), "封面探测收到 HTTP ${response.statusCode} 但重定向地址无效: $location")
                currentUrl = nextUrl!!
                hops++
                continue
            }
            expect(response.statusCode in 200..299, "封面探测失败 (HTTP ${response.statusCode})")
            val contentType = response.headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                .orEmpty()
            expect(contentType.startsWith("image/", ignoreCase = true), "封面 Content-Type 非图片: $contentType")
            return "HTTP ${response.statusCode} ${contentType.substringBefore(';').trim()}"
        }
    }

    private fun validateTracks(tracks: List<Track>, platform: MusicPlatform, api: String) {
        expect(tracks.isNotEmpty(), "$api 返回空曲目")
        tracks.forEachIndexed { index, track ->
            expect(track.platform == platform, "$api 第${index + 1}首 platform 不匹配: ${track.platform.id}")
            expect(track.id.isNotBlank(), "$api 第${index + 1}首 id 为空")
            expect(track.songMid.isNotBlank(), "$api 第${index + 1}首 songMid 为空")
            expect(track.name.isNotBlank(), "$api 第${index + 1}首 name 为空")
        }
    }

    private fun validateSongLists(items: List<SongListItem>, platform: MusicPlatform, api: String) {
        expect(items.isNotEmpty(), "$api 返回空歌单")
        items.forEachIndexed { index, item ->
            expect(item.platform == platform, "$api 第${index + 1}个 platform 不匹配: ${item.platform.id}")
            expect(item.id.isNotBlank(), "$api 第${index + 1}个 id 为空")
            expect(item.name.isNotBlank(), "$api 第${index + 1}个 name 为空")
        }
    }

    private fun resolvePlatforms(): List<MusicPlatform> {
        val raw = System.getProperty("xmusic.apiTest.platform")?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_PLATFORMS
        val parsed = raw.split(',').mapNotNull { MusicPlatform.fromId(it) }.distinct()
        return parsed.ifEmpty { DEFAULT_PLATFORMS }
    }

    private fun resolveRedirectUrl(baseUrl: String, location: String): String? {
        if (location.isEmpty()) return null
        if (location.startsWith("http://") || location.startsWith("https://")) return location
        val schemeEnd = baseUrl.indexOf("://")
        if (schemeEnd < 0) return null
        val scheme = baseUrl.substring(0, schemeEnd)
        val afterScheme = baseUrl.substring(schemeEnd + 3)
        val hostEnd = afterScheme.indexOf('/').let { if (it < 0) afterScheme.length else it }
        val origin = "$scheme://${afterScheme.substring(0, hostEnd)}"
        return when {
            location.startsWith("//") -> "$scheme:$location"
            location.startsWith("/") -> "$origin$location"
            else -> null
        }
    }

    private fun writeReports(
        reportDir: File,
        results: List<ApiCaseResult>,
        keyword: String,
        fullLeaderboard: Boolean,
        platforms: List<MusicPlatform>
    ) {
        reportDir.mkdirs()
        val generatedAt = OffsetDateTime.now().toString()
        val passed = results.count { it.status == ApiStatus.PASS }
        val failed = results.count { it.status == ApiStatus.FAIL }
        val skipped = results.count { it.status == ApiStatus.SKIPPED }

        val markdown = buildString {
            appendLine("# XMusic 各平台接口契约测试报告")
            appendLine()
            appendLine("- 生成时间：$generatedAt")
            appendLine("- 平台：${platforms.joinToString { "${it.displayName}(${it.id})" }}")
            appendLine("- 搜索关键词：$keyword")
            appendLine("- 全量榜单：$fullLeaderboard")
            appendLine("- 汇总：通过 $passed / 失败 $failed / 跳过 $skipped / 共 ${results.size}")
            appendLine()
            appendLine("| 平台 | 接口 | 对象/参数 | 结果 | 耗时(ms) | 说明 |")
            appendLine("| --- | --- | --- | --- | --- | --- |")
            results.forEach { r ->
                appendLine(
                    "| ${r.platform} | ${r.api} | ${mdEscape(r.detail)} | ${r.status.label} | " +
                        "${r.durationMs} | ${mdEscape(r.message)} |"
                )
            }
        }
        File(reportDir, "api-report.md").writeText(markdown, Charsets.UTF_8)

        val jsonReport = buildJsonObject {
            put("generatedAt", generatedAt)
            put("keyword", keyword)
            put("fullLeaderboard", fullLeaderboard)
            put("total", results.size)
            put("passed", passed)
            put("failed", failed)
            put("skipped", skipped)
            putJsonArray("results") {
                results.forEach { r ->
                    addJsonObject {
                        put("platform", r.platform)
                        put("api", r.api)
                        put("detail", r.detail)
                        put("status", r.status.name)
                        put("durationMs", r.durationMs)
                        put("message", r.message)
                    }
                }
            }
        }
        File(reportDir, "api-report.json").writeText(
            Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), jsonReport),
            Charsets.UTF_8
        )
    }

    private fun mdEscape(raw: String): String =
        raw.replace("|", "\\|").replace("\r", " ").replace("\n", " ")

    private fun <T> AppResult<T>.apiSuccess(context: String): T = when (this) {
        is AppResult.Success -> data
        is AppResult.Failure -> {
            val failure = error
            throw ApiAssertionException(
                message = "$context 失败: ${failure.message}",
                retryable = failure is AppError.Timeout ||
                    (failure is AppError.Network &&
                        ((failure.statusCode ?: 0) >= 500 || failure.message.contains("超时")))
            )
        }
    }

    private fun expect(condition: Boolean, message: String) {
        if (!condition) throw ApiAssertionException(message)
    }

    private class ApiAssertionException(
        message: String,
        val retryable: Boolean = false
    ) : Exception(message)

    private enum class ApiStatus(val label: String) {
        PASS("通过"),
        FAIL("失败"),
        SKIPPED("跳过")
    }

    private data class ApiCaseResult(
        val platform: String,
        val api: String,
        val detail: String,
        val status: ApiStatus,
        val durationMs: Long,
        val message: String
    )

    private class ContractRecorder(
        private val results: MutableList<ApiCaseResult>
    ) {
        suspend fun <T> run(
            platform: MusicPlatform,
            api: String,
            detail: String,
            summarize: (T) -> String,
            block: suspend () -> T
        ): T? {
            val startNs = System.nanoTime()
            var attempt = 0
            while (true) {
                try {
                    val value = block()
                    val durationMs = (System.nanoTime() - startNs) / 1_000_000
                    val summary = summarize(value)
                    results += ApiCaseResult(
                        platform = platform.id,
                        api = api,
                        detail = detail,
                        status = ApiStatus.PASS,
                        durationMs = durationMs,
                        message = summary
                    )
                    println("[PASS] ${platform.id} $api($detail) ${durationMs}ms $summary")
                    return value
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val retryable = e is ApiAssertionException && e.retryable
                    if (attempt == 0 && retryable) {
                        attempt++
                        println("[RETRY] ${platform.id} $api($detail): ${e.message}")
                        delay(RETRY_DELAY_MS)
                        continue
                    }
                    val durationMs = (System.nanoTime() - startNs) / 1_000_000
                    val message = e.message ?: e::class.simpleName ?: "未知错误"
                    results += ApiCaseResult(
                        platform = platform.id,
                        api = api,
                        detail = detail,
                        status = ApiStatus.FAIL,
                        durationMs = durationMs,
                        message = message
                    )
                    println("[FAIL] ${platform.id} $api($detail) ${durationMs}ms $message")
                    return null
                }
            }
        }

        fun skip(platform: MusicPlatform, api: String, detail: String, note: String) {
            results += ApiCaseResult(
                platform = platform.id,
                api = api,
                detail = detail,
                status = ApiStatus.SKIPPED,
                durationMs = 0L,
                message = note
            )
            println("[SKIP] ${platform.id} $api($detail) $note")
        }
    }

    private companion object {
        val DEFAULT_PLATFORMS = listOf(
            MusicPlatform.TX,
            MusicPlatform.KW,
            MusicPlatform.KG,
            MusicPlatform.WY,
            MusicPlatform.MG
        )
        val HOT_AND_SUGGEST_UNSUPPORTED = setOf(MusicPlatform.MG)
        val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        const val MAX_REDIRECTS = 3
        const val RETRY_DELAY_MS = 1_000L
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
