package com.xmusic.core.source.kg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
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

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val sortType = if (sort == SongListSort.NEW) 5 else 6
        val request = HttpRequestSpec(
            url = "https://m.kugou.com/plist/index&json=true&page=$page&sort=$sortType",
            method = "GET",
            headers = mapOf("User-Agent" to MOBILE_UA)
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
        val request = HttpRequestSpec(
            url = "https://m.kugou.com/plist/list/$encodedId?json=true&page=$page",
            method = "GET",
            headers = mapOf("User-Agent" to MOBILE_UA)
        )
        return when (val response = httpClient.execute(request)) {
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
            LeaderboardItem(id = "kg_6666", bangId = "6666", name = "酷狗飙升榜", platform = MusicPlatform.KG),
            LeaderboardItem(id = "kg_8888", bangId = "8888", name = "酷狗TOP500", platform = MusicPlatform.KG),
            LeaderboardItem(id = "kg_23784", bangId = "23784", name = "网络红歌榜", platform = MusicPlatform.KG),
            LeaderboardItem(id = "kg_24971", bangId = "24971", name = "DJ热歌榜", platform = MusicPlatform.KG),
            LeaderboardItem(id = "kg_31308", bangId = "31308", name = "华语新歌榜", platform = MusicPlatform.KG),
            LeaderboardItem(id = "kg_31310", bangId = "31310", name = "欧美新歌榜", platform = MusicPlatform.KG)
        )
    }
}
