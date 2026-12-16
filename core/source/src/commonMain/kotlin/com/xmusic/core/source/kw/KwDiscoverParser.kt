package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 酷我音乐歌单广场、歌单详情与排行榜响应解析器。
 */
internal object KwDiscoverParser {

    private const val KUWO_COVER_PREFIX = "https://img2.kuwo.cn/star/albumcover/"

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

            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = limit,
                    hasMore = items.isNotEmpty() && page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我歌单搜索响应解析失败", e))
        }
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dataObj = root["data"]?.jsonObject ?: root
            val total = dataObj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val listArr = dataObj["data"]?.jsonArray ?: dataObj["list"]?.jsonArray.orEmpty()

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

            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total,
                    page = page,
                    pageSize = limit,
                    hasMore = page * limit < total
                )
            )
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
                parseKwTrack(obj)
            }

            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = total.coerceAtLeast(tracks.size),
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
            val musicList = root["musiclist"]?.jsonArray.orEmpty()
            val tracks = musicList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                parseKwTrack(obj)
            }
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = total.coerceAtLeast(tracks.size),
                    page = page,
                    pageSize = limit,
                    hasMore = page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我排行榜解析失败", e))
        }
    }

    private fun parseKwTrack(obj: JsonObject): Track? {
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
        val artist = UrlEncoder.decodeHtmlEntities(rawArtist)
            .split("&")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val album = UrlEncoder.decodeHtmlEntities(
            obj["album"]?.jsonPrimitive?.contentOrNull.orEmpty()
        ).trim()
        val durationSec = obj["duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

        val shortPic = obj["web_albumpic_short"]?.jsonPrimitive?.contentOrNull?.trim()
        val coverUrl = obj["hts_MVPIC"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj["pic"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: shortPic?.takeIf { it.isNotEmpty() }?.let {
                if (it.startsWith("http")) it else "$KUWO_COVER_PREFIX$it"
            }

        val nMinfo = obj["N_MINFO"]?.jsonPrimitive?.contentOrNull
            ?: obj["n_minfo"]?.jsonPrimitive?.contentOrNull
            ?: ""
        val qualities = parseQualities(nMinfo)

        return Track(
            id = "kw_$songMid",
            songMid = songMid,
            name = name,
            artist = artist,
            album = album,
            durationMs = durationSec * 1000L,
            coverUrl = coverUrl,
            platform = MusicPlatform.KW,
            availableQualities = qualities
        )
    }

    private fun parseQualities(nMinfo: String): List<AudioQuality> {
        if (nMinfo.isBlank()) return listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K)
        val list = mutableListOf<AudioQuality>()
        if (nMinfo.contains("bitrate:128", ignoreCase = true)) list.add(AudioQuality.STANDARD_128K)
        if (nMinfo.contains("bitrate:320", ignoreCase = true)) list.add(AudioQuality.HIGH_320K)
        if (nMinfo.contains("format:flac", ignoreCase = true) ||
            nMinfo.contains("bitrate:2000", ignoreCase = true)
        ) {
            list.add(AudioQuality.FLAC)
        }
        return list
    }
}
