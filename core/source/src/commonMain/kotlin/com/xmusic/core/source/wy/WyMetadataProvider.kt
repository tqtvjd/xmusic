package com.xmusic.core.source.wy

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
 * 网易云音乐元数据适配器（仅提供搜索与歌词元数据）。
 */
class WyMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.WY

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val formBody = "s=$encoded&type=1&offset=$offset&limit=$limit&total=true"

        val request = HttpRequestSpec(
            url = "https://music.163.com/api/cloudsearch/pc",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/x-www-form-urlencoded",
                "Referer" to "https://music.163.com/"
            ),
            body = formBody
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    WyResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val id = UrlEncoder.encodeUrlComponent(track.songMid)
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云歌词请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    WyResponseParser.parseLyricResponse(response.data.body)
                }
            }
        }
    }

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int
    ): AppResult<SongListPage> {
        val order = if (sort == SongListSort.HOT) "hot" else "new"
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/playlist/list?cat=%E5%85%A8%E9%83%A8&order=$order&offset=$offset&limit=$limit&total=true",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("网易云歌单请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    WyDiscoverParser.parseSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getSongListDetail(
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val id = UrlEncoder.encodeUrlComponent(listId.trim())
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/v6/playlist/detail?id=$id&n=1000&s=0",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("网易云歌单详情请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    WyDiscoverParser.parsePlaylistDetail(response.data.body, listId = listId, page = page, limit = limit)
                }
            }
        }
    }

    override fun getLeaderboards(): List<LeaderboardItem> = listOf(
        LeaderboardItem("wy_3778678", "3778678", "热歌榜", MusicPlatform.WY, "每周四更新"),
        LeaderboardItem("wy_19723756", "19723756", "飙升榜", MusicPlatform.WY, "每日更新"),
        LeaderboardItem("wy_3779629", "3779629", "新歌榜", MusicPlatform.WY, "每日更新"),
        LeaderboardItem("wy_2884035", "2884035", "原创榜", MusicPlatform.WY, "每周四更新")
    )

    override suspend fun getLeaderboardTracks(
        bangId: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val id = UrlEncoder.encodeUrlComponent(bangId.trim())
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/v6/playlist/detail?id=$id&n=1000&s=0",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("网易云排行榜请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    WyDiscoverParser.parseLeaderboardTracks(response.data.body, bangId = bangId, page = page, limit = limit)
                }
            }
        }
    }
}
