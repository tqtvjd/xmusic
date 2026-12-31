package com.xmusic.core.source.tx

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
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.MetadataNormalizer
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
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
            val rawCount = list.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "QQ音乐搜索结果异常"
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
            val rawCount = list.size
            val total = (songObj?.get("totalnum")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)
                .coerceAtLeast(rawCount)
            val hasMore = page * limit < total
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "QQ音乐搜索结果异常"
            ) {
                SearchResult(
                    tracks = tracks,
                    total = total,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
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

    fun parseTrackDetail(body: String): Track? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val item = root["songinfo"]?.jsonObject?.get("data")?.jsonObject?.get("track_info") as? JsonObject
        item?.let(::parseMusicuTrack)
    }.getOrNull()

    internal fun parseMusicuTrack(obj: JsonObject): Track? {
        val songMid = obj["mid"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["songmid"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (songMid.isEmpty()) return null

        // 完整标题保留 Live 等版本信息，旧搜索接口只返回 songname。
        val name = listOf("title", "name", "songname").firstNotNullOfOrNull { key ->
            (obj[key] as? JsonPrimitive)?.contentOrNull?.let(::stripHighlightTags)?.trim()?.ifEmpty { null }
        } ?: return null

        val singerList = (obj["singer"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val validSingers = singerList.mapNotNull { s ->
            val singerName = (s["name"] as? JsonPrimitive)?.contentOrNull
                ?.let(::stripHighlightTags)?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val singerId = (s["mid"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                ?: (s["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            singerName to singerId
        }
        val artists = validSingers.joinToString(" / ") { it.first }
        val artistIds = if (validSingers.any { it.second.isNotEmpty() }) {
            validSingers.joinToString(",") { it.second }
        } else {
            ""
        }

        val albumObj = obj["album"] as? JsonObject
        val albumName = ((albumObj?.get("name") as? JsonPrimitive)?.contentOrNull
            ?: (obj["albumname"] as? JsonPrimitive)?.contentOrNull)
            ?.let(::stripHighlightTags)
            ?.trim().orEmpty()
        val albumMid = ((albumObj?.get("mid") as? JsonPrimitive)?.contentOrNull
            ?: (obj["albummid"] as? JsonPrimitive)?.contentOrNull)
            ?.trim().orEmpty()
        val coverUrl = if (albumMid.isNotEmpty()) {
            "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg"
        } else null

        val intervalSec = (obj["interval"] as? JsonPrimitive)?.contentOrNull?.trim()?.toLongOrNull() ?: 0L
        val fileObj = obj["file"] as? JsonObject
        val qualities = buildList {
            val size128 = (fileObj?.get("size_128mp3") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                ?: (obj["size128"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            val size320 = (fileObj?.get("size_320mp3") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                ?: (obj["size320"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            val sizeFlac = (fileObj?.get("size_flac") as? JsonPrimitive)?.contentOrNull?.toLongOrNull()
                ?: (obj["sizeflac"] as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            val sizeHires = (fileObj?.get("size_hires") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: 0L
            if (size128 > 0) add(AudioQuality.STANDARD_128K)
            if (size320 > 0) add(AudioQuality.HIGH_320K)
            if (sizeFlac > 0) add(AudioQuality.FLAC)
            if (sizeHires > 0) add(AudioQuality.FLAC_24BIT)
            if (isEmpty()) add(AudioQuality.STANDARD_128K)
        }
        val extra = buildMap {
            if (artistIds.isNotEmpty()) put(TrackMetadataKeys.ARTIST_IDS, artistIds)
            if (albumMid.isNotEmpty()) put(TrackMetadataKeys.ALBUM_ID, albumMid)
            listOf("songid", "id").firstNotNullOfOrNull { key ->
                (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { (it.toLongOrNull() ?: 0L) > 0L }
            }?.let { put("songId", it) }
        }

        return Track(
            id = "tx_$songMid",
            songMid = songMid,
            name = name,
            artist = artists,
            artistRefs = validSingers.map { (name, id) -> ArtistRef(id.ifBlank { null }, name) },
            album = albumName,
            durationMs = MetadataNormalizer.secondsToMillis(intervalSec),
            coverUrl = coverUrl,
            platform = MusicPlatform.TX,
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
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐歌手响应格式异常"))
            val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: -1
            val detailData = (root["singer"] as? JsonObject)?.get("data") as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐歌手数据缺失 (code=$code)"))
            val singerInfo = detailData["singer_info"] as? JsonObject
            val id = (singerInfo?.get("mid") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackId
            val name = (singerInfo?.get("name") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackName
            val bio = (singerInfo?.get("desc") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val totalSong = (detailData["total_song"] as? JsonPrimitive)?.intOrNull ?: 0
            val totalAlbum = (detailData["total_album"] as? JsonPrimitive)?.intOrNull ?: 0
            val avatarUrl = id.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
                ?.let { "https://y.gtimg.cn/music/photo_new/T001R500x500M000$it.jpg" }

            val hotTracks = (detailData["songlist"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonObject)?.let(::parseMusicuTrack) }
            val albumData = (root["album"] as? JsonObject)?.get("data") as? JsonObject
            val albums = (albumData?.get("albumList") as? JsonArray).orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val mid = (obj["albumMid"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: (obj["albumMID"] as? JsonPrimitive)?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val alName = (obj["albumName"] as? JsonPrimitive)?.contentOrNull?.trim() ?: return@mapNotNull null
                val date = (obj["publishDate"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                val cnt = (obj["totalNum"] as? JsonPrimitive)?.intOrNull ?: 0
                ArtistAlbumItem(
                    id = mid,
                    name = alName,
                    artist = name,
                    coverUrl = "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg",
                    releaseDate = date,
                    trackCount = cnt,
                    platform = MusicPlatform.TX
                )
            }

            AppResult.Success(
                ArtistDetail(
                    id = id,
                    name = name,
                    avatarUrl = avatarUrl,
                    platform = MusicPlatform.TX,
                    songCount = maxOf(totalSong, hotTracks.size),
                    albumCount = maxOf(totalAlbum, albums.size),
                    bio = bio,
                    hotTracks = hotTracks,
                    albums = albums
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐歌手详情解析失败", e))
        }
    }

    fun parseAlbumDetailResponse(
        rawJson: String,
        fallbackId: String,
        fallbackName: String,
        fallbackArtist: String
    ): AppResult<AlbumDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐专辑响应格式异常"))
            val rootCode = (root["code"] as? JsonPrimitive)?.intOrNull ?: 0
            if (rootCode != 0) {
                return AppResult.Failure(AppError.ParseError("QQ音乐专辑响应异常 (code=$rootCode)"))
            }
            val infoObj = root["info"] as? JsonObject
            val infoCode = (infoObj?.get("code") as? JsonPrimitive)?.intOrNull ?: 0
            if (infoCode != 0) {
                return AppResult.Failure(AppError.ParseError("QQ音乐专辑信息异常 (code=$infoCode)"))
            }
            val infoData = infoObj?.get("data") as? JsonObject
            val basicInfo = infoData?.get("basicInfo") as? JsonObject
            val songData = (root["songs"] as? JsonObject)?.get("data") as? JsonObject
            val tracks = (songData?.get("songList") as? JsonArray).orEmpty().mapNotNull { el ->
                val item = el as? JsonObject ?: return@mapNotNull null
                val songInfo = (item["songInfo"] as? JsonObject) ?: item
                parseMusicuTrack(songInfo)
            }
            if (basicInfo == null && tracks.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("QQ音乐专辑数据为空"))
            }
            val id = (basicInfo?.get("albumMid") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackId
            val name = (basicInfo?.get("albumName") as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackName
            val releaseDate = (basicInfo?.get("publishDate") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val company = ((infoData?.get("company") as? JsonObject)?.get("name") as? JsonPrimitive)
                ?.contentOrNull?.trim().orEmpty()
            val bio = (basicInfo?.get("desc") as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val singerArr = ((infoData?.get("singer") as? JsonObject)?.get("singerList") as? JsonArray)
                .orEmpty().mapNotNull { it as? JsonObject }
            val artist = singerArr.mapNotNull { (it["name"] as? JsonPrimitive)?.contentOrNull?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" / ")
                .ifEmpty { fallbackArtist }
            val artistIds = singerArr.mapNotNull {
                (it["mid"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { m -> m.isNotEmpty() }
            }
            val coverUrl = id.takeIf { it.isNotEmpty() }
                ?.let { "https://y.gtimg.cn/music/photo_new/T002R500x500M000$it.jpg" }

            AppResult.Success(
                AlbumDetail(
                    id = id,
                    name = name,
                    artist = artist,
                    artistIds = artistIds,
                    coverUrl = coverUrl,
                    platform = MusicPlatform.TX,
                    releaseDate = releaseDate,
                    company = company,
                    bio = bio,
                    tracks = tracks
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐专辑详情解析失败", e))
        }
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
