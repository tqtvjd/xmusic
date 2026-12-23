package com.xmusic.core.source.wy

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.source.KaraokeLyricParser
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 网易云音乐公开搜索与歌词响应解析器。
 */
internal object WyResponseParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchResponse(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val resultObj = root["result"]?.jsonObject ?: return AppResult.Success(
                SearchResult(tracks = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
            )
            val total = resultObj["songCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val songs = resultObj["songs"]?.jsonArray.orEmpty()

            val tracks = songs.mapNotNull { element ->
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
            AppResult.Failure(AppError.ParseError("网易云搜索响应解析失败", e))
        }
    }

    fun parseLyricResponse(rawJson: String): AppResult<LyricData> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val rawYrc = (root["yrc"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawYtlrc = (root["ytlrc"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull
            val rawYromalrc = (root["yromalrc"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull
            val rawLrc = (root["lrc"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull.orEmpty()
            val rawTranslation = (root["tlyric"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull
            val rawRomaji = (root["romalrc"] as? JsonObject)?.get("lyric")?.jsonPrimitive?.contentOrNull

            // 优先使用 YRC 逐字卡拉 OK 歌词，辅助轨按解析非空回退（防止空壳 ytlrc 遮蔽有效 tlyric）
            val karaoke = KaraokeLyricParser.parseYrc(
                rawYrc = rawYrc,
                rawTranslation = rawYtlrc,
                rawRomaji = rawYromalrc,
                fallbackTranslation = rawTranslation,
                fallbackRomaji = rawRomaji
            )
            if (karaoke != null) {
                AppResult.Success(karaoke)
            } else {
                AppResult.Success(
                    LrcParser.parse(
                        rawLrc = rawLrc,
                        rawTranslationLrc = rawTranslation,
                        rawRomajiLrc = rawRomaji
                    )
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌词响应解析失败", e))
        }
    }

    fun parseCoverResponse(rawJson: String): AppResult<String> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val song = root["songs"]?.jsonArray?.firstOrNull() as? JsonObject
            val cover = (song?.get("al") as? JsonObject)
                ?.get("picUrl")?.jsonPrimitive?.contentOrNull?.trim()
            if (cover.isNullOrEmpty()) {
                AppResult.Failure(AppError.ParseError("网易云封面响应缺少封面地址"))
            } else {
                AppResult.Success(cover)
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云封面响应解析失败", e))
        }
    }

    private fun parseTrack(obj: JsonObject): Track? {
        val songMid = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        if (songMid.isEmpty()) return null
        val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null

        val artists = obj["ar"]?.jsonArray.orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" / ")

        val albumObj = obj["al"] as? JsonObject
        val albumName = albumObj?.get("name")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = albumObj?.get("picUrl")?.jsonPrimitive?.contentOrNull?.trim()
        val durationMs = obj["dt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L

        val qualities = buildList {
            if (isPresent(obj["l"])) add(AudioQuality.STANDARD_128K)
            if (isPresent(obj["h"])) add(AudioQuality.HIGH_320K)
            if (isPresent(obj["sq"])) add(AudioQuality.FLAC)
            if (isPresent(obj["hr"])) add(AudioQuality.FLAC_24BIT)
        }

        return Track(
            id = "wy_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            album = albumName,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.WY,
            availableQualities = qualities
        )
    }

    private fun isPresent(element: kotlinx.serialization.json.JsonElement?): Boolean {
        return element != null && element !is JsonNull
    }
}
