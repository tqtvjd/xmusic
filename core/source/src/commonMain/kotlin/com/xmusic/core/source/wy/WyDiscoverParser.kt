package com.xmusic.core.source.wy

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.source.MetadataNormalizer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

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
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌单列表响应格式无效"))
            checkWyCode(root, "网易云歌单列表")?.let { return AppResult.Failure(it) }
            val total = root.str("total")?.toIntOrNull() ?: 0
            val playlists = (root["playlists"] as? JsonArray).orEmpty()

            val items = playlists.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val creatorObj = obj["creator"] as? JsonObject

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj.str("coverImgUrl")?.ifBlank { null },
                    author = creatorObj?.str("nickname").orEmpty(),
                    playCount = obj.str("playCount")?.toLongOrNull() ?: 0L,
                    trackCount = obj.str("trackCount")?.toIntOrNull() ?: 0,
                    description = obj.str("description").orEmpty(),
                    platform = MusicPlatform.WY
                )
            }

            val rawCount = playlists.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val moreFlag = root.str("more")?.toBooleanStrictOrNull()
            val hasMore = moreFlag ?: (page * limit < resolvedTotal)
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "网易云歌单列表异常"
            ) {
                SongListPage(
                    items = items,
                    total = resolvedTotal,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单列表解析失败", e))
        }
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌单搜索响应格式无效"))
            checkWyCode(root, "网易云歌单搜索")?.let { return AppResult.Failure(it) }
            val result = root["result"] as? JsonObject
                ?: return AppResult.Success(
                    SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val total = result.str("playlistCount")?.toIntOrNull() ?: 0
            val playlists = (result["playlists"] as? JsonArray).orEmpty()

            val items = playlists.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj.str("id") ?: return@mapNotNull null
                val name = obj.str("name") ?: return@mapNotNull null
                val creatorObj = obj["creator"] as? JsonObject

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj.str("coverImgUrl")?.ifBlank { null },
                    author = creatorObj?.str("nickname").orEmpty(),
                    playCount = obj.str("playCount")?.toLongOrNull() ?: 0L,
                    trackCount = obj.str("trackCount")?.toIntOrNull() ?: 0,
                    description = obj.str("description").orEmpty(),
                    platform = MusicPlatform.WY
                )
            }

            val rawCount = playlists.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = result.str("hasMore")?.toBooleanStrictOrNull()
                ?: (rawCount > 0 && page * limit < resolvedTotal)
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "网易云歌单搜索结果异常"
            ) {
                SongListPage(
                    items = items,
                    total = resolvedTotal,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单搜索响应解析失败", e))
        }
    }

    data class ParsedPlaylistDetail(
        val info: SongListItem,
        val ids: List<String>,
        val tracks: List<Track>
    )

    fun parsePlaylistDetail(
        rawJson: String,
        listId: String
    ): AppResult<ParsedPlaylistDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌单详情响应格式无效"))
            checkWyCode(root, "网易云歌单详情")?.let { return AppResult.Failure(it) }
            val playlist = root["playlist"] as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌单详情缺少 playlist 字段"))

            val creatorObj = playlist["creator"] as? JsonObject
            val rawTracks = playlist["tracks"] as? JsonArray
            val rawIds = playlist["trackIds"] as? JsonArray
            val tracks = parseTracks(rawTracks)
            val trackIds = extractPositiveIds(rawIds, fallback = tracks)

            val declaredTrackCount = playlist.str("trackCount")?.toIntOrNull()
            if (trackIds.isEmpty() && (!rawTracks.isNullOrEmpty() || !rawIds.isNullOrEmpty() || (declaredTrackCount ?: 0) > 0)) {
                return AppResult.Failure(AppError.ParseError("网易云歌单曲目标识无效"))
            }
            val rawTrackCount = declaredTrackCount ?: trackIds.size.coerceAtLeast(tracks.size)
            val trackCount = rawTrackCount.coerceAtLeast(trackIds.size)

            val info = SongListItem(
                id = playlist.str("id").orEmpty().ifEmpty { listId },
                name = playlist.str("name").orEmpty().ifEmpty { "网易云歌单" },
                coverUrl = playlist.str("coverImgUrl")?.ifBlank { null },
                author = creatorObj?.str("nickname").orEmpty(),
                playCount = playlist.str("playCount")?.toLongOrNull() ?: 0L,
                trackCount = trackCount,
                description = playlist.str("description").orEmpty(),
                platform = MusicPlatform.WY
            )

            AppResult.Success(
                ParsedPlaylistDetail(
                    info = info,
                    ids = trackIds,
                    tracks = tracks
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌单/榜单详情解析失败", e))
        }
    }

    data class LeaderboardTracks(val ids: List<String>, val tracks: List<Track>)

    fun parseLeaderboard(rawJson: String): AppResult<LeaderboardTracks> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云榜单响应格式无效"))
            checkWyCode(root, "网易云榜单")?.let { return AppResult.Failure(it) }
            val playlist = root["playlist"] as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云榜单响应缺少 playlist 字段"))
            val tracks = parseTracks(playlist["tracks"])
            val ids = extractPositiveIds(playlist["trackIds"], fallback = tracks)
            val rawTracks = playlist["tracks"] as? JsonArray
            val rawIds = playlist["trackIds"] as? JsonArray
            if (ids.isEmpty() && ((rawTracks == null && rawIds == null) ||
                    !rawTracks.isNullOrEmpty() || !rawIds.isNullOrEmpty() ||
                    (playlist.str("trackCount")?.toIntOrNull() ?: 0) > 0)
            ) {
                return AppResult.Failure(AppError.ParseError("榜单曲目标识无效"))
            }
            AppResult.Success(LeaderboardTracks(ids, tracks))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云榜单曲目解析失败", e))
        }
    }

    fun parseLeaderboardTrackDetails(rawJson: String): AppResult<List<Track>> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云曲目详情响应格式无效"))
            checkWyCode(root, "网易云曲目详情")?.let { return AppResult.Failure(it) }
            val songs = root["songs"] as? JsonArray
                ?: return AppResult.Failure(AppError.ParseError("网易云曲目详情响应缺少曲目列表"))
            val parsed = parseTracks(songs)
            if (songs.isNotEmpty() && parsed.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("网易云曲目详情无效"))
            }
            AppResult.Success(parsed)
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云曲目详情解析失败", e))
        }
    }

    private fun extractPositiveIds(raw: JsonElement?, fallback: List<Track>): List<String> =
        (raw as? JsonArray).orEmpty().mapNotNull { item ->
            (item as? JsonObject)?.str("id")?.takeIf(::isPositiveLongId)
        }.distinct().ifEmpty { fallback.map { it.songMid }.distinct() }

    private fun isPositiveLongId(id: String): Boolean =
        id.isNotEmpty() && id.all(Char::isDigit) && (id.toLongOrNull() ?: 0L) > 0L

    private fun checkWyCode(root: JsonObject, actionName: String): AppError.ParseError? {
        val code = root.str("code")?.toIntOrNull() ?: return null
        if (code == 200) return null
        val msg = root.str("msg") ?: root.str("message")
        val detail = if (!msg.isNullOrBlank()) "$actionName 请求异常 (code=$code: $msg)" else "$actionName 请求异常 (code=$code)"
        return AppError.ParseError(detail)
    }

    private fun parseTracks(raw: JsonElement?): List<Track> = (raw as? JsonArray).orEmpty().mapNotNull { item ->
        (item as? JsonObject)?.let(::parseWyTrack)
    }

    private fun parseWyTrack(obj: JsonObject): Track? {
        val songMid = obj.str("id") ?: return null
        if (songMid.isEmpty()) return null
        val name = obj.str("name") ?: return null

        val artistList = (obj["ar"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val validArtists = artistList.mapNotNull { artistObj ->
            val artistName = artistObj.str("name")?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val artistId = artistObj.str("id").orEmpty()
            artistName to artistId
        }
        val artists = validArtists.joinToString(" / ") { it.first }
        val artistIds = if (validArtists.any { it.second.isNotEmpty() }) {
            validArtists.joinToString(",") { it.second }
        } else {
            ""
        }

        val albumObj = obj["al"] as? JsonObject
        val albumName = albumObj?.str("name").orEmpty()
        val albumId = albumObj?.str("id").orEmpty()
        val coverUrl = albumObj?.str("picUrl")
        val durationMs = obj.str("dt")?.toLongOrNull() ?: 0L

        val qualities = buildList {
            if (isPresent(obj["l"])) add(AudioQuality.STANDARD_128K)
            if (isPresent(obj["h"])) add(AudioQuality.HIGH_320K)
            if (isPresent(obj["sq"])) add(AudioQuality.FLAC)
            if (isPresent(obj["hr"])) add(AudioQuality.FLAC_24BIT)
        }
        val extra = buildMap {
            if (artistIds.isNotEmpty()) put(TrackMetadataKeys.ARTIST_IDS, artistIds)
            if (albumId.isNotEmpty()) put(TrackMetadataKeys.ALBUM_ID, albumId)
        }

        return Track(
            id = "wy_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            artistRefs = validArtists.map { (name, id) -> ArtistRef(id.ifBlank { null }, name) },
            album = albumName,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.WY,
            availableQualities = qualities,
            extra = extra
        )
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()

    private fun isPresent(element: JsonElement?): Boolean = element != null && element !is JsonNull
}
