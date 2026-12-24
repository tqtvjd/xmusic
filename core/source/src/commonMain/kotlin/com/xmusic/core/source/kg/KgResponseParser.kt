package com.xmusic.core.source.kg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.SearchResult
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
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = total,
                    page = page,
                    pageSize = limit,
                    hasMore = page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗搜索响应解析失败", e))
        }
    }

    fun parseLyricCandidate(rawJson: String): Pair<String, String>? {
        return (parseLyricCandidateResult(rawJson) as? AppResult.Success)?.data
    }

    /** 区分「响应畸形解析失败（Failure）」与「合法响应但无候选歌词（Success(null)）」，防止解析异常污染负缓存。 */
    fun parseLyricCandidateResult(rawJson: String): AppResult<Pair<String, String>?> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("酷狗歌词搜索响应不是有效 JSON 对象"))
            val candidate = (root["candidates"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: return AppResult.Success(null)
            val id = (candidate["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val accesskey = (candidate["accesskey"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (id.isNotEmpty() && accesskey.isNotEmpty()) {
                AppResult.Success(id to accesskey)
            } else {
                AppResult.Success(null)
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌词搜索响应解析失败", e))
        }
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
        val hash = (obj["FileHash"] ?: obj["HQFileHash"] ?: obj["SQFileHash"])
            ?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (hash.isEmpty()) return null

        val songName = (obj["SongName"] ?: obj["FileName"])?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace("<em>", "")?.replace("</em>", "")
            ?: return null
        val singer = obj["SingerName"]?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace("<em>", "")?.replace("</em>", "")
            ?.replace("、", " / ")
            .orEmpty()
        val albumName = obj["AlbumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val durationSec = obj["Duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val rawCover = obj["Image"]?.jsonPrimitive?.contentOrNull?.trim()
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

        val extra = buildMap {
            obj["AlbumID"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("albumId", it)
            }
            obj["Audioid"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let {
                put("audioId", it)
            }
        }

        return Track(
            id = "kg_$hash",
            songMid = hash,
            name = songName,
            artist = singer,
            album = albumName,
            durationMs = durationSec * 1000L,
            coverUrl = coverUrl,
            platform = MusicPlatform.KG,
            availableQualities = qualities,
            extra = extra
        )
    }
}
