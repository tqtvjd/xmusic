package com.xmusic.core.source.mg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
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
            val newData = root["songResultData"] as? JsonObject
            if (newData != null) {
                val total = newData["totalCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val flattened = mutableListOf<JsonObject>()
                collectJsonObjects(newData["resultList"], flattened)
                val tracks = flattened.mapNotNull(::parseSearchTrack)
                    .distinctBy { it.id }
                    .take(limit.coerceAtLeast(1))
                return AppResult.Success(
                    SearchResult(
                        tracks = tracks,
                        total = total.coerceAtLeast(tracks.size),
                        page = page,
                        pageSize = limit,
                        hasMore = page * limit < total
                    )
                )
            }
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
            val albumImgs = resource?.get("albumImgs") as? kotlinx.serialization.json.JsonArray
            val fromAlbumImgs = albumImgs?.let { imgs ->
                val objList = imgs.mapNotNull { it as? JsonObject }
                val preferred = objList.firstOrNull {
                    it["imgSizeType"]?.jsonPrimitive?.contentOrNull == "03"
                } ?: objList.firstOrNull()
                preferred?.get("img")?.jsonPrimitive?.contentOrNull?.trim()
            }
            val raw = fromAlbumImgs?.takeIf { it.isNotEmpty() }
                ?: (resource?.get("img3") ?: resource?.get("img2") ?: resource?.get("img1"))
                    ?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (raw.isEmpty()) {
                AppResult.Failure(AppError.ParseError("咪咕封面响应缺少图片地址"))
            } else {
                when {
                    raw.startsWith("http") -> AppResult.Success(raw)
                    raw.startsWith("//") -> AppResult.Success("https:$raw")
                    else -> AppResult.Success("$MIGU_IMAGE_HOST$raw")
                }
            }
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

    private fun parseSearchTrack(obj: JsonObject): Track? {
        val copyrightId = obj["copyrightId"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["id"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (copyrightId.isEmpty()) return null

        val name = (obj["name"] ?: obj["songName"] ?: obj["title"])
            ?.jsonPrimitive?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val artist = (obj["singers"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString(" / ")
            ?.takeIf { it.isNotEmpty() }
            ?: (obj["singerName"] ?: obj["artist"])
                ?.jsonPrimitive?.contentOrNull?.trim()
                ?.replace(",", " / ")
                .orEmpty()
        val albumName = (obj["albums"] as? kotlinx.serialization.json.JsonArray)
            ?.firstNotNullOfOrNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
            ?.takeIf { it.isNotEmpty() }
            ?: obj["albumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = resolveImgItemsCover(obj["imgItems"] as? kotlinx.serialization.json.JsonArray)
            ?: (obj["cover"] ?: obj["img3"] ?: obj["img2"] ?: obj["img1"])
                ?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { if (it.startsWith("http")) it else "$MIGU_IMAGE_HOST$it" }

        val qualities = buildList {
            add(AudioQuality.STANDARD_128K)
            val rateFormats = (obj["rateFormats"] as? kotlinx.serialization.json.JsonArray).orEmpty() +
                (obj["newRateFormats"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            rateFormats.forEach { el ->
                when ((el as? JsonObject)?.get("formatType")?.jsonPrimitive?.contentOrNull?.uppercase()) {
                    "PQ" -> add(AudioQuality.STANDARD_128K)
                    "HQ" -> add(AudioQuality.HIGH_320K)
                    "SQ" -> add(AudioQuality.FLAC)
                    "ZQ" -> add(AudioQuality.FLAC_24BIT)
                }
            }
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
            (obj["lyricUrl"] ?: obj["lyrics"])?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }?.let {
                    put("lyricUrl", it)
                }
            val validSingers = (obj["singers"] as? kotlinx.serialization.json.JsonArray).orEmpty()
                .mapNotNull { el ->
                    val sObj = el as? JsonObject ?: return@mapNotNull null
                    val sName = sObj["name"]?.jsonPrimitive?.contentOrNull?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val sId = sObj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    sName to sId
                }
            val artistIds = if (validSingers.any { it.second.isNotEmpty() }) {
                validSingers.joinToString(",") { it.second }
            } else {
                ""
            }
            if (artistIds.isNotEmpty()) {
                put(TrackMetadataKeys.ARTIST_IDS, artistIds)
            }
            val albumId = (obj["albums"] as? kotlinx.serialization.json.JsonArray)
                ?.firstNotNullOfOrNull { (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull?.trim() }
                ?.takeIf { it.isNotEmpty() }
                ?: obj["albumId"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            if (albumId != null) {
                put(TrackMetadataKeys.ALBUM_ID, albumId)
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

    private fun resolveImgItemsCover(items: kotlinx.serialization.json.JsonArray?): String? {
        if (items == null) return null
        val objList = items.mapNotNull { it as? JsonObject }
        val preferred = objList.firstOrNull { it["imgSizeType"]?.jsonPrimitive?.contentOrNull == "03" }
            ?: objList.firstOrNull()
        val raw = preferred?.get("img")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return when {
            raw.startsWith("http") -> raw
            raw.startsWith("//") -> "https:$raw"
            else -> "$MIGU_IMAGE_HOST$raw"
        }
    }
}
