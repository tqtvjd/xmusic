package com.xmusic.core.source.kw

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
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

            val rawCount = absList.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "酷我搜索结果异常"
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
        val artistRefs = parseArtistRefs(rawArtist, obj)
        val artist = artistRefs.joinToString(" / ") { it.name }

        val album = UrlEncoder.decodeHtmlEntities(
            obj["ALBUM"]?.jsonPrimitive?.contentOrNull.orEmpty()
        ).trim()

        val durationSec = obj["DURATION"]?.jsonPrimitive?.contentOrNull?.trim()?.toLongOrNull() ?: 0L
        val coverUrl = resolveCoverUrl(obj)
        val qualities = parseQualities(obj)
        val extra = parseExtra(obj)
        return Track(
            id = "kw_$songMid",
            songMid = songMid,
            name = name,
            artist = artist,
            artistRefs = artistRefs,
            album = album,
            durationMs = MetadataNormalizer.secondsToMillis(durationSec),
            coverUrl = coverUrl,
            platform = MusicPlatform.KW,
            availableQualities = qualities,
            extra = extra
        )
    }

    internal fun resolveCoverUrl(obj: JsonObject): String? {
        obj.text("albumpic")?.let { return it }
        obj.text("web_albumpic_short")?.let {
            return if (it.startsWith("http")) it else "$KUWO_COVER_PREFIX$it"
        }
        return obj.text("musicPic") ?: obj.text("pic") ?: obj.text("hts_MVPIC")
    }

    private fun JsonObject.text(key: String) =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    internal fun parseArtistRefs(rawArtist: String, obj: JsonObject): List<ArtistRef> {
        val names = UrlEncoder.decodeHtmlEntities(rawArtist)
            .split("&")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (names.isEmpty()) return emptyList()
        val allIds = obj.text("allartistid")?.split('&')?.map { it.trim().ifEmpty { null } }
        val singleId = (obj.text("ARTISTID") ?: obj.text("artistid"))?.trim()?.ifEmpty { null }
        return names.mapIndexed { index, name ->
            val id = when {
                allIds != null -> allIds.getOrNull(index)
                index == 0 -> singleId
                else -> null
            }
            ArtistRef(id = id, name = name)
        }
    }

    internal fun parseExtra(obj: JsonObject): Map<String, String> = buildMap {
        val ids = obj.text("allartistid") ?: obj.text("ARTISTID") ?: obj.text("artistid")
        // 仅有主唱 ID 时保留单项，不把它分配给其余合唱歌手。
        ids?.replace('&', ',')?.let { put(TrackMetadataKeys.ARTIST_IDS, it) }
        (obj.text("ALBUMID") ?: obj.text("albumid"))?.let { put(TrackMetadataKeys.ALBUM_ID, it) }
    }

    internal fun parseQualities(obj: JsonObject): List<AudioQuality> {
        val info = (obj.text("N_MINFO") ?: obj.text("n_minfo")).orEmpty().lowercase()
        val formats = (obj.text("formats") ?: obj.text("FORMAT")).orEmpty()
            .split('|').map { it.trim().uppercase() }.toSet()
        return buildList {
            if ("MP3128" in formats || "bitrate:128" in info) add(AudioQuality.STANDARD_128K)
            if ("MP3H" in formats || "bitrate:320" in info) add(AudioQuality.HIGH_320K)
            if ("ALFLAC" in formats || "format:flac" in info || "bitrate:2000" in info) add(AudioQuality.FLAC)
        }
    }
}
