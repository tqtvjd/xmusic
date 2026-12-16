package com.xmusic.core.source.wy

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 网易云音乐歌单广场、歌单详情与排行榜响应解析器。
 */
internal object WyDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = root["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val playlists = root["playlists"]?.jsonArray.orEmpty()

            val items = playlists.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val creatorObj = obj["creator"] as? JsonObject

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj["coverImgUrl"]?.jsonPrimitive?.contentOrNull?.trim(),
                    author = creatorObj?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = obj["playCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["trackCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.WY
                )
            }

            val moreFlag = root["more"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
            val hasMore = moreFlag ?: (page * limit < total)
            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单列表解析失败", e))
        }
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val result = root["result"] as? JsonObject
                ?: return AppResult.Success(
                    SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val total = result["playlistCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val playlists = result["playlists"]?.jsonArray.orEmpty()

            val items = playlists.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val creatorObj = obj["creator"] as? JsonObject

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj["coverImgUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                    author = creatorObj?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = obj["playCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["trackCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.WY
                )
            }

            val hasMore = result["hasMore"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull()
                ?: (items.isNotEmpty() && page * limit < total)
            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单搜索响应解析失败", e))
        }
    }

    fun parsePlaylistDetail(
        rawJson: String,
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val playlist = root["playlist"]?.jsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌单详情缺少 playlist 字段"))

            val creatorObj = playlist["creator"] as? JsonObject
            val tracksArray = playlist["tracks"]?.jsonArray.orEmpty()
            val tracks = tracksArray.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                parseWyTrack(obj)
            }
            val trackCount = playlist["trackCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: tracks.size

            val info = SongListItem(
                id = playlist["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { listId },
                name = playlist["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "网易云歌单" },
                coverUrl = playlist["coverImgUrl"]?.jsonPrimitive?.contentOrNull?.trim(),
                author = creatorObj?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                playCount = playlist["playCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                trackCount = trackCount,
                description = playlist["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                platform = MusicPlatform.WY
            )

            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = tracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单/榜单详情解析失败", e))
        }
    }

    data class LeaderboardTracks(val ids: List<String>, val tracks: List<Track>)

    fun parseLeaderboard(rawJson: String): AppResult<LeaderboardTracks> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val playlist = root["playlist"] as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云榜单响应缺少 playlist 字段"))
            val tracks = parseTracks(playlist["tracks"])
            val ids = playlist["trackIds"]?.jsonArray.orEmpty().mapNotNull { item ->
                (item as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
                    ?.takeIf { id -> id.toLongOrNull() != null }
            }.ifEmpty { tracks.map { it.songMid } }
            AppResult.Success(LeaderboardTracks(ids, tracks))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云榜单曲目解析失败", e))
        }
    }

    fun parseLeaderboardTrackDetails(rawJson: String): AppResult<List<Track>> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val songs = root["songs"]
                ?: return AppResult.Failure(AppError.ParseError("网易云榜单详情响应缺少曲目列表"))
            AppResult.Success(parseTracks(songs))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云榜单详情解析失败", e))
        }
    }

    private fun parseTracks(raw: JsonElement?): List<Track> = raw?.jsonArray.orEmpty().mapNotNull { item ->
        (item as? JsonObject)?.let(::parseWyTrack)
    }

    private fun parseWyTrack(obj: JsonObject): Track? {
        val songMid = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        if (songMid.isEmpty()) return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null

        val artists = obj["ar"]?.jsonArray.orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val albumObj = obj["al"] as? JsonObject
        val albumName = albumObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = albumObj?.get("picUrl")?.jsonPrimitive?.contentOrNull?.trim()
        val durationMs = obj["dt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

        val qualities = buildList {
            if (isPresent(obj["l"])) add(AudioQuality.STANDARD_128K)
            if (isPresent(obj["h"])) add(AudioQuality.HIGH_320K)
            if (isPresent(obj["sq"])) add(AudioQuality.FLAC)
            if (isPresent(obj["hr"])) add(AudioQuality.FLAC_24BIT)
        }

        return Track(
            id = "wy_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            album = albumName,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.WY,
            availableQualities = qualities
        )
    }

    private fun isPresent(element: JsonElement?): Boolean = element != null && element !is JsonNull
}
