package com.xmusic.core.source.mg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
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
 * 咪咕音乐（mg）搜索与歌词响应解析器。
 */
internal object MgResponseParser {

    private const val MIGU_IMAGE_HOST = "https://d.musicapp.migu.cn"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = root["pgt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val musics = root["musics"]?.jsonArray.orEmpty()
            val tracks = musics.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseSearchTrack)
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
            AppResult.Failure(AppError.ParseError("咪咕搜索响应解析失败", e))
        }
    }

    fun parseLyricResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val rawLrc = root["lyric"]?.jsonPrimitive?.contentOrNull.orEmpty()
            AppResult.Success(LrcParser.parse(rawLrc = rawLrc))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕歌词响应解析失败", e))
        }
    }

    fun parseCoverResponse(rawJson: String): AppResult<String> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val resource = root["resource"]?.jsonArray?.firstOrNull() as? JsonObject
            val raw = (resource?.get("img3") ?: resource?.get("img2") ?: resource?.get("img1"))
                ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (raw.isEmpty()) {
                AppResult.Failure(AppError.ParseError("咪咕封面响应缺少图片地址"))
            } else {
                AppResult.Success(if (raw.startsWith("http")) raw else "$MIGU_IMAGE_HOST$raw")
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕封面响应解析失败", e))
        }
    }

    private fun parseSearchTrack(obj: JsonObject): Track? {
        val copyrightId = obj["copyrightId"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (copyrightId.isEmpty()) return null

        val name = (obj["songName"] ?: obj["title"])?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        val artist = (obj["singerName"] ?: obj["artist"])?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace(",", " / ")
            .orEmpty()
        val albumName = obj["albumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = (obj["cover"] ?: obj["img3"] ?: obj["img2"] ?: obj["img1"])
            ?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { if (it.startsWith("http")) it else "$MIGU_IMAGE_HOST$it" }

        val qualities = buildList {
            add(AudioQuality.STANDARD_128K)
            if (!obj["mp3"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()) {
                add(AudioQuality.HIGH_320K)
            }
            if (obj["hasSQqq"]?.jsonPrimitive?.contentOrNull == "1" ||
                obj["has24Bitqq"]?.jsonPrimitive?.contentOrNull == "1"
            ) {
                add(AudioQuality.FLAC)
            }
            if (obj["has24Bitqq"]?.jsonPrimitive?.contentOrNull == "1") {
                add(AudioQuality.FLAC_24BIT)
            }
        }.distinct()

        val extra = buildMap {
            obj["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("songId", it)
            }
            obj["lyrics"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("lyricUrl", it)
            }
        }

        return Track(
            id = "mg_$copyrightId",
            songMid = copyrightId,
            name = name,
            artist = artist,
            album = albumName,
            durationMs = 0L,
            coverUrl = coverUrl,
            platform = MusicPlatform.MG,
            availableQualities = qualities,
            extra = extra
        )
    }
}
