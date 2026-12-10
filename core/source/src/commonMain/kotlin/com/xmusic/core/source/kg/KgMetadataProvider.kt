package com.xmusic.core.source.kg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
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
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder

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

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val hash = UrlEncoder.encodeUrlComponent(track.songMid)
        val duration = track.durationMs.coerceAtLeast(0L)
        val searchReq = HttpRequestSpec(
            url = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=&duration=$duration&hash=$hash",
            method = "GET",
            headers = mapOf("User-Agent" to DEFAULT_UA)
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

        val (id, accesskey) = KgResponseParser.parseLyricCandidate(searchRes)
            ?: return AppResult.Success(com.xmusic.core.source.LrcParser.parse(""))

        val dlReq = HttpRequestSpec(
            url = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accesskey&fmt=lrc&charset=utf8",
            method = "GET",
            headers = mapOf("User-Agent" to DEFAULT_UA)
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
        val apiRequest = HttpRequestSpec(
            url = "https://mobilecdnbj.kugou.com/api/v3/special/song?specialid=$encodedId&page=$page&pagesize=$limit&plat=0&version=9108",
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
        return when (val response = httpClient.execute(fallbackRequest)) {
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

    override fun getLeaderboards(): List<LeaderboardItem> = BUILTIN_BOARDS

    override suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encodedId = UrlEncoder.encodeUrlComponent(bangId)
        val request = HttpRequestSpec(
            url = "https://m.kugou.com/rank/info/?rankid=$encodedId&page=$page&json=true",
            method = "GET",
            headers = mapOf("User-Agent" to MOBILE_UA)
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
                    KgDiscoverParser.parseLeaderboardTracks(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        val BUILTIN_BOARDS = listOf(
            LeaderboardItem(id = "kg_6666", bangId = "6666", name = "酷狗飙升榜", platform = MusicPlatform.KG, updateFrequency = "每日更新"),
            LeaderboardItem(id = "kg_8888", bangId = "8888", name = "酷狗TOP500", platform = MusicPlatform.KG, updateFrequency = "每日更新"),
            LeaderboardItem(id = "kg_23784", bangId = "23784", name = "网络红歌榜", platform = MusicPlatform.KG, updateFrequency = "每周更新"),
            LeaderboardItem(id = "kg_24971", bangId = "24971", name = "DJ热歌榜", platform = MusicPlatform.KG, updateFrequency = "每周更新"),
            LeaderboardItem(id = "kg_31308", bangId = "31308", name = "华语新歌榜", platform = MusicPlatform.KG, updateFrequency = "每日更新"),
            LeaderboardItem(id = "kg_31310", bangId = "31310", name = "欧美新歌榜", platform = MusicPlatform.KG, updateFrequency = "每周更新")
        )
    }
}
