package com.xmusic.core.source.kg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTag
import com.xmusic.core.model.SongListTagGroup
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.LxLeaderboardCatalog
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchDiscoveryParser
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.TrackSourceMatcher
import com.xmusic.core.source.UrlEncoder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * 酷狗音乐（kg）元数据适配器：搜索、歌词、歌单广场与排行榜。
 */
class KgMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.KG

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val request = HttpRequestSpec(
            url = "https://songsearch.kugou.com/song_search_v2?keyword=$encoded&page=$page&pagesize=$limit&platform=WebFilter",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> {
        val request = HttpRequestSpec(
            url = "http://mobilecdn.kugou.com/api/v3/search/hot?format=json&plat=0&count=20",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗热搜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseKgHotKeywords(response.data.body)
                }
            }
        }
    }

    override suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        val encoded = UrlEncoder.encodeUrlComponent(trimmed)
        val request = HttpRequestSpec(
            url = "https://searchtip.kugou.com/getSearchTip?MusicTipCount=10&keyword=$encoded",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗联想请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseKgSuggestions(response.data.body, query = trimmed)
                }
            }
        }
    }

    override suspend fun searchSongLists(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val request = HttpRequestSpec(
            url = "http://msearchcdn.kugou.com/api/v3/search/special?format=json&keyword=$encoded&page=$page&pagesize=$limit",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗歌单搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgDiscoverParser.parseSearchSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val hash = UrlEncoder.encodeUrlComponent(track.songMid)
        val primaryArtist = TrackSourceMatcher.extractPrimaryArtist(track.artist)
        val rawKeyword = if (primaryArtist.isNotEmpty()) {
            "$primaryArtist - ${track.name}"
        } else {
            track.name
        }
        val keyword = UrlEncoder.encodeUrlComponent(rawKeyword)
        val timelength = track.durationMs.coerceAtLeast(0L)
        val searchReq = HttpRequestSpec(
            url = "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword=$keyword" +
                "&hash=$hash&timelength=$timelength&lrctxt=1",
            method = "GET",
            headers = mapOf(
                "KG-RC" to "1",
                "KG-THash" to "expand_search_manager.cpp:852736169:451",
                "User-Agent" to LYRIC_UA
            )
        )
        val searchRes = when (val res = httpClient.execute(searchReq)) {
            is AppResult.Failure -> return res
            is AppResult.Success -> {
                if (res.data.statusCode !in 200..299) {
                    return AppResult.Failure(
                        AppError.Network(
                            message = "酷狗歌词搜索失败 (HTTP ${res.data.statusCode})",
                            statusCode = res.data.statusCode
                        )
                    )
                }
                res.data.body
            }
        }

        val candidate = when (val parsed = KgResponseParser.parseLyricCandidateResult(searchRes, targetTrack = track)) {
            is AppResult.Failure -> return parsed
            is AppResult.Success -> parsed.data
                ?: return AppResult.Success(com.xmusic.core.source.LrcParser.parse(""))
        }
        val (id, accesskey) = candidate
        val downloadHeaders = mapOf(
            "KG-RC" to "1",
            "KG-THash" to "expand_search_manager.cpp:852736169:451",
            "User-Agent" to LYRIC_UA
        )

        // 优先请求 KRC 逐字歌词（含译文与音译），失败或无有效逐字行时无缝回退标准 LRC。
        val krcReq = HttpRequestSpec(
            url = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accesskey&fmt=krc&charset=utf8",
            method = "GET",
            headers = downloadHeaders
        )
        val krcRes = httpClient.execute(krcReq)
        if (krcRes is AppResult.Success && krcRes.data.statusCode in 200..299) {
            val krcData = (KgResponseParser.parseKrcDownloadResponse(krcRes.data.body) as? AppResult.Success)?.data
            if (krcData != null) {
                return AppResult.Success(krcData)
            }
        }

        val dlReq = HttpRequestSpec(
            url = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accesskey&fmt=lrc&charset=utf8",
            method = "GET",
            headers = downloadHeaders
        )
        return when (val dlRes = httpClient.execute(dlReq)) {
            is AppResult.Failure -> dlRes
            is AppResult.Success -> {
                if (dlRes.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗歌词下载失败 (HTTP ${dlRes.data.statusCode})",
                            statusCode = dlRes.data.statusCode
                        )
                    )
                } else {
                    KgResponseParser.parseLyricDownloadResponse(dlRes.data.body)
                }
            }
        }
    }

    override suspend fun trackById(songMid: String): Track? {
        if (!Regex("[a-fA-F0-9]{32}").matches(songMid)) return null
        val probe = Track("kg_$songMid", songMid, "", "", platform = platform)
        val response = httpClient.execute(resourceInfoRequest(probe).copy(
            url = "https://media.store.kugou.com/v1/get_res_privilege"
        )) as? AppResult.Success ?: return null
        if (response.data.statusCode !in 200..299) return null
        return KgResponseParser.parseTrackDetail(response.data.body, songMid)
    }

    private fun resourceInfoRequest(track: Track): HttpRequestSpec {
        val hash = track.songMid
        val albumId = track.extra["albumId"].orEmpty()
        val audioId = track.extra["audioId"].orEmpty().substringBefore('_')
        val body = buildJsonObject {
            put("appid", 1001)
            put("area_code", "1")
            put("behavior", "play")
            put("clientver", "9020")
            put("need_hash_offset", 1)
            put("relate", 1)
            putJsonArray("resource") {
                addJsonObject {
                    put("album_audio_id", audioId.ifEmpty { hash })
                    put("album_id", albumId)
                    put("hash", hash)
                    put("id", 0)
                    put("name", "${track.artist} - ${track.name}.mp3")
                    put("type", "audio")
                }
            }
            put("token", "")
            put("userid", 0)
            put("vip", 0)
        }.toString()
        return HttpRequestSpec(
            url = "http://media.store.kugou.com/v1/get_res_privilege",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "KG-RC" to "1",
                "KG-THash" to "expand_search_manager.cpp:852736169:451",
                "User-Agent" to "KuGou2012-9020-ExpandSearchManager"
            ),
            body = body
        )
    }

    override suspend fun getCover(track: Track): AppResult<String> {
        return when (val response = httpClient.execute(resourceInfoRequest(track))) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗封面请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgResponseParser.parseCoverResponse(response.data.body)
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "recommend", name = "推荐"),
        SongListSortOption(id = "hot", name = "最热"),
        SongListSortOption(id = "new", name = "最新"),
        SongListSortOption(id = "hot_collect", name = "热藏"),
        SongListSortOption(id = "soar", name = "飙升")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf(
            SongListTag("68", "DJ"),
            SongListTag("112", "网络红歌"),
            SongListTag("9", "经典老歌"),
            SongListTag("33", "伤感"),
            SongListTag("80", "广场舞"),
            SongListTag("16", "粤语")
        ),
        groups = listOf(
            SongListTagGroup(
                "热门分类",
                listOf(
                    SongListTag("112", "网络红歌"),
                    SongListTag("68", "DJ热舞"),
                    SongListTag("9", "经典老歌"),
                    SongListTag("33", "伤感情歌"),
                    SongListTag("130", "车载音乐")
                )
            ),
            SongListTagGroup(
                "语种",
                listOf(
                    SongListTag("8", "华语"),
                    SongListTag("16", "粤语"),
                    SongListTag("17", "欧美"),
                    SongListTag("18", "日韩")
                )
            ),
            SongListTagGroup(
                "风格",
                listOf(
                    SongListTag("3", "流行"),
                    SongListTag("26", "摇滚"),
                    SongListTag("22", "民谣"),
                    SongListTag("23", "古风"),
                    SongListTag("29", "ACG")
                )
            )
        )
    )

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int,
        sortId: String?,
        tagId: String?
    ): AppResult<SongListPage> {
        val sortType = when (sortId) {
            "recommend" -> 5
            "hot" -> 6
            "new" -> 7
            "hot_collect" -> 3
            "soar" -> 8
            else -> if (sort == SongListSort.NEW) 7 else 6
        }
        val categoryCode = tagId?.takeIf { it.isNotBlank() }?.let(UrlEncoder::encodeUrlComponent).orEmpty()
        val request = HttpRequestSpec(
            url = "http://www2.kugou.kugou.com/yueku/v9/special/getSpecial?is_ajax=1&cdn=cdn&t=$sortType&c=$categoryCode&p=$page",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://www.kugou.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗歌单请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgDiscoverParser.parseSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getSongListDetail(
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val encodedId = UrlEncoder.encodeUrlComponent(listId)
        // 该域名 HTTPS 返回的是 CDN 默认证书（与域名不匹配），强制 HTTPS 会校验失败，需与榜单接口一致走 HTTP。
        val apiRequest = HttpRequestSpec(
            url = "http://mobilecdnbj.kugou.com/api/v3/special/song?specialid=$encodedId&page=$page&pagesize=$limit&plat=0&version=9108",
            method = "GET",
            headers = mapOf("User-Agent" to MOBILE_UA)
        )
        val apiResponse = httpClient.execute(apiRequest)
        if (apiResponse is AppResult.Success && apiResponse.data.statusCode in 200..299) {
            val parsed = KgDiscoverParser.parseSongListDetail(apiResponse.data.body, listId = listId)
            if (parsed is AppResult.Success && parsed.data.tracks.isNotEmpty()) {
                return parsed
            }
        }

        val fallbackRequest = HttpRequestSpec(
            url = "https://m.kugou.com/plist/list/$encodedId?json=true&page=$page",
            method = "GET",
            headers = mapOf("User-Agent" to MOBILE_UA)
        )
        // 共享客户端关闭了自动重定向，而备用接口会 301 到短链地址，需手动跟随。
        return when (val response = executeWithRedirects(fallbackRequest)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗歌单详情请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgDiscoverParser.parseSongListDetail(response.data.body, listId = listId)
                }
            }
        }
    }

    override fun getLeaderboards(): List<LeaderboardItem> = LxLeaderboardCatalog.kugou

    override suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encodedId = UrlEncoder.encodeUrlComponent(bangId)
        val pageSize = limit.coerceIn(1, 500)
        // 洛雪使用的酷狗公开榜单接口仅提供 HTTP，支持按页返回完整的榜单元数据。
        val request = HttpRequestSpec(
            url = "http://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=1&plat=0" +
                "&pagesize=$pageSize&area_code=1&page=$page&rankid=$encodedId&with_res_tag=0&show_portrait_mv=1"
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗排行榜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    KgDiscoverParser.parseLeaderboardTracks(response.data.body, page = page, limit = pageSize)
                }
            }
        }
    }

    private suspend fun executeWithRedirects(
        request: HttpRequestSpec,
        maxRedirects: Int = 3
    ): AppResult<HttpResponseData> {
        var currentUrl = request.url
        var hops = 0
        while (true) {
            val response = httpClient.execute(request.copy(url = currentUrl))
            if (response !is AppResult.Success ||
                response.data.statusCode !in REDIRECT_STATUS_CODES ||
                hops >= maxRedirects
            ) {
                return response
            }
            val location = response.data.headers.entries
                .firstOrNull { it.key.equals("Location", ignoreCase = true) }
                ?.value
                ?.trim()
                .orEmpty()
            val nextUrl = resolveRedirectUrl(currentUrl, location) ?: return response
            currentUrl = nextUrl
            hops++
        }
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

    private companion object {
        val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        const val LYRIC_UA = "KuGou2012-9020-ExpandSearchManager"

        fun jsonEscape(value: String): String =
            value.replace("\\", "\\\\").replace("\"", "\\\"")
    }
}
