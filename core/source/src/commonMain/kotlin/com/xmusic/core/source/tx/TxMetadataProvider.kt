package com.xmusic.core.source.tx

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
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.LxLeaderboardCatalog
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchDiscoveryParser
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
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

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val body = buildJsonObject {
            putJsonObject("comm") {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            }
            putJsonObject("req_0") {
                put("method", "DoSearchForQQMusicDesktop")
                put("module", "music.search.SearchCgiService")
                putJsonObject("param") {
                    put("grp", 1)
                    put("num_per_page", limit)
                    put("page_num", page)
                    put("query", keyword.trim())
                    put("search_type", 0)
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
                            message = "QQ音乐搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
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
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐热搜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseTxHotKeywords(response.data.body)
                }
            }
        }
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
        val body = buildJsonObject {
            putJsonObject("comm") {
                put("ct", "19")
                put("cv", "1859")
                put("uin", "0")
            }
            putJsonObject("req_0") {
                put("method", "DoSearchForQQMusicDesktop")
                put("module", "music.search.SearchCgiService")
                putJsonObject("param") {
                    put("grp", 1)
                    put("num_per_page", limit)
                    put("page_num", page)
                    put("query", keyword.trim())
                    put("search_type", 3)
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
                            message = "QQ音乐歌单搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    TxDiscoverParser.parseSearchSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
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
            SongListTag("10000000", "流行"),
            SongListTag("165", "国语"),
            SongListTag("136", "经典"),
            SongListTag("141", "KTV热歌"),
            SongListTag("52", "治愈"),
            SongListTag("142", "车载")
        ),
        groups = listOf(
            SongListTagGroup(
                "语种",
                listOf(
                    SongListTag("165", "国语"),
                    SongListTag("166", "粤语"),
                    SongListTag("167", "英语"),
                    SongListTag("168", "韩语"),
                    SongListTag("169", "日语")
                )
            ),
            SongListTagGroup(
                "流派",
                listOf(
                    SongListTag("6", "流行"),
                    SongListTag("8", "R&B"),
                    SongListTag("15", "Hip-Hop"),
                    SongListTag("11", "摇滚"),
                    SongListTag("28", "民谣"),
                    SongListTag("24", "电音")
                )
            ),
            SongListTagGroup(
                "心情",
                listOf(
                    SongListTag("52", "伤感"),
                    SongListTag("122", "安静"),
                    SongListTag("117", "快乐"),
                    SongListTag("116", "治愈"),
                    SongListTag("125", "励志")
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
        val useHotRecommend = (sortId == "recommend" || sortId == null) && tagId.isNullOrBlank()
        val body = if (useHotRecommend) {
            """
                {
                  "comm": {"cv": 1602, "ct": 20},
                  "recomPlaylist": {
                    "method": "get_hot_recommend",
                    "param": {"async": 1, "cmd": 2},
                    "module": "playlist.HotRecommendServer"
                  }
                }
            """.trimIndent()
        } else {
            val orderId = when (sortId) {
                "new" -> 2
                "recommend",
                "hot" -> 5
                else -> if (sort == SongListSort.NEW) 2 else 5
            }
            val categoryId = tagId?.toIntOrNull() ?: 10000000
            val sin = ((page - 1).coerceAtLeast(0)) * limit
            """
                {
                  "comm": {"cv": 1602, "ct": 20},
                  "playlist": {
                    "method": "get_playlist_by_tag",
                    "param": {
                      "id": $categoryId,
                      "sin": $sin,
                      "size": $limit,
                      "order": $orderId,
                      "cur_page": $page
                    },
                    "module": "playlist.PlayListPlazaServer"
                  }
                }
            """.trimIndent()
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
                    TxDiscoverParser.parseSongLists(response.data.body, page = page, limit = limit)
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

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
