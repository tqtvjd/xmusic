package com.xmusic.core.source.kg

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
import com.xmusic.core.source.TrackSourceMatcher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

/**
 * 酷狗音乐（kg）搜索与两步歌词响应解析器。
 */
internal object KgResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val data = root["data"] as? JsonObject ?: return AppResult.Success(
                SearchResult(tracks = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
            )
            val total = data["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val lists = data["lists"]?.jsonArray.orEmpty()

            val tracks = lists.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseSearchTrack)
            }
            val rawCount = lists.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "酷狗搜索结果异常"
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
            AppResult.Failure(AppError.ParseError("酷狗搜索响应解析失败", e))
        }
    }

    fun parseLyricCandidate(rawJson: String, targetTrack: Track? = null): Pair<String, String>? {
        return (parseLyricCandidateResult(rawJson, targetTrack) as? AppResult.Success)?.data
    }

    /** 区分「响应畸形解析失败（Failure）」与「合法响应但无候选歌词（Success(null)）」，防止解析异常污染负缓存。 */
    fun parseLyricCandidateResult(rawJson: String, targetTrack: Track? = null): AppResult<Pair<String, String>?> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("酷狗歌词搜索响应不是有效 JSON 对象"))
            val candidates = root["candidates"] as? JsonArray
                ?: return AppResult.Success(null)
            if (targetTrack == null) {
                val candidate = candidates.firstOrNull() as? JsonObject
                    ?: return AppResult.Success(null)
                val id = (candidate["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val accesskey = (candidate["accesskey"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                return if (id.isNotEmpty() && accesskey.isNotEmpty()) {
                    AppResult.Success(id to accesskey)
                } else {
                    AppResult.Success(null)
                }
            }

            AppResult.Success(selectBestLyricCandidate(candidates, targetTrack))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌词搜索响应解析失败", e))
        }
    }

    private fun selectBestLyricCandidate(candidates: JsonArray, targetTrack: Track): Pair<String, String>? {
        val targetSingers = TrackSourceMatcher.splitSingers(targetTrack.artist)
        val normTargetSong = TrackSourceMatcher.normalize(targetTrack.name)

        var bestMatched: Pair<Int, Pair<String, String>>? = null
        var bestStrictFallback: Pair<Int, Pair<String, String>>? = null

        for (element in candidates.take(15)) {
            val obj = element as? JsonObject ?: continue
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val accesskey = (obj["accesskey"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty() || accesskey.isEmpty()) continue

            val candSong = (obj["song"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val candSinger = (obj["singer"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val candDuration = (obj["duration"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            val rawScore = (obj["score"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0

            val candSingers = TrackSourceMatcher.splitSingers(candSinger)
            val normCandSong = TrackSourceMatcher.normalize(candSong)

            val songScore = when {
                normTargetSong.isEmpty() || normCandSong.isEmpty() -> 0
                normTargetSong == normCandSong -> 20
                normTargetSong.contains(normCandSong) || normCandSong.contains(normTargetSong) -> 10
                else -> -20
            }

            val durationDiff = if (targetTrack.durationMs > 0L && candDuration > 0L) {
                abs(targetTrack.durationMs - candDuration)
            } else {
                null
            }
            val durationScore = when {
                durationDiff == null -> 0
                durationDiff <= 3_000L -> 20
                durationDiff <= 8_000L -> 10
                durationDiff <= 15_000L -> 4
                durationDiff >= 30_000L -> -30
                else -> 0
            }

            val kgBonus = (rawScore / 10).coerceIn(0, 10)
            val pair = id to accesskey

            val singerMatched = targetSingers.isEmpty() || candSingers.isEmpty() ||
                targetSingers.any { t -> candSingers.any { c -> c == t || c.contains(t) || t.contains(c) } }

            if (singerMatched) {
                val singerScore = if (targetSingers.isNotEmpty() && candSingers.isNotEmpty()) 40 else 5
                val total = singerScore + songScore + durationScore + kgBonus
                if (total >= 0 && (bestMatched == null || total > bestMatched.first)) {
                    bestMatched = total to pair
                }
            } else {
                // 仅在 hash 高分精准命中、歌名完全一致且时长误差 <= 3s 时作为极严格兜底，防止酷狗卡片漏写/错写艺名误杀
                val isStrictHashFallback = rawScore >= 60 &&
                    normTargetSong.isNotEmpty() &&
                    normCandSong == normTargetSong &&
                    durationDiff != null &&
                    durationDiff <= 3_000L
                if (isStrictHashFallback) {
                    val total = songScore + durationScore + kgBonus
                    if (bestStrictFallback == null || total > bestStrictFallback.first) {
                        bestStrictFallback = total to pair
                    }
                }
            }
        }
        return bestMatched?.second ?: bestStrictFallback?.second
    }

    @OptIn(ExperimentalEncodingApi::class)
    fun parseLyricDownloadResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val contentBase64 = root["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (contentBase64.isBlank()) {
                return AppResult.Success(LrcParser.parse(""))
            }
            val rawLrc = Base64.decode(contentBase64.trim()).decodeToString()
            AppResult.Success(LrcParser.parse(rawLrc = rawLrc))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌词响应解析失败", e))
        }
    }

    /**
     * 解析酷狗 `fmt=krc` 下载响应（Base64 → XOR + Zlib 解密解压 → 逐字/译文/音译解析）。
     * 若响应为空、非 KRC 格式或未解析出有效逐字行，返回 `Success(null)` 供调用方无缝回退 `fmt=lrc`。
     */
    @OptIn(ExperimentalEncodingApi::class)
    fun parseKrcDownloadResponse(rawJson: String): AppResult<LyricData?> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val contentBase64 = root["content"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (contentBase64.isBlank()) {
                return AppResult.Success(null)
            }
            val encryptedBytes = Base64.decode(contentBase64.trim())
            val plainKrc = com.xmusic.core.source.KaraokeLyricParser.decryptKrcBytes(encryptedBytes)
                ?: return AppResult.Success(null)
            val parsed = com.xmusic.core.source.KaraokeLyricParser.parseKrc(plainKrc)
            AppResult.Success(parsed?.takeIf { it.isWordByWord && it.lines.isNotEmpty() })
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗 KRC 歌词响应解析失败", e))
        }
    }

    fun parseTrackDetail(body: String, hash: String): Track? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        if (root["error_code"]?.jsonPrimitive?.contentOrNull != "0") return null
        val resource = root["data"]?.jsonArray?.singleOrNull() as? JsonObject ?: return null
        val info = resource["info"] as? JsonObject ?: return null
        fun field(name: String) = (info[name] ?: resource[name])?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (!field("hash").equals(hash, ignoreCase = true)) return null
        val title = field("audio_name").ifBlank { field("songname") }.ifBlank { field("song_name") }
        if (title.isBlank()) return null
        Track("kg_$hash", hash, title, field("author_name").ifBlank { field("singername") },
            album = field("album_name"), platform = MusicPlatform.KG,
            coverUrl = (parseCoverResponse(body) as? AppResult.Success)?.data)
    }.getOrNull()

    fun parseCoverResponse(rawJson: String): AppResult<String> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val errorCode = root["error_code"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: -1
            if (errorCode != 0) {
                return AppResult.Failure(AppError.ParseError("酷狗封面响应异常"))
            }
            val info = (root["data"]?.jsonArray?.firstOrNull() as? JsonObject)
                ?.get("info") as? JsonObject
            val image = info?.get("image")?.jsonPrimitive?.contentOrNull?.trim()
            if (image.isNullOrEmpty()) {
                return AppResult.Failure(AppError.ParseError("酷狗封面响应缺少图片地址"))
            }
            val size = (info?.get("imgsize") as? JsonArray)
                ?.firstOrNull()?.jsonPrimitive?.contentOrNull?.trim()
            AppResult.Success(if (size.isNullOrEmpty()) image else image.replace("{size}", size))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗封面响应解析失败", e))
        }
    }

    private fun parseSearchTrack(obj: JsonObject): Track? {
        val hash = listOf("FileHash", "HQFileHash", "SQFileHash").firstNotNullOfOrNull { key ->
            obj[key]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }
        } ?: return null

        val songName = (obj["SongName"] ?: obj["FileName"])?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace("<em>", "")?.replace("</em>", "")
            ?: return null
        val singer = obj["SingerName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace("<em>", "")?.replace("</em>", "")
            ?.replace("、", " / ")
            .orEmpty()
        val albumName = obj["AlbumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val durationSec = obj["Duration"]?.jsonPrimitive?.contentOrNull?.trim()?.toLongOrNull() ?: 0L
        val rawCover = listOf("AlbumImage", "Image").firstNotNullOfOrNull { key ->
            obj[key]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }
        }
        val coverUrl = rawCover?.replace("{size}", "400")?.ifBlank { null }

        val qualities = buildList {
            if ((obj["FileSize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.STANDARD_128K)
            }
            if ((obj["HQFileSize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.HIGH_320K)
            }
            if ((obj["SQFileSize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.FLAC)
            }
            if ((obj["ResFileSize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.FLAC_24BIT)
            }
            if (isEmpty()) add(AudioQuality.STANDARD_128K)
        }

        val validSingers = (obj["Singers"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            .mapNotNull { el ->
                val sObj = el as? JsonObject ?: return@mapNotNull null
                val sName = sObj["name"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val sId = sObj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                sName to sId
            }
        val extra = buildMap {
            put("hash", hash)
            obj["AlbumID"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put(TrackMetadataKeys.ALBUM_ID, it)
            }
            obj["Audioid"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("audioId", it)
            }
            val singerIds = if (validSingers.any { it.second.isNotEmpty() }) {
                validSingers.joinToString(",") { it.second }
            } else {
                obj["SingerId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            }
            if (singerIds.isNotEmpty()) {
                put(TrackMetadataKeys.ARTIST_IDS, singerIds)
            }
        }

        return Track(
            id = "kg_$hash",
            songMid = hash,
            name = songName,
            artist = singer,
            artistRefs = validSingers.map { (name, id) -> ArtistRef(id.ifBlank { null }, name) },
            album = albumName,
            durationMs = MetadataNormalizer.secondsToMillis(durationSec),
            coverUrl = coverUrl,
            platform = MusicPlatform.KG,
            availableQualities = qualities,
            extra = extra
        )
    }
}
