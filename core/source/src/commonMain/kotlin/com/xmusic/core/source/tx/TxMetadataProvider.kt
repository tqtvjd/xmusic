package com.xmusic.core.source.tx

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistDetail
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
import com.xmusic.core.source.UrlEncoder
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * QQ音乐（tx）元数据适配器：搜索、歌词、歌单广场与排行榜。
 */
class TxMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.TX

    override suspend fun trackById(songMid: String): Track? {
        val body = buildJsonObject {
            putJsonObject("comm") { put("ct", 24); put("cv", 0) }
            putJsonObject("songinfo") {
                put("method", "get_song_detail_yqq")
                put("module", "music.pf_song_detail_svr")
                putJsonObject("param") { put("song_mid", songMid) }
            }
        }
        val response = executeMobileSearchRequest(body.toString(), "歌曲信息") as? AppResult.Success ?: return null
        return TxResponseParser.parseTrackDetail(response.data.body)?.takeIf { it.songMid == songMid }
    }

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val trimmed = keyword.trim()
        var lastResult: AppResult<SearchResult>? = null
        repeat(MAX_SEARCH_ATTEMPTS) { attempt ->
            val body = buildMobileSearchBody(trimmed, page, limit, searchType = 0)
            when (val response = executeMobileSearchRequest(body, "QQ音乐搜索")) {
                is AppResult.Failure -> lastResult = response
                is AppResult.Success -> {
                    val parsed = TxResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                    when (parsed) {
                        is AppResult.Failure -> return parsed
                        is AppResult.Success -> if (parsed.data.tracks.isNotEmpty()) return parsed
                    }
                    // 匿名移动搜索会按 QIMEI36 限流返回空列表，更换新设备标识后重试。
                    lastResult = parsed
                }
            }
            if (attempt < MAX_SEARCH_ATTEMPTS - 1) delay(RETRY_DELAY_MS)
        }
        // 移动搜索可能整体被风控为 2001/空列表，退回到旧版 Web 搜索兜底。
        val fallback = requestLegacySearch(trimmed, page, limit)
        return when (fallback) {
            is AppResult.Success -> if (fallback.data.tracks.isNotEmpty()) fallback else lastResult ?: fallback
            is AppResult.Failure -> lastResult ?: fallback
        }
    }

    private suspend fun requestLegacySearch(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword)
        val request = HttpRequestSpec(
            url = "https://c.y.qq.com/soso/fcgi-bin/search_cp" +
                "?w=$encoded&p=$page&n=$limit&t=0&format=json&g_tk=5381&loginUin=0&hostUin=0" +
                "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxResponseParser.parseLegacySearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    private suspend fun executeMobileSearchRequest(
        body: String,
        label: String
    ): AppResult<HttpResponseData> {
        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "Origin" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "${label}请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    response
                }
            }
        }
    }

    private fun buildMobileSearchBody(
        keyword: String,
        page: Int,
        limit: Int,
        searchType: Int
    ): String {
        val qimei = randomQimei36()
        val searchId = randomSearchId()
        return buildJsonObject {
            putJsonObject("comm") {
                put("cv", 13020508)
                put("v", 13020508)
                put("QIMEI36", qimei)
                put("ct", "11")
                put("tmeAppID", "qqmusic")
                put("format", "json")
                put("inCharset", "utf-8")
                put("outCharset", "utf-8")
                put("uid", "3931641530")
            }
            putJsonObject("req_0") {
                put("module", "music.search.SearchCgiService")
                put("method", "DoSearchForQQMusicMobile")
                putJsonObject("param") {
                    put("searchid", searchId)
                    put("query", keyword)
                    put("search_type", searchType)
                    put("num_per_page", limit)
                    put("page_num", page)
                    put("highlight", 1)
                    put("grp", 1)
                }
            }
        }.toString()
    }

    private fun randomQimei36(): String = buildString(36) {
        repeat(36) { append(HEX_CHARS[Random.nextInt(HEX_CHARS.length)]) }
    }

    private fun randomSearchId(): String {
        val high = Random.nextLong(1, 21) * 18_014_398_509_481_984L
        val mid = Random.nextLong(0, 4_194_304L) * 4_294_967_296L
        return (high + mid).toString()
    }

    override suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> {
        val request = HttpRequestSpec(
            url = "https://c.y.qq.com/splcloud/fcgi-bin/gethotkey.fcg?format=json",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        var lastResult: AppResult<List<SearchHotKeyword>>? = null
        // 该接口由多台 nginx 节点随机返回 HTTP 500（空响应），重试可显著提高成功率。
        repeat(MAX_HOT_RETRY_ATTEMPTS) { attempt ->
            when (val response = httpClient.execute(request)) {
                is AppResult.Failure -> lastResult = response
                is AppResult.Success -> {
                    if (response.data.statusCode !in 200..299) {
                        lastResult = AppResult.Failure(
                            AppError.Network(
                                message = "QQ音乐热搜请求失败 (HTTP ${response.data.statusCode})",
                                statusCode = response.data.statusCode
                            )
                        )
                    } else {
                        val parsed = SearchDiscoveryParser.parseTxHotKeywords(response.data.body)
                        when (parsed) {
                            is AppResult.Failure -> lastResult = parsed
                            is AppResult.Success -> {
                                if (parsed.data.isNotEmpty()) return parsed
                                lastResult = parsed
                            }
                        }
                    }
                }
            }
            if (attempt < MAX_HOT_RETRY_ATTEMPTS - 1) delay(HOT_RETRY_DELAY_MS)
        }
        return lastResult ?: AppResult.Failure(AppError.Network("QQ音乐热搜请求失败"))
    }

    override suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        val encoded = UrlEncoder.encodeUrlComponent(trimmed)
        val request = HttpRequestSpec(
            url = "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?is_xml=0&format=json&key=$encoded",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐联想请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseTxSuggestions(response.data.body, query = trimmed)
                }
            }
        }
    }

    override suspend fun searchSongLists(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val trimmed = keyword.trim()
        var lastResult: AppResult<SongListPage>? = null
        repeat(MAX_SEARCH_ATTEMPTS) { attempt ->
            val body = buildMobileSearchBody(trimmed, page, limit, searchType = 3)
            when (val response = executeMobileSearchRequest(body, "QQ音乐歌单搜索")) {
                is AppResult.Failure -> lastResult = response
                is AppResult.Success -> {
                    val parsed = TxDiscoverParser.parseSearchSongLists(response.data.body, page = page, limit = limit)
                    when (parsed) {
                        is AppResult.Failure -> return parsed
                        is AppResult.Success -> if (parsed.data.items.isNotEmpty()) return parsed
                    }
                    lastResult = parsed
                }
            }
            if (attempt < MAX_SEARCH_ATTEMPTS - 1) delay(RETRY_DELAY_MS)
        }
        return lastResult ?: AppResult.Failure(AppError.Network("QQ音乐歌单搜索失败"))
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val mid = UrlEncoder.encodeUrlComponent(track.songMid)
        val request = HttpRequestSpec(
            url = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐歌词请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxResponseParser.parseLyricResponse(response.data.body)
                }
            }
        }
    }

    override suspend fun getCover(track: Track): AppResult<String> {
        val body = buildJsonObject {
            putJsonObject("comm") {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            }
            putJsonObject("req") {
                put("module", "music.pf_song_detail_svr")
                put("method", "get_song_detail_yqq")
                putJsonObject("param") {
                    put("song_type", 0)
                    put("song_mid", track.songMid)
                }
            }
        }.toString()
        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐封面请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxResponseParser.parseCoverResponse(response.data.body)
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "recommend", name = "推荐"),
        SongListSortOption(id = "hot", name = "最热"),
        SongListSortOption(id = "new", name = "最新")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf(
            SongListTag("3152", "流行"),
            SongListTag("1", "国语"),
            SongListTag("59", "经典老歌"),
            SongListTag("64", "KTV金曲"),
            SongListTag("7", "治愈"),
            SongListTag("3056", "网络歌曲")
        ),
        groups = listOf(
            SongListTagGroup(
                "语种",
                listOf(
                    SongListTag("1", "国语"),
                    SongListTag("146", "粤语"),
                    SongListTag("3", "英语"),
                    SongListTag("4", "韩语"),
                    SongListTag("5", "日语")
                )
            ),
            SongListTagGroup(
                "流派",
                listOf(
                    SongListTag("3152", "流行"),
                    SongListTag("43", "R&B"),
                    SongListTag("42", "说唱"),
                    SongListTag("41", "摇滚"),
                    SongListTag("48", "民谣"),
                    SongListTag("45", "电子")
                )
            ),
            SongListTagGroup(
                "心情",
                listOf(
                    SongListTag("74", "伤感"),
                    SongListTag("13", "安静"),
                    SongListTag("3142", "快乐"),
                    SongListTag("7", "治愈"),
                    SongListTag("16", "励志")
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
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val useRecommendFeed = (sortId == "recommend" || sortId == null) && tagId.isNullOrBlank()
        val body = if (useRecommendFeed) {
            buildJsonObject {
                putJsonObject("comm") {
                    put("cv", 1602)
                    put("ct", 20)
                }
                putJsonObject("playlist") {
                    put("module", "music.playlist.PlaylistSquare")
                    put("method", "GetRecommendWhole")
                    putJsonObject("param") {
                        put("IsReqFeed", true)
                        putJsonObject("FeedReq") {
                            put("From", (safePage - 1) * safeLimit)
                            put("Size", safeLimit)
                        }
                    }
                }
            }.toString()
        } else {
            val categoryId = tagId?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()
                ?: when (sortId) {
                    "new" -> 2
                    "hot" -> 3
                    else -> if (sort == SongListSort.NEW) 2 else 3
                }
            buildJsonObject {
                putJsonObject("comm") {
                    put("cv", 1602)
                    put("ct", 20)
                }
                putJsonObject("playlist") {
                    put("module", "playlist.PlayListCategoryServer")
                    put("method", "get_category_content")
                    putJsonObject("param") {
                        put("titleid", categoryId)
                        put("caller", "0")
                        put("category_id", categoryId)
                        put("size", safeLimit)
                        put("page", safePage - 1)
                        put("use_page", 1)
                    }
                }
            }.toString()
        }

        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐歌单请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxDiscoverParser.parseSongLists(response.data.body, page = safePage, limit = safeLimit)
                }
            }
        }
    }

    override suspend fun getSongListDetail(
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val dissId = listId.trim().toLongOrNull()
        if (dissId != null) {
            val songBegin = ((page - 1).coerceAtLeast(0)) * limit
            val musicuBody = """
                {
                  "comm": {"cv": 4747474, "ct": 24, "format": "json", "inCharset": "utf-8", "outCharset": "utf-8", "uin": 0},
                  "req_0": {
                    "module": "music.srfDissInfo.aiDissInfo",
                    "method": "uniform_get_Dissinfo",
                    "param": {
                      "disstid": $dissId,
                      "userinfo": 1,
                      "tag": 1,
                      "song_begin": $songBegin,
                      "song_num": $limit,
                      "onlysonglist": 0
                    }
                  }
                }
            """.trimIndent()
            val musicuRequest = HttpRequestSpec(
                url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
                method = "POST",
                headers = mapOf(
                    "Content-Type" to "application/json;charset=utf-8",
                    "Referer" to "https://y.qq.com/",
                    "User-Agent" to DEFAULT_UA
                ),
                body = musicuBody
            )
            val musicuResponse = httpClient.execute(musicuRequest)
            if (musicuResponse is AppResult.Success && musicuResponse.data.statusCode in 200..299) {
                val parsed = TxDiscoverParser.parseSongListDetail(musicuResponse.data.body, listId = listId)
                if (parsed is AppResult.Success && parsed.data.tracks.isNotEmpty()) {
                    return parsed
                }
            }
        }

        val encodedId = UrlEncoder.encodeUrlComponent(listId)
        val fallbackRequest = HttpRequestSpec(
            url = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&new_format=1&disstid=$encodedId&format=json",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://y.qq.com/n/yqq/playlist/$encodedId.html",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(fallbackRequest)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐歌单详情请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxDiscoverParser.parseSongListDetail(response.data.body, listId = listId)
                }
            }
        }
    }

    override fun getLeaderboards(): List<LeaderboardItem> = LxLeaderboardCatalog.qq

    override suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val topId = bangId.toIntOrNull() ?: 26
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val body = """
            {
              "detail": {
                "module": "musicToplist.ToplistInfoServer",
                "method": "GetDetail",
                "param": {
                  "topId": $topId,
                  "offset": $offset,
                  "num": $limit
                }
              },
              "comm": {"ct": 24, "cv": 0}
            }
        """.trimIndent()
        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐排行榜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxDiscoverParser.parseLeaderboardTracks(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getArtistDetail(
        artistId: String,
        artistName: String
    ): AppResult<ArtistDetail> {
        val safeMid = artistId.trim().takeIf { it.matches(TX_MID_REGEX) && !it.all(Char::isDigit) }
            ?: return AppResult.Failure(AppError.UnsupportedAction("QQ音乐歌手 MID 无效"))
        val body = buildJsonObject {
            putJsonObject("singer") {
                put("module", "music.web_singer_info_svr")
                put("method", "get_singer_detail_info")
                putJsonObject("param") {
                    put("singermid", safeMid)
                    put("sin", 0)
                    put("num", 30)
                }
            }
            putJsonObject("album") {
                put("module", "music.homepage.ArtistAlbumList")
                put("method", "get_artist_album")
                putJsonObject("param") {
                    put("singermid", safeMid)
                    put("begin", 0)
                    put("num", 20)
                }
            }
            putJsonObject("comm") {
                put("ct", 24)
                put("cv", 0)
            }
        }.toString()
        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("QQ音乐歌手请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    TxResponseParser.parseArtistDetailResponse(response.data.body, safeMid, artistName)
                }
            }
        }
    }

    override suspend fun getAlbumDetail(
        albumId: String,
        albumName: String,
        artistName: String
    ): AppResult<AlbumDetail> {
        val safeMid = albumId.trim().takeIf { it.matches(TX_MID_REGEX) && !it.all(Char::isDigit) }
            ?: return AppResult.Failure(AppError.UnsupportedAction("QQ音乐专辑 MID 无效"))
        val body = buildJsonObject {
            putJsonObject("info") {
                put("module", "music.musichallAlbum.AlbumInfoServer")
                put("method", "GetAlbumDetail")
                putJsonObject("param") {
                    put("albumMid", safeMid)
                }
            }
            putJsonObject("songs") {
                put("module", "music.musichallAlbum.AlbumSongList")
                put("method", "GetAlbumSongList")
                putJsonObject("param") {
                    put("albumMid", safeMid)
                    put("begin", 0)
                    put("num", 50)
                }
            }
            putJsonObject("comm") {
                put("ct", 24)
                put("cv", 0)
            }
        }.toString()
        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json;charset=utf-8",
                "Referer" to "https://y.qq.com/",
                "User-Agent" to DEFAULT_UA
            ),
            body = body
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("QQ音乐专辑请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    TxResponseParser.parseAlbumDetailResponse(response.data.body, safeMid, albumName, artistName)
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        const val HEX_CHARS = "0123456789abcdef"
        const val MAX_SEARCH_ATTEMPTS = 5
        const val RETRY_DELAY_MS = 300L
        const val MAX_HOT_RETRY_ATTEMPTS = 6
        const val HOT_RETRY_DELAY_MS = 150L
        val TX_MID_REGEX = Regex("^[A-Za-z0-9]+$")
    }
}
