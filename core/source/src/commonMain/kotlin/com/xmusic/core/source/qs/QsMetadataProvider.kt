package com.xmusic.core.source.qs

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
 * 汽水音乐（qs）元数据适配器：搜索、歌词、歌单与排行榜。
 */
class QsMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.QS

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/search/track?q=$encoded&offset=$offset&count=$limit",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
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
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/search/playlist?q=$encoded&offset=$offset&count=$limit",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐歌单搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val id = UrlEncoder.encodeUrlComponent(track.songMid)
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/track_v2?track_id=$id",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐歌词请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseLyricResponse(response.data.body)
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "recommend", name = "推荐")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf("抖音热曲", "R&B", "CityPop", "氛围感", "深夜").map { SongListTag(it, it) },
        groups = listOf(
            SongListTagGroup("氛围风格", listOf("抖音热曲", "R&B", "CityPop", "Indie", "电子").map { SongListTag(it, it) }),
            SongListTagGroup("情绪", listOf("深夜", "chill", "微醺", "通勤").map { SongListTag(it, it) })
        )
    )

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int,
        sortId: String?,
        tagId: String?
    ): AppResult<SongListPage> {
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val tagParam = tagId?.takeIf { it.isNotBlank() }?.let { "&tag=${UrlEncoder.encodeUrlComponent(it)}" }.orEmpty()
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/discover/playlists?offset=$offset&count=$limit$tagParam",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐歌单请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getSongListDetail(
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        val id = UrlEncoder.encodeUrlComponent(listId)
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/playlist/detail?playlist_id=$id",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐歌单详情请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseSongListDetail(response.data.body, listId = listId)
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
        val id = UrlEncoder.encodeUrlComponent(bangId)
        val request = HttpRequestSpec(
            url = "https://api.qishui.com/luna/pc/chart/detail?chart_id=$id",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.douyin.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "汽水音乐榜单请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    QsResponseParser.parseLeaderboardTracks(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    private companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        val BUILTIN_BOARDS = listOf(
            LeaderboardItem(id = "qs_hot", bangId = "hot", name = "汽水热歌榜", platform = MusicPlatform.QS, updateFrequency = "每日更新"),
            LeaderboardItem(id = "qs_new", bangId = "new", name = "汽水新歌榜", platform = MusicPlatform.QS, updateFrequency = "每日更新"),
            LeaderboardItem(id = "qs_douyin", bangId = "douyin", name = "抖音热歌榜", platform = MusicPlatform.QS, updateFrequency = "实时更新")
        )
    }
}
