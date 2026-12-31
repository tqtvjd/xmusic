package com.xmusic.core.source.mg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.MetadataNormalizer
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
            val newData = root["songResultData"] as? JsonObject
            if (newData != null) {
                val total = newData["totalCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val flattened = mutableListOf<JsonObject>()
                collectJsonObjects(newData["resultList"], flattened)
                val tracks = flattened.mapNotNull(::parseSearchTrack)
                    .distinctBy { it.id }
                    .take(limit.coerceAtLeast(1))
                val rawCount = flattened.size
                val resolvedTotal = total.coerceAtLeast(rawCount)
                val hasMore = page * limit < resolvedTotal
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = tracks.size,
                    hasMore = hasMore,
                    errorMessage = "咪咕搜索结果异常"
                ) {
                    SearchResult(
                        tracks = tracks,
                        total = resolvedTotal,
                        page = page,
                        pageSize = limit,
                        hasMore = hasMore
                    )
                }
            }
            val total = root["pgt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val musics = root["musics"]?.jsonArray.orEmpty()
            val tracks = musics.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseSearchTrack)
            }
            val rawCount = musics.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "咪咕搜索结果异常"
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
            AppResult.Failure(AppError.ParseError("咪咕搜索响应解析失败", e))
        }
    }

    private fun collectJsonObjects(element: kotlinx.serialization.json.JsonElement?, out: MutableList<JsonObject>) {
        when (element) {
            is JsonObject -> out += element
            is kotlinx.serialization.json.JsonArray -> element.forEach { collectJsonObjects(it, out) }
            else -> Unit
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
            val cover = resource?.let(::resolveSongCover)
            if (cover == null) AppResult.Failure(AppError.ParseError("咪咕封面响应缺少图片地址"))
            else AppResult.Success(cover)
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕封面响应解析失败", e))
        }
    }

    fun parseTrackDetail(body: String, mid: String): Track? = runCatching {
        val resource = json.parseToJsonElement(body).jsonObject["resource"]?.jsonArray?.firstOrNull {
            (it as? JsonObject)?.get("copyrightId")?.jsonPrimitive?.contentOrNull == mid
        } as? JsonObject ?: return null
        parseSearchTrack(resource)
    }.getOrNull()

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    private fun JsonObject.objects(key: String) =
        (this[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    private fun parseSearchTrack(obj: JsonObject): Track? {
        val id = obj.text("copyrightId") ?: obj.text("id") ?: return null
        return parseSong(obj, id, obj.text("songId") ?: obj.text("id"))
    }

    internal fun parseDiscoverTrack(obj: JsonObject, requireSongId: Boolean): Track? {
        val songId = obj.text("songId")
        if (requireSongId && songId == null) return null
        val id = obj.text("copyrightId") ?: songId ?: obj.text("contentId") ?: return null
        return parseSong(obj, id, songId)
    }

    private fun parseSong(obj: JsonObject, id: String, songId: String?): Track? {
        val name = obj.text("songName") ?: obj.text("name") ?: obj.text("contentName") ?: obj.text("title")
            ?: return null
        val singers = obj.objects("singers").ifEmpty { obj.objects("singerList") }
            .ifEmpty { obj.objects("artists") }.mapNotNull { singer ->
                val singerName = singer.text("name") ?: return@mapNotNull null
                singerName to singer.text("id").orEmpty()
            }
        val artist = singers.joinToString(" / ") { it.first }.ifEmpty {
            (obj.text("singerName") ?: obj.text("singer") ?: obj.text("artist") ?: obj.text("artists"))
                .orEmpty().replace(",", " / ")
        }
        val album = obj.objects("albums").firstOrNull()
        val albumId = album?.text("id") ?: obj.text("albumId")
        val extra = buildMap {
            songId?.let { put("songId", it) }
            (obj.text("lrcUrl") ?: obj.text("lyricUrl") ?: obj.text("lyrics"))?.let { put("lyricUrl", it) }
            if (singers.any { it.second.isNotEmpty() }) {
                put(TrackMetadataKeys.ARTIST_IDS, singers.joinToString(",") { it.second })
            }
            albumId?.let { put(TrackMetadataKeys.ALBUM_ID, it) }
        }
        return Track(
            id = "mg_$id",
            songMid = id,
            name = name,
            artist = artist,
            artistRefs = singers.map { (name, id) -> ArtistRef(id.ifBlank { null }, name) },
            album = album?.text("name") ?: obj.text("album") ?: obj.text("albumName").orEmpty(),
            durationMs = parseDuration(obj),
            coverUrl = resolveSongCover(obj),
            platform = MusicPlatform.MG,
            availableQualities = parseQualities(obj),
            extra = extra
        )
    }

    // 歌单提供秒数，榜单使用分秒或时分秒，搜索未返回时保留未知。
    private fun parseDuration(obj: JsonObject): Long {
        val seconds = obj.text("duration")?.toLongOrNull()
        if (seconds != null && seconds > 0L) return MetadataNormalizer.secondsToMillis(seconds)
        val parts = obj.text("length")?.split(':') ?: return 0L
        if (parts.size !in 2..3) return 0L
        var total = 0L
        for ((index, part) in parts.withIndex()) {
            val value = part.toIntOrNull() ?: return 0L
            if (value < 0 || (index > 0 && value >= 60)) return 0L
            total = total * 60 + value
        }
        return MetadataNormalizer.secondsToMillis(total)
    }

    private fun parseQualities(obj: JsonObject): List<AudioQuality> {
        val formats = (obj.objects("audioFormats") + obj.objects("newRateFormats") + obj.objects("rateFormats"))
            .mapNotNull { it.text("formatType")?.uppercase() }.toSet()
        val has24Bit = obj.text("has24Bitqq") == "1"
        return buildList {
            if ("PQ" in formats || formats.isEmpty()) add(AudioQuality.STANDARD_128K)
            if ("HQ" in formats || obj.text("mp3") != null) add(AudioQuality.HIGH_320K)
            if ("SQ" in formats || obj.text("hasSQqq") == "1" || has24Bit) add(AudioQuality.FLAC)
            if ("ZQ" in formats || has24Bit) add(AudioQuality.FLAC_24BIT)
        }
    }

    private fun resolveSongCover(obj: JsonObject): String? {
        val images = obj.objects("albumImgs").ifEmpty { obj.objects("imgItems") }
        val raw = images.firstNotNullOfOrNull { if (it.text("imgSizeType") == "03") it.text("img") else null }
            ?: images.firstNotNullOfOrNull { it.text("img") }
            ?: listOf("img3", "picL", "img2", "picM", "img1", "cover").firstNotNullOfOrNull { obj.text(it) }
            ?: return null
        return when {
            raw.startsWith("http") -> raw
            raw.startsWith("//") -> "https:$raw"
            else -> "$MIGU_IMAGE_HOST/${raw.trimStart('/')}"
        }
    }
}
