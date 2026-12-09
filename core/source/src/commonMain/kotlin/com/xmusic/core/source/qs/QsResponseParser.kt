package com.xmusic.core.source.qs

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 汽水音乐（qs）公开搜索、歌词、歌单与榜单响应解析器。
 */
internal object QsResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val resultGroups = root["result_groups"]?.jsonArray.orEmpty()
            val trackItems = resultGroups
                .asSequence()
                .mapNotNull { it as? JsonObject }
                .flatMap { it["data"]?.jsonArray.orEmpty().asSequence() }
                .mapNotNull { it as? JsonObject }
                .mapNotNull { wrapper ->
                    val entity = (wrapper["entity"] as? JsonObject) ?: wrapper
                    val trackObj = (entity["track"] as? JsonObject) ?: entity
                    parseTrack(trackObj)
                }
                .toList()

            val directTracks = if (trackItems.isEmpty()) {
                (root["tracks"] ?: (root["data"] as? JsonObject)?.get("tracks"))
                    ?.jsonArray.orEmpty()
                    .mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
            } else {
                trackItems
            }

            val hasMore = (root["has_more"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull())
                ?: (directTracks.size >= limit)
            AppResult.Success(
                SearchResult(
                    tracks = directTracks,
                    total = directTracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("汽水音乐搜索响应解析失败", e))
        }
    }

    fun parseLyricResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val lyricObj = (root["lyric"] as? JsonObject) ?: root
            val rawLrc = (lyricObj["content"] ?: lyricObj["lrc"] ?: root["lyric"])
                ?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawTrans = lyricObj["translation"]?.jsonPrimitive?.contentOrNull
            AppResult.Success(LrcParser.parse(rawLrc = rawLrc, rawTranslationLrc = rawTrans))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("汽水音乐歌词响应解析失败", e))
        }
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val playlists = (root["playlists"] ?: (root["data"] as? JsonObject)?.get("playlists"))
                ?.jsonArray.orEmpty()
            val items = playlists.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = (obj["title"] ?: obj["name"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val coverObj = obj["url_cover"] as? JsonObject
                val coverUrl = coverObj?.get("urls")?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
                    ?: obj["cover_url"]?.jsonPrimitive?.contentOrNull
                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = coverUrl?.trim()?.ifBlank { null },
                    author = (obj["owner"] as? JsonObject)?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = obj["stats"]?.let { (it as? JsonObject)?.get("count_played") }
                        ?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["count_tracks"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.QS
                )
            }
            AppResult.Success(
                SongListPage(
                    items = items,
                    total = items.size,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("汽水音乐歌单解析失败", e))
        }
    }

    fun parseSongListDetail(rawJson: String, listId: String): AppResult<SongListDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val plObj = (root["playlist"] as? JsonObject) ?: root
            val tracks = (root["tracks"] ?: plObj["tracks"])?.jsonArray.orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
            val info = SongListItem(
                id = plObj["id"]?.jsonPrimitive?.contentOrNull ?: listId,
                name = (plObj["title"] ?: plObj["name"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                coverUrl = plObj["cover_url"]?.jsonPrimitive?.contentOrNull?.trim(),
                author = (plObj["owner"] as? JsonObject)?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                playCount = 0L,
                trackCount = tracks.size,
                description = plObj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                platform = MusicPlatform.QS
            )
            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = tracks.size,
                    page = 1,
                    pageSize = tracks.size.coerceAtLeast(1),
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("汽水音乐歌单详情解析失败", e))
        }
    }

    fun parseLeaderboardTracks(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val tracksArr = (root["tracks"] ?: (root["chart"] as? JsonObject)?.get("tracks"))
                ?.jsonArray.orEmpty()
            val tracks = tracksArr.mapNotNull { (it as? JsonObject)?.let(::parseTrack) }
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = tracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("汽水音乐榜单解析失败", e))
        }
    }

    private fun parseTrack(obj: JsonObject): Track? {
        val songMid = (obj["id"] ?: obj["track_id"])?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        if (songMid.isEmpty()) return null
        val name = (obj["name"] ?: obj["title"])?.jsonPrimitive?.contentOrNull?.trim() ?: return null

        val artists = obj["artists"]?.jsonArray.orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val albumObj = obj["album"] as? JsonObject
        val albumName = albumObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = (albumObj?.get("url_cover") as? JsonObject)
            ?.get("urls")?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull?.trim()
            ?: albumObj?.get("cover_url")?.jsonPrimitive?.contentOrNull?.trim()
        val durationMs = obj["duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

        return Track(
            id = "qs_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            album = albumName,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.QS,
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC)
        )
    }
}
