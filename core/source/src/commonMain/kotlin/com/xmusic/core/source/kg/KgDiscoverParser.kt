package com.xmusic.core.source.kg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.source.SearchResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 酷狗音乐（kg）歌单广场、歌单详情与排行榜响应解析器。
 */
internal object KgDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dataObj = root["data"] as? JsonObject
                ?: return AppResult.Success(
                    SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val total = dataObj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val info = (dataObj["info"] ?: dataObj["lists"])?.jsonArray.orEmpty()

            val items = info.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["specialid"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["specialname"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val imgUrl = (obj["imgurl"] ?: obj["img"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?.replace("{size}", "400")?.ifBlank { null }
                val playCount = (obj["playcount"] ?: obj["play_count"])?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                    ?.takeIf { it > 0L }
                    ?: parsePlayCountText(obj["total_play_count"]?.jsonPrimitive?.contentOrNull)
                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = imgUrl,
                    author = (obj["nickname"] ?: obj["username"] ?: obj["author"])
                        ?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = playCount,
                    trackCount = (obj["songcount"] ?: obj["song_count"])?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["intro"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.KG
                )
            }

            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = limit,
                    hasMore = items.isNotEmpty() && page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌单搜索响应解析失败", e))
        }
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val specialDb = root["special_db"]?.jsonArray
            if (specialDb != null) {
                val items = specialDb.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj["specialid"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                    val name = obj["specialname"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                    val imgUrl = (obj["img"] ?: obj["imgurl"])?.jsonPrimitive?.contentOrNull?.trim()
                        ?.replace("{size}", "400")
                    val playCount = obj["play_count"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                        ?.takeIf { it > 0L }
                        ?: parsePlayCountText(obj["total_play_count"]?.jsonPrimitive?.contentOrNull)
                    SongListItem(
                        id = id,
                        name = name,
                        coverUrl = imgUrl,
                        author = (obj["nickname"] ?: obj["username"] ?: obj["author"])
                            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        playCount = playCount,
                        trackCount = obj["song_count"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        description = obj["intro"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        platform = MusicPlatform.KG
                    )
                }
                return AppResult.Success(
                    SongListPage(
                        items = items,
                        total = items.size,
                        page = page,
                        pageSize = limit,
                        hasMore = items.size >= 20
                    )
                )
            }

            val plist = root["plist"] as? JsonObject ?: return AppResult.Success(
                SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
            )
            val listObj = plist["list"] as? JsonObject ?: return AppResult.Success(
                SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
            )
            val total = listObj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val info = listObj["info"]?.jsonArray.orEmpty()

            val items = info.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["specialid"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["specialname"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val imgUrl = obj["imgurl"]?.jsonPrimitive?.contentOrNull?.trim()?.replace("{size}", "400")
                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = imgUrl,
                    author = obj["username"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = obj["playcount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["songcount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["intro"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.KG
                )
            }
            val pagesize = listObj["pagesize"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: limit
            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = pagesize,
                    hasMore = page * pagesize < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌单列表解析失败", e))
        }
    }

    private fun parsePlayCountText(raw: String?): Long {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return 0L
        return when {
            text.endsWith("亿") -> ((text.removeSuffix("亿").toDoubleOrNull() ?: 0.0) * 100_000_000.0).toLong()
            text.endsWith("万") -> ((text.removeSuffix("万").toDoubleOrNull() ?: 0.0) * 10_000.0).toLong()
            else -> text.toLongOrNull() ?: 0L
        }
    }

    fun parseSongListDetail(rawJson: String, listId: String): AppResult<SongListDetail> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject

            val dataObj = root["data"] as? JsonObject
            if (dataObj != null) {
                val songs = dataObj["info"]?.jsonArray.orEmpty()
                val tracks = songs.mapNotNull { el ->
                    (el as? JsonObject)?.let(::parseKgSimpleTrack)
                }
                if (tracks.isNotEmpty() || (root["errcode"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() == 0)) {
                    val info = SongListItem(
                        id = listId,
                        name = "",
                        coverUrl = null,
                        author = "",
                        playCount = 0L,
                        trackCount = dataObj["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: tracks.size,
                        description = "",
                        platform = MusicPlatform.KG
                    )
                    return AppResult.Success(
                        SongListDetail(
                            info = info,
                            tracks = tracks,
                            total = tracks.size,
                            page = 1,
                            pageSize = tracks.size.coerceAtLeast(1),
                            hasMore = false
                        )
                    )
                }
            }

            val infoObj = (root["info"] as? JsonObject)?.get("list") as? JsonObject
            val listObj = (root["list"] as? JsonObject)?.get("list") as? JsonObject
            val songs = listObj?.get("info")?.jsonArray.orEmpty()

            val tracks = songs.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseKgSimpleTrack)
            }
            val info = SongListItem(
                id = infoObj?.get("specialid")?.jsonPrimitive?.contentOrNull ?: listId,
                name = infoObj?.get("specialname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                coverUrl = infoObj?.get("imgurl")?.jsonPrimitive?.contentOrNull?.trim()?.replace("{size}", "400"),
                author = infoObj?.get("nickname")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                playCount = infoObj?.get("playcount")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                trackCount = tracks.size,
                description = infoObj?.get("intro")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                platform = MusicPlatform.KG
            )
            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = tracks.size,
                    page = 1,
                    pageSize = tracks.size.coerceAtLeast(1),
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗歌单详情解析失败", e))
        }
    }

    fun parseLeaderboardTracks(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val errorCode = root["errcode"]?.jsonPrimitive?.contentOrNull
                ?: return AppResult.Failure(AppError.ParseError("酷狗榜单响应缺少状态码"))
            if (errorCode != "0") {
                return AppResult.Failure(AppError.Network("酷狗榜单接口返回错误（$errorCode）"))
            }
            val data = root["data"] as? JsonObject
            val list = data?.get("info")?.jsonArray
                ?: return AppResult.Failure(AppError.ParseError("酷狗榜单响应缺少曲目列表"))
            val total = data["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: list.size
            val tracks = list.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseKgRankTrack)
            }
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = total,
                    page = page,
                    pageSize = limit,
                    hasMore = list.isNotEmpty() && page.toLong() * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗排行榜曲目解析失败", e))
        }
    }

    private fun parseKgRankTrack(obj: JsonObject): Track? {
        val songName = obj["songname"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }
        val track = parseKgSimpleTrack(obj, songName) ?: return null
        val artists = (obj["authors"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("author_name")?.jsonPrimitive?.contentOrNull }
            .filter { it.isNotBlank() }
        val hasHiRes = (obj["filesize_high"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0) > 0
        return track.copy(
            artist = artists.joinToString(" / ").ifEmpty { track.artist },
            availableQualities = if (hasHiRes) track.availableQualities + AudioQuality.FLAC_24BIT
                else track.availableQualities,
            extra = mapOf("hash" to track.songMid)
        )
    }

    private fun parseKgSimpleTrack(obj: JsonObject, title: String? = null): Track? {
        val hash = obj["hash"]?.jsonPrimitive?.contentOrNull?.trim() ?: return null
        if (hash.isEmpty()) return null
        val filename = obj["filename"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val parts = filename.split(" - ", limit = 2)
        val artist = if (parts.size == 2) parts[0].trim() else ""
        val songName = (title ?: if (parts.size == 2) parts[1].trim() else filename).ifEmpty { return null }
        val durationSec = obj["duration"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val albumName = obj["remark"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawCover = (obj["album_sizable_cover"] ?: obj["img"])?.jsonPrimitive?.contentOrNull?.trim()
        val coverUrl = rawCover?.replace("{size}", "400")?.ifBlank { null }

        val qualities = buildList {
            add(AudioQuality.STANDARD_128K)
            if ((obj["320filesize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.HIGH_320K)
            }
            if ((obj["sqfilesize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L) > 0) {
                add(AudioQuality.FLAC)
            }
        }
        return Track(
            id = "kg_$hash",
            songMid = hash,
            name = songName,
            artist = artist,
            album = albumName,
            durationMs = durationSec * 1000L,
            coverUrl = coverUrl,
            platform = MusicPlatform.KG,
            availableQualities = qualities
        )
    }
}
