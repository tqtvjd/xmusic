package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.source.MetadataNormalizer
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 酷我音乐歌单广场、歌单详情与排行榜响应解析器。
 */
internal object KwDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = (root["TOTAL"] ?: root["total"])?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val listArr = (root["abslist"] ?: root["list"])?.jsonArray.orEmpty()

            val items = listArr.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = (obj["playlistid"] ?: obj["id"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val name = UrlEncoder.decodeHtmlEntities(
                    obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim()
                if (name.isEmpty()) return@mapNotNull null

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = (obj["pic"] ?: obj["img"])?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                    author = UrlEncoder.decodeHtmlEntities(
                        (obj["nickname"] ?: obj["uname"])?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).trim(),
                    playCount = (obj["playcnt"] ?: obj["listencnt"])?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = (obj["songnum"] ?: obj["total"])?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = UrlEncoder.decodeHtmlEntities(
                        (obj["info"] ?: obj["desc"])?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).trim(),
                    platform = MusicPlatform.KW
                )
            }

            val rawCount = listArr.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = rawCount > 0 && page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "酷我歌单搜索结果异常"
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
            AppResult.Failure(AppError.ParseError("酷我歌单搜索响应解析失败", e))
        }
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dataObj = root["data"]?.jsonObject ?: root
            val total = dataObj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val listArr = dataObj["data"]?.jsonArray ?: dataObj["list"]?.jsonArray
                ?: return AppResult.Failure(AppError.ParseError("歌单列表字段缺失"))

            val items = listArr.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = UrlEncoder.decodeHtmlEntities(
                    obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim()
                if (name.isEmpty()) return@mapNotNull null

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj["img"]?.jsonPrimitive?.contentOrNull?.trim(),
                    author = UrlEncoder.decodeHtmlEntities(
                        obj["uname"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).trim(),
                    playCount = obj["listencnt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = UrlEncoder.decodeHtmlEntities(
                        obj["desc"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).trim(),
                    platform = MusicPlatform.KW
                )
            }

            val rawCount = listArr.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "酷我歌单列表异常"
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
            AppResult.Failure(AppError.ParseError("酷我歌单列表解析失败", e))
        }
    }

    fun parseSongListDetail(
        rawJson: String,
        listId: String,
        page: Int,
        limit: Int
    ): AppResult<SongListDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = root["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val info = SongListItem(
                id = root["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { listId },
                name = UrlEncoder.decodeHtmlEntities(
                    root["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim().ifEmpty { "酷我歌单" },
                coverUrl = root["pic"]?.jsonPrimitive?.contentOrNull?.trim(),
                author = UrlEncoder.decodeHtmlEntities(
                    root["uname"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim(),
                playCount = root["playnum"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                trackCount = total,
                description = UrlEncoder.decodeHtmlEntities(
                    root["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim(),
                platform = MusicPlatform.KW
            )

            val musicList = root["musiclist"]?.jsonArray.orEmpty()
            val tracks = musicList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                parseKwTrack(obj, durationField = "duration")
            }
            if (musicList.isNotEmpty() && tracks.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("酷我歌单详情曲目异常"))
            }

            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = total.coerceAtLeast(musicList.size),
                    page = page,
                    pageSize = limit,
                    hasMore = page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我歌单详情解析失败", e))
        }
    }

    fun parseLeaderboardTracks(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = root["num"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val musicList = root["musiclist"]?.jsonArray
                ?: return AppResult.Failure(AppError.ParseError("榜单曲目列表字段缺失"))
            val tracks = musicList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                // 榜单的 duration 是榜单统计值，缺少歌曲时长时也不能回退到它。
                parseKwTrack(obj, durationField = "song_duration")
            }
            val rawCount = musicList.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "酷我排行榜曲目异常"
            ) {
                SearchResult(
                    tracks = tracks,
                    total = resolvedTotal,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我排行榜解析失败", e))
        }
    }

    private fun parseKwTrack(obj: JsonObject, durationField: String): Track? {
        val rawId = obj["id"]?.jsonPrimitive?.contentOrNull
            ?: obj["musicrid"]?.jsonPrimitive?.contentOrNull
            ?: return null
        val songMid = rawId.removePrefix("MUSIC_").trim()
        if (songMid.isEmpty()) return null

        val name = UrlEncoder.decodeHtmlEntities(
            obj["name"]?.jsonPrimitive?.contentOrNull
                ?: obj["songName"]?.jsonPrimitive?.contentOrNull
                ?: return null
        ).trim()

        val rawArtist = obj["artist"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val artistRefs = KwResponseParser.parseArtistRefs(rawArtist, obj)
        val artist = artistRefs.joinToString(" / ") { it.name }

        val album = UrlEncoder.decodeHtmlEntities(
            obj["album"]?.jsonPrimitive?.contentOrNull.orEmpty()
        ).trim()
        val durationSec = (obj[durationField] as? JsonPrimitive)?.contentOrNull?.trim()
            ?.toLongOrNull() ?: 0L

        return Track(
            id = "kw_$songMid",
            songMid = songMid,
            name = name,
            artist = artist,
            artistRefs = artistRefs,
            album = album,
            durationMs = MetadataNormalizer.secondsToMillis(durationSec),
            coverUrl = KwResponseParser.resolveCoverUrl(obj),
            platform = MusicPlatform.KW,
            availableQualities = KwResponseParser.parseQualities(obj),
            extra = KwResponseParser.parseExtra(obj)
        )
    }
}
