package com.xmusic.core.source.wy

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
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.LxLeaderboardCatalog
import com.xmusic.core.source.MusicMetadataProvider
import com.xmusic.core.source.SearchDiscoveryParser
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put

/**
 * 网易云音乐元数据适配器（仅提供搜索与歌词元数据）。
 */
class WyMetadataProvider(
    private val httpClient: NetworkHttpClient
) : MusicMetadataProvider {

    override val platform: MusicPlatform = MusicPlatform.WY

    override suspend fun trackById(songMid: String): Track? {
        if (songMid.toLongOrNull()?.toString() != songMid || songMid.startsWith('-')) return null
        val result = fetchTrackDetailsByIds(listOf(songMid), "歌曲信息读取失败")
        return (result as? AppResult.Success)?.data?.get(songMid)
    }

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

    override suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> {
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/search/hot?type=1111",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云热搜请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseWyHotKeywords(response.data.body)
                }
            }
        }
    }

    override suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return AppResult.Success(emptyList())
        val encoded = UrlEncoder.encodeUrlComponent(trimmed)
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/search/suggest/web?s=$encoded",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云联想请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    SearchDiscoveryParser.parseWySuggestions(response.data.body, query = trimmed)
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
        val formBody = "s=$encoded&type=1000&offset=$offset&limit=$limit&total=true"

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
                            message = "网易云歌单搜索请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    WyDiscoverParser.parseSearchSongLists(response.data.body, page = page, limit = limit)
                }
            }
        }
    }

    override suspend fun getLyric(track: Track): AppResult<LyricData> {
        val id = UrlEncoder.encodeUrlComponent(track.songMid)
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/song/lyric?id=$id&lv=1&kv=1&tv=-1&yv=1&rv=1",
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

    override suspend fun getCover(track: Track): AppResult<String> {
        val songId = track.songMid.trim().toLongOrNull()
            ?: return AppResult.Failure(AppError.ParseError("网易云歌曲 ID 格式无效"))
        val ids = UrlEncoder.encodeUrlComponent(
            buildJsonArray { addJsonObject { put("id", songId) } }.toString()
        )
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/v3/song/detail?c=$ids",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云封面请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    WyResponseParser.parseCoverResponse(response.data.body)
                }
            }
        }
    }

    override fun getSongListSorts(): List<SongListSortOption> = listOf(
        SongListSortOption(id = "hot", name = "最热")
    )

    override fun getSongListTags(): SongListTags = SongListTags(
        hotTags = listOf("华语", "流行", "说唱", "民谣", "电子", "轻音乐", "ACG").map { SongListTag(it, it) },
        groups = listOf(
            SongListTagGroup("语种", listOf("华语", "欧美", "日语", "韩语", "粤语").map { SongListTag(it, it) }),
            SongListTagGroup("风格", listOf("流行", "摇滚", "民谣", "电子", "说唱", "轻音乐", "古风").map { SongListTag(it, it) }),
            SongListTagGroup("场景", listOf("清晨", "夜晚", "学习", "工作", "运动", "驾车").map { SongListTag(it, it) })
        )
    )

    override suspend fun getSongLists(
        sort: SongListSort,
        page: Int,
        limit: Int,
        sortId: String?,
        tagId: String?
    ): AppResult<SongListPage> {
        val order = when (sortId) {
            "new" -> "new"
            "hot" -> "hot"
            else -> if (sort == SongListSort.NEW) "new" else "hot"
        }
        val cat = UrlEncoder.encodeUrlComponent(tagId?.takeIf { it.isNotBlank() } ?: "全部")
        val offset = ((page - 1).coerceAtLeast(0)) * limit
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/playlist/list?cat=$cat&order=$order&offset=$offset&limit=$limit&total=true",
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
        val trimmedId = listId.trim()
        if (trimmedId.isEmpty()) {
            return AppResult.Failure(AppError.ParseError("网易云歌单 ID 不能为空"))
        }
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, MAX_DETAIL_PAGE_LIMIT)
        val id = UrlEncoder.encodeUrlComponent(trimmedId)
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/v6/playlist/detail?id=$id&n=1000&s=0",
            method = "GET",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        val response = when (val result = httpClient.execute(request)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.data
        }
        if (response.statusCode !in 200..299) {
            return AppResult.Failure(
                AppError.Network("网易云歌单详情请求失败 (HTTP ${response.statusCode})", response.statusCode)
            )
        }
        val parsed = when (val detailResult = WyDiscoverParser.parsePlaylistDetail(response.body, listId = trimmedId)) {
            is AppResult.Failure -> return detailResult
            is AppResult.Success -> detailResult.data
        }

        val totalIds = parsed.ids.size
        val startIndexLong = (safePage - 1L) * safeLimit
        if (startIndexLong >= totalIds) {
            return AppResult.Success(
                SongListDetail(
                    info = parsed.info.copy(trackCount = parsed.info.trackCount.coerceAtLeast(totalIds)),
                    tracks = emptyList(),
                    total = totalIds,
                    page = safePage,
                    pageSize = safeLimit,
                    hasMore = false
                )
            )
        }
        val startIndex = startIndexLong.toInt()
        val endIndex = minOf(startIndexLong + safeLimit, totalIds.toLong()).toInt()
        val pageIds = parsed.ids.subList(startIndex, endIndex)
        val hasMore = endIndex < totalIds

        val tracksById = parsed.tracks.associateBy { it.songMid }.toMutableMap()
        val missingIds = pageIds.filterNot(tracksById::containsKey).distinct()
        if (missingIds.isNotEmpty()) {
            when (val fetched = fetchTrackDetailsByIds(missingIds, "网易云歌单曲目请求失败")) {
                is AppResult.Failure -> return fetched
                is AppResult.Success -> tracksById.putAll(fetched.data)
            }
        }

        val tracks = pageIds.mapNotNull(tracksById::get)
        if (pageIds.isNotEmpty() && tracks.isEmpty()) {
            return AppResult.Failure(AppError.ParseError("网易云歌单曲目补全失败"))
        }
        val total = totalIds.coerceAtLeast(tracks.size)
        return AppResult.Success(
            SongListDetail(
                info = parsed.info.copy(trackCount = parsed.info.trackCount.coerceAtLeast(total)),
                tracks = tracks,
                total = total,
                page = safePage,
                pageSize = safeLimit,
                hasMore = hasMore
            )
        )
    }

    override fun getLeaderboards(): List<LeaderboardItem> = LxLeaderboardCatalog.netease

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
                    completeLeaderboard(response.data.body, page, limit)
                }
            }
        }
    }

    private suspend fun completeLeaderboard(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        val board = when (val parsed = WyDiscoverParser.parseLeaderboard(rawJson)) {
            is AppResult.Failure -> return parsed
            is AppResult.Success -> parsed.data
        }
        val tracksById = board.tracks.associateBy { it.songMid }.toMutableMap()
        // 部分榜单只内嵌前十首的详情，剩余曲目按榜单 ID 和顺序补齐。
        val missingIds = board.ids.filterNot(tracksById::containsKey).distinct()
        if (missingIds.isNotEmpty()) {
            when (val fetched = fetchTrackDetailsByIds(missingIds, "网易云榜单曲目请求失败")) {
                is AppResult.Failure -> return fetched
                is AppResult.Success -> tracksById.putAll(fetched.data)
            }
        }
        val tracks = board.ids.mapNotNull(tracksById::get)
        if (board.ids.isNotEmpty() && tracks.isEmpty()) return AppResult.Failure(AppError.ParseError("榜单曲目补全失败"))
        return AppResult.Success(SearchResult(tracks, tracks.size, page, limit, hasMore = false))
    }

    private suspend fun fetchTrackDetailsByIds(
        missingIds: List<String>,
        errorPrefix: String
    ): AppResult<Map<String, Track>> {
        val result = mutableMapOf<String, Track>()
        for (batch in missingIds.distinct().chunked(SONG_DETAIL_BATCH_SIZE)) {
            val ids = batch.joinToString(",", prefix = "[", postfix = "]") { """{"id":$it}""" }
            val query = UrlEncoder.encodeUrlComponent(ids)
            val request = HttpRequestSpec(
                url = "https://music.163.com/api/v3/song/detail?c=$query",
                headers = mapOf("Referer" to "https://music.163.com/")
            )
            val response = when (val res = httpClient.execute(request)) {
                is AppResult.Failure -> return res
                is AppResult.Success -> res.data
            }
            if (response.statusCode !in 200..299) {
                return AppResult.Failure(
                    AppError.Network("$errorPrefix (HTTP ${response.statusCode})", response.statusCode)
                )
            }
            when (val details = WyDiscoverParser.parseLeaderboardTrackDetails(response.body)) {
                is AppResult.Failure -> return details
                is AppResult.Success -> details.data.forEach { result[it.songMid] = it }
            }
        }
        return AppResult.Success(result)
    }

    override suspend fun getArtistDetail(
        artistId: String,
        artistName: String
    ): AppResult<ArtistDetail> {
        val safeId = artistId.trim().takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            ?: return AppResult.Failure(AppError.UnsupportedAction("网易云歌手 ID 无效"))
        return coroutineScope {
            val detailDeferred = async {
                httpClient.execute(
                    HttpRequestSpec(
                        url = "https://music.163.com/api/v1/artist/$safeId",
                        headers = mapOf("Referer" to "https://music.163.com/")
                    )
                )
            }
            val albumsDeferred = async {
                httpClient.execute(
                    HttpRequestSpec(
                        url = "https://music.163.com/api/artist/albums/$safeId?offset=0&limit=30",
                        headers = mapOf("Referer" to "https://music.163.com/")
                    )
                )
            }
            val detailResp = when (val res = detailDeferred.await()) {
                is AppResult.Failure -> {
                    albumsDeferred.cancel()
                    return@coroutineScope res
                }
                is AppResult.Success -> res.data
            }
            if (detailResp.statusCode !in 200..299) {
                albumsDeferred.cancel()
                return@coroutineScope AppResult.Failure(
                    AppError.Network("网易云歌手请求失败 (HTTP ${detailResp.statusCode})", detailResp.statusCode)
                )
            }
            val parsed = WyResponseParser.parseArtistDetailResponse(detailResp.body, safeId, artistName)
            if (parsed !is AppResult.Success) {
                albumsDeferred.cancel()
                return@coroutineScope parsed
            }
            val albumsResp = (albumsDeferred.await() as? AppResult.Success)?.data
                ?.takeIf { it.statusCode in 200..299 }
            val albums = albumsResp?.let { WyResponseParser.parseArtistAlbumsResponse(it.body) }.orEmpty()
            AppResult.Success(
                parsed.data.copy(
                    albums = albums,
                    albumCount = maxOf(parsed.data.albumCount, albums.size)
                )
            )
        }
    }

    override suspend fun getAlbumDetail(
        albumId: String,
        albumName: String,
        artistName: String
    ): AppResult<AlbumDetail> {
        val safeId = albumId.trim().takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
            ?: return AppResult.Failure(AppError.UnsupportedAction("网易云专辑 ID 无效"))
        val request = HttpRequestSpec(
            url = "https://music.163.com/api/v1/album/$safeId",
            headers = mapOf("Referer" to "https://music.163.com/")
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network("网易云专辑请求失败 (HTTP ${response.data.statusCode})", response.data.statusCode)
                    )
                } else {
                    WyResponseParser.parseAlbumDetailResponse(response.data.body, safeId, albumName, artistName)
                }
            }
        }
    }

    private companion object {
        const val SONG_DETAIL_BATCH_SIZE = 50
        const val MAX_DETAIL_PAGE_LIMIT = 1000
    }
}
