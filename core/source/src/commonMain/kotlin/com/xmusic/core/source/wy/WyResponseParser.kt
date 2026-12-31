package com.xmusic.core.source.wy

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.ArtistAlbumItem
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.source.KaraokeLyricParser
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.MetadataNormalizer
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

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

            val rawCount = songs.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "网易云搜索结果异常"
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
        val songMid = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return null
        if (songMid.isEmpty()) return null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return null

        val artistObjs = (obj["ar"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val validArtists = artistObjs.mapNotNull { artistObj ->
            val artistName = (artistObj["name"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val artistId = (artistObj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            artistName to artistId
        }
        val artists = validArtists.joinToString(" / ") { it.first }
        val artistIds = if (validArtists.any { it.second.isNotEmpty() }) {
            validArtists.joinToString(",") { it.second }
        } else {
            ""
        }

        val albumObj = obj["al"] as? JsonObject
        val albumName = (albumObj?.get("name") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val albumId = (albumObj?.get("id") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val coverUrl = (albumObj?.get("picUrl") as? JsonPrimitive)?.contentOrNull?.trim()
        val durationMs = (obj["dt"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L

        val qualities = buildList {
            if (isPresent(obj["l"])) add(AudioQuality.STANDARD_128K)
            if (isPresent(obj["h"])) add(AudioQuality.HIGH_320K)
            if (isPresent(obj["sq"])) add(AudioQuality.FLAC)
            if (isPresent(obj["hr"])) add(AudioQuality.FLAC_24BIT)
        }
        val extra = buildMap {
            if (artistIds.isNotEmpty()) put(TrackMetadataKeys.ARTIST_IDS, artistIds)
            if (albumId.isNotEmpty()) put(TrackMetadataKeys.ALBUM_ID, albumId)
        }

        return Track(
            id = "wy_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            artistRefs = validArtists.map { (name, id) -> ArtistRef(id.ifBlank { null }, name) },
            album = albumName,
            durationMs = durationMs,
            coverUrl = coverUrl,
            platform = MusicPlatform.WY,
            availableQualities = qualities,
            extra = extra
        )
    }

    fun parseArtistDetailResponse(
        rawJson: String,
        fallbackId: String,
        fallbackName: String
    ): AppResult<ArtistDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云歌手响应格式异常"))
            val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 200
            if (code != 200) {
                return AppResult.Failure(AppError.ParseError("网易云歌手响应异常 (code=$code)"))
            }
            val artistObj = root["artist"] as? JsonObject
            val id = (artistObj?.get("id") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackId
            val name = (artistObj?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackName
            val alias = (artistObj?.get("alias") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                .firstOrNull { it.isNotEmpty() }
                .orEmpty()
            val avatarUrl = (artistObj?.get("img1v1Url") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: (artistObj?.get("picUrl") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val songCount = (artistObj?.get("musicSize") as? JsonPrimitive)?.intOrNull ?: 0
            val albumCount = (artistObj?.get("albumSize") as? JsonPrimitive)?.intOrNull ?: 0
            val bio = (artistObj?.get("briefDesc") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val hotTracks = (root["hotSongs"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseTrack) }

            AppResult.Success(
                ArtistDetail(
                    id = id,
                    name = name,
                    alias = alias,
                    avatarUrl = avatarUrl,
                    platform = MusicPlatform.WY,
                    songCount = maxOf(songCount, hotTracks.size),
                    albumCount = albumCount,
                    bio = bio,
                    hotTracks = hotTracks
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云歌手详情解析失败", e))
        }
    }

    fun parseArtistAlbumsResponse(rawJson: String): List<ArtistAlbumItem> {
        return runCatching {
            val root = json.parseToJsonElement(rawJson) as? JsonObject ?: return emptyList()
            val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 200
            if (code != 200) return emptyList()
            (root["hotAlbums"] as? JsonArray).orEmpty().mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
                val artist = ((obj["artist"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val coverUrl = (obj["picUrl"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                val publishTime = (obj["publishTime"] as? JsonPrimitive)?.longOrNull ?: 0L
                val trackCount = (obj["size"] as? JsonPrimitive)?.intOrNull ?: 0
                ArtistAlbumItem(
                    id = id,
                    name = name,
                    artist = artist,
                    coverUrl = coverUrl,
                    releaseDate = formatEpochMsDate(publishTime),
                    trackCount = trackCount,
                    platform = MusicPlatform.WY
                )
            }
        }.getOrDefault(emptyList())
    }

    fun parseAlbumDetailResponse(
        rawJson: String,
        fallbackId: String,
        fallbackName: String,
        fallbackArtist: String
    ): AppResult<AlbumDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("网易云专辑响应格式异常"))
            val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 200
            if (code != 200) {
                return AppResult.Failure(AppError.ParseError("网易云专辑响应异常 (code=$code)"))
            }
            val albumObj = root["album"] as? JsonObject
            val id = (albumObj?.get("id") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackId
            val name = (albumObj?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackName
            val artistObjs = (albumObj?.get("artists") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val artist = artistObjs
                .mapNotNull { (it["name"] as? JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" / ")
                .ifEmpty {
                    ((albumObj?.get("artist") as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                }
                .ifEmpty { fallbackArtist }
            val artistIds = artistObjs
                .mapNotNull { (it["id"] as? JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty {
                    listOfNotNull(((albumObj?.get("artist") as? JsonObject)?.get("id") as? JsonPrimitive)?.contentOrNull?.trim())
                }
            val coverUrl = (albumObj?.get("picUrl") as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val publishTime = (albumObj?.get("publishTime") as? JsonPrimitive)?.longOrNull ?: 0L
            val company = (albumObj?.get("company") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val bio = (albumObj?.get("description") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val tracks = (root["songs"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseTrack) }

            AppResult.Success(
                AlbumDetail(
                    id = id,
                    name = name,
                    artist = artist,
                    artistIds = artistIds,
                    coverUrl = coverUrl,
                    platform = MusicPlatform.WY,
                    releaseDate = formatEpochMsDate(publishTime),
                    company = company,
                    bio = bio,
                    tracks = tracks
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云专辑详情解析失败", e))
        }
    }

    private fun formatEpochMsDate(epochMs: Long): String {
        if (epochMs == 0L) return ""
        // 网易云 publishTime 按东八区（UTC+8）当天零点计算，支持 1970 年前负时间戳
        val adjustedMs = epochMs + 28_800_000L
        val millisPerDay = 86_400_000L
        var epochDay = adjustedMs / millisPerDay
        if (adjustedMs < 0L && adjustedMs % millisPerDay != 0L) {
            epochDay -= 1L
        }
        val days = epochDay + 719468L
        val era = (if (days >= 0L) days else days - 146096L) / 146097L
        val doe = days - era * 146097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
        var y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val d = doy - (153L * mp + 2L) / 5L + 1L
        val m = mp + (if (mp < 10L) 3L else -9L)
        if (m <= 2L) y += 1L
        val mm = m.toString().padStart(2, '0')
        val dd = d.toString().padStart(2, '0')
        return "$y-$mm-$dd"
    }

    private fun isPresent(element: kotlinx.serialization.json.JsonElement?): Boolean {
        return element != null && element !is JsonNull
    }
}
