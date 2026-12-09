package com.xmusic.core.source.mg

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
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder

/**
 * 咪咕音乐（mg）元数据适配器：搜索、歌词、歌单广场与排行榜。
 */
class MgMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.MG

    override suspend fun search(
        keyword: String,
        page: Int,
        limit: Int
    ): AppResult<SearchResult> {
        val encoded = UrlEncoder.encodeUrlComponent(keyword.trim())
        val request = HttpRequestSpec(
            url = "https://m.music.migu.cn/migu/remoting/scr_search_tag?rows=$limit&type=2&keyword=$encoded&pgc=$page",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://m.music.migu.cn/",
                "User-Agent" to MOBILE_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    MgResponseParser.parseSearchResponse(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val directUrl = track.extra["lyricUrl"]
        if (!directUrl.isNullOrBlank()) {
            val directReq = HttpRequestSpec(
                url = directUrl,
                method = "GET",
                headers = mapOf("Referer" to "https://m.music.migu.cn/")
            )
            val res = httpClient.execute(directReq)
            if (res is AppResult.Success && res.data.statusCode in 200..299 && res.data.body.isNotBlank()) {
                return AppResult.Success(LrcParser.parse(rawLrc = res.data.body))
            }
        }

        val id = UrlEncoder.encodeUrlComponent(track.songMid)
        val request = HttpRequestSpec(
            url = "https://music.migu.cn/v3/api/music/audioPlayer/getLyric?copyrightId=$id",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.migu.cn/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕歌词请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    MgResponseParser.parseLyricResponse(response.data.body)
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "recommend", name = "推荐")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf(
            SongListTag("1000001672", "流行"),
            SongListTag("1000001795", "伤感"),
            SongListTag("1000001675", "中国风"),
            SongListTag("1000001635", "经典老歌"),
            SongListTag("1000001762", "国语")
        ),
        groups = listOf(
            SongListTagGroup(
                "热门",
                listOf(
                    SongListTag("1000001672", "流行"),
                    SongListTag("1003449727", "厂牌"),
                    SongListTag("1000001795", "伤感"),
                    SongListTag("1001076080", "电影"),
                    SongListTag("1000001675", "中国风"),
                    SongListTag("1000001635", "经典老歌"),
                    SongListTag("1000001831", "翻唱"),
                    SongListTag("1000001762", "国语")
                )
            ),
            SongListTagGroup(
                "场景",
                listOf(
                    SongListTag("1000587689", "清晨"),
                    SongListTag("1000587690", "夜晚"),
                    SongListTag("1000587688", "睡前安眠"),
                    SongListTag("1000093923", "驾车"),
                    SongListTag("1003449615", "运动"),
                    SongListTag("1000001634", "咖啡馆")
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
        val url = if (!tagId.isNullOrBlank()) {
            val encodedTag = UrlEncoder.encodeUrlComponent(tagId)
            "https://app.c.nf.migu.cn/pc/v1.0/template/musiclistplaza-listbytag/release?pageNumber=$page&templateVersion=2&tagId=$encodedTag"
        } else {
            "https://app.c.nf.migu.cn/pc/bmw/page-data/playlist-square-recommend/v1.0?templateVersion=2&pageNo=$page"
        }
        val request = HttpRequestSpec(
            url = url,
            method = "GET",
            headers = mapOf(
                "Referer" to "https://m.music.migu.cn/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕歌单请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    MgDiscoverParser.parseSongLists(response.data.body, page = page, limit = limit)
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
            url = "https://app.c.nf.migu.cn/MIGUM3.0/resource/playlist/song/v2.0?pageNo=$page&pageSize=$limit&playlistId=$encodedId",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://m.music.migu.cn/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕歌单详情请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    MgDiscoverParser.parseSongListDetail(response.data.body, listId = listId)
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
            url = "https://m.music.migu.cn/migu/remoting/ranking_list_tag?nid=$encodedId&pageSize=$limit&pageNo=${(page - 1).coerceAtLeast(0)}",
            method = "GET",
            headers = mapOf(
                "Referer" to "https://m.music.migu.cn/",
                "User-Agent" to MOBILE_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕排行榜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    MgDiscoverParser.parseLeaderboardTracks(response.data.body, page = page, limit = limit)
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
            LeaderboardItem(id = "mg_27553319", bangId = "27553319", name = "尖叫热歌榜", platform = MusicPlatform.MG, updateFrequency = "每日更新"),
            LeaderboardItem(id = "mg_27553408", bangId = "27553408", name = "尖叫新歌榜", platform = MusicPlatform.MG, updateFrequency = "每日更新"),
            LeaderboardItem(id = "mg_27553539", bangId = "27553539", name = "尖叫原创榜", platform = MusicPlatform.MG, updateFrequency = "每周更新"),
            LeaderboardItem(id = "mg_23603703", bangId = "23603703", name = "内地榜", platform = MusicPlatform.MG, updateFrequency = "每周更新"),
            LeaderboardItem(id = "mg_23603721", bangId = "23603721", name = "港台榜", platform = MusicPlatform.MG, updateFrequency = "每周更新"),
            LeaderboardItem(id = "mg_23603926", bangId = "23603926", name = "欧美榜", platform = MusicPlatform.MG, updateFrequency = "每周更新")
        )
    }
}
