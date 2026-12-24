package com.xmusic.core.source.tx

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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * QQ音乐（tx）公开搜索与歌词响应解析器。
 */
internal object TxResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val reqObj = root["req_0"] as? JsonObject
            val reqData = reqObj?.get("data") as? JsonObject
                ?: return AppResult.Success(
                    SearchResult(tracks = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val bodyObj = reqData["body"] as? JsonObject
            val mobileList = bodyObj?.get("item_song") as? JsonArray
            val songObj = bodyObj?.get("song") as? JsonObject
            val list = mobileList ?: songObj?.get("list")?.jsonArray.orEmpty()
            val meta = reqData["meta"] as? JsonObject
            val total = meta?.get("sum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: meta?.get("estimate_sum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: list.size

            val tracks = list.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseMusicuTrack)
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
            AppResult.Failure(AppError.ParseError("QQ音乐搜索响应解析失败", e))
        }
    }

    /**
     * 解析 QQ 音乐旧版 Web 搜索接口（`soso/fcgi-bin/search_cp`）的歌曲结果，作为移动搜索被风控返回空列表时的兜底。
     */
    fun parseLegacySearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val songObj = root["data"]?.jsonObject?.get("song") as? JsonObject
            val list = songObj?.get("list")?.jsonArray.orEmpty()
            val tracks = list.mapNotNull { el -> (el as? JsonObject)?.let(::parseMusicuTrack) }
            val total = songObj?.get("totalnum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: tracks.size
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
            AppResult.Failure(AppError.ParseError("QQ音乐搜索响应解析失败", e))
        }
    }

    fun parseLyricResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val rawLrc = root["lyric"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawTrans = root["trans"]?.jsonPrimitive?.contentOrNull
            AppResult.Success(LrcParser.parse(rawLrc = rawLrc, rawTranslationLrc = rawTrans))
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐歌词响应解析失败", e))
        }
    }

    fun parseCoverResponse(rawJson: String): AppResult<String> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val req = root["req"] as? JsonObject
            val code = req?.get("code")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            if (code != 0) {
                return AppResult.Failure(AppError.ParseError("QQ音乐封面响应异常"))
            }
            val trackInfo = (req?.get("data") as? JsonObject)?.get("track_info") as? JsonObject
            val albumMid = (trackInfo?.get("album") as? JsonObject)
                ?.get("mid")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val cover = if (albumMid.isNotEmpty() && albumMid != "空") {
                "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
            } else {
                val singerMid = (trackInfo?.get("singer") as? JsonArray)
                    ?.firstOrNull()?.jsonObject
                    ?.get("mid")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (singerMid.isNotEmpty()) {
                    "https://y.gtimg.cn/music/photo_new/T001R500x500M000$singerMid.jpg"
                } else {
                    ""
                }
            }
            if (cover.isEmpty()) {
                AppResult.Failure(AppError.ParseError("QQ音乐封面响应缺少专辑信息"))
            } else {
                AppResult.Success(cover)
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐封面响应解析失败", e))
        }
    }

    internal fun parseMusicuTrack(obj: JsonObject): Track? {
        val songMid = obj["mid"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["songmid"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (songMid.isEmpty()) return null

        val name = (obj["name"]?.jsonPrimitive?.contentOrNull
            ?: obj["title"]?.jsonPrimitive?.contentOrNull
            ?: obj["songname"]?.jsonPrimitive?.contentOrNull)
            ?.let(::stripHighlightTags)
            ?.trim()
            ?: return null

        val singerList = obj["singer"]?.jsonArray.orEmpty()
        val artists = singerList.mapNotNull {
            (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.let(::stripHighlightTags)?.trim()
        }.filter { it.isNotEmpty() }.joinToString(" / ")

        val albumObj = obj["album"] as? JsonObject
        val albumName = (albumObj?.get("name")?.jsonPrimitive?.contentOrNull
            ?: obj["albumname"]?.jsonPrimitive?.contentOrNull)
            ?.let(::stripHighlightTags)
            ?.trim().orEmpty()
        val albumMid = (albumObj?.get("mid")?.jsonPrimitive?.contentOrNull
            ?: obj["albummid"]?.jsonPrimitive?.contentOrNull)
            ?.trim().orEmpty()
        val coverUrl = if (albumMid.isNotEmpty()) {
            "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
        } else null

        val intervalSec = obj["interval"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val fileObj = obj["file"] as? JsonObject
        val qualities = buildList {
            val size128 = fileObj?.get("size_128mp3")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: obj["size128"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val size320 = fileObj?.get("size_320mp3")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: obj["size320"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val sizeFlac = fileObj?.get("size_flac")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                ?: obj["sizeflac"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val sizeHires = fileObj?.get("size_hires")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            if (size128 > 0) add(AudioQuality.STANDARD_128K)
            if (size320 > 0) add(AudioQuality.HIGH_320K)
            if (sizeFlac > 0) add(AudioQuality.FLAC)
            if (sizeHires > 0) add(AudioQuality.FLAC_24BIT)
            if (isEmpty()) add(AudioQuality.STANDARD_128K)
        }

        return Track(
            id = "tx_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            album = albumName,
            durationMs = intervalSec * 1000L,
            coverUrl = coverUrl,
            platform = MusicPlatform.TX,
            availableQualities = qualities
        )
    }

    private val highlightTagRegex = Regex("<[^>]+>")

    private fun stripHighlightTags(text: String): String =
        text.replace(highlightTagRegex, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
}
