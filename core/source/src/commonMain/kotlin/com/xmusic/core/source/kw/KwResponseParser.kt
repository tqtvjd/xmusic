package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.source.SearchResult
import com.xmusic.core.source.UrlEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 酷我音乐公开搜索与歌词响应解析器。
 */
internal object KwResponseParser {

    private const val KUWO_COVER_PREFIX = "https://img2.kuwo.cn/star/albumcover/"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val total = root["TOTAL"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val absList = root["abslist"]?.jsonArray.orEmpty()

            val tracks = absList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                parseTrack(obj)
            }

            val hasMore = page * limit < total
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = total,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我搜索响应解析失败", e))
        }
    }

    fun parseLyricResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val status = root["status"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            if (status != null && status != 200) {
                return AppResult.Failure(
                    AppError.Network("酷我歌词接口返回错误（$status）: ${root["msg"]?.jsonPrimitive?.contentOrNull.orEmpty()}")
                )
            }
            val dataObj = root["data"] as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("酷我歌词响应缺少数据"))
            val lrcList = dataObj["lrclist"]?.jsonArray.orEmpty()

            val lines = lrcList.mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val text = item["lineLyric"]?.jsonPrimitive?.contentOrNull
                    ?.let { UrlEncoder.decodeHtmlEntities(it).trim() }
                    .orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val seconds = item["time"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                val timeMs = (seconds * 1000.0).toLong().coerceAtLeast(0L)
                LyricLine(timeMs = timeMs, text = text)
            }.sortedBy { it.timeMs }

            val rawLrc = lines.joinToString("\n") { line ->
                val totalSec = line.timeMs / 1000L
                val min = (totalSec / 60L).toString().padStart(2, '0')
                val sec = (totalSec % 60L).toString().padStart(2, '0')
                val ms = ((line.timeMs % 1000L) / 10L).toString().padStart(2, '0')
                "[$min:$sec.$ms]${line.text}"
            }

            AppResult.Success(LyricData(rawLrc = rawLrc, lines = lines))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我歌词响应解析失败", e))
        }
    }

    fun parseTrackDetail(body: String, mid: String): Track? = runCatching {
        val data = json.parseToJsonElement(body).jsonObject["data"] as? JsonObject ?: return null
        val item = (data["musicInfo"] ?: data["musicinfo"]) as? JsonObject ?: return null
        fun field(name: String) = item[name]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (field("rid").ifBlank { field("musicrid") }.removePrefix("MUSIC_") != mid || field("name").isBlank()) return null
        Track("kw_$mid", mid, field("name"), field("artist"), field("album"), platform = MusicPlatform.KW,
            coverUrl = field("pic").takeIf { it.isNotBlank() })
    }.getOrNull()

    private fun parseTrack(obj: JsonObject): Track? {
        val rawMid = obj["MUSICRID"]?.jsonPrimitive?.contentOrNull ?: return null
        val songMid = rawMid.removePrefix("MUSIC_").trim()
        if (songMid.isEmpty()) return null

        val rawName = obj["SONGNAME"]?.jsonPrimitive?.contentOrNull
            ?: obj["NAME"]?.jsonPrimitive?.contentOrNull
            ?: return null
        val name = UrlEncoder.decodeHtmlEntities(rawName).trim()

        val rawArtist = obj["ARTIST"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val artist = UrlEncoder.decodeHtmlEntities(rawArtist)
            .split("&")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val album = UrlEncoder.decodeHtmlEntities(
            obj["ALBUM"]?.jsonPrimitive?.contentOrNull.orEmpty()
        ).trim()

        val durationSec = obj["DURATION"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val coverUrl = resolveCoverUrl(obj)
        val qualities = parseQualities(obj["N_MINFO"]?.jsonPrimitive?.contentOrNull.orEmpty())
        val extra = buildMap {
            obj["ARTISTID"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put(TrackMetadataKeys.ARTIST_IDS, it)
            }
            obj["ALBUMID"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put(TrackMetadataKeys.ALBUM_ID, it)
            }
        }

        return Track(
            id = "kw_$songMid",
            songMid = songMid,
            name = name,
            artist = artist,
            album = album,
            durationMs = durationSec * 1000L,
            coverUrl = coverUrl,
            platform = MusicPlatform.KW,
            availableQualities = qualities,
            extra = extra
        )
    }

    private fun resolveCoverUrl(obj: JsonObject): String? {
        val htsPic = obj["hts_MVPIC"]?.jsonPrimitive?.contentOrNull?.trim()
        if (!htsPic.isNullOrEmpty()) return htsPic

        val shortPic = obj["web_albumpic_short"]?.jsonPrimitive?.contentOrNull?.trim()
        if (!shortPic.isNullOrEmpty()) {
            return if (shortPic.startsWith("http")) shortPic else "$KUWO_COVER_PREFIX$shortPic"
        }
        return null
    }

    private fun parseQualities(nMinfo: String): List<AudioQuality> {
        if (nMinfo.isBlank()) return emptyList()
        val list = mutableListOf<AudioQuality>()
        if (nMinfo.contains("bitrate:128", ignoreCase = true)) {
            list.add(AudioQuality.STANDARD_128K)
        }
        if (nMinfo.contains("bitrate:320", ignoreCase = true)) {
            list.add(AudioQuality.HIGH_320K)
        }
        if (nMinfo.contains("format:flac", ignoreCase = true) ||
            nMinfo.contains("bitrate:2000", ignoreCase = true)
        ) {
            list.add(AudioQuality.FLAC)
        }
        return list
    }
}
