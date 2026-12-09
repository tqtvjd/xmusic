package com.xmusic.core.source.mg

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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 咪咕音乐（mg）歌单广场、歌单详情与排行榜响应解析器。
 */
internal object MgDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dataObj = root["data"] as? JsonObject

            // 1. 按标签筛选返回: data.contentItemList[].itemList[]
            val contentItemList = dataObj?.get("contentItemList")?.jsonArray
            if (contentItemList != null) {
                val items = contentItemList
                    .asSequence()
                    .mapNotNull { it as? JsonObject }
                    .flatMap { it["itemList"]?.jsonArray.orEmpty().asSequence() }
                    .mapNotNull { it as? JsonObject }
                    .mapNotNull { obj ->
                        val actionUrl = obj["actionUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val id = extractIdFromAction(actionUrl) ?: return@mapNotNull null
                        val name = obj["title"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                        val playCountText = (obj["barList"]?.jsonArray?.firstOrNull() as? JsonObject)
                            ?.get("title")?.jsonPrimitive?.contentOrNull
                        SongListItem(
                            id = id,
                            name = name,
                            coverUrl = obj["imageUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                            author = obj["subTitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                            playCount = parsePlayCountText(playCountText),
                            trackCount = 0,
                            description = "",
                            platform = MusicPlatform.MG
                        )
                    }
                    .distinctBy { it.id }
                    .toList()
                val hasMore = !dataObj["nextPageUrl"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                return AppResult.Success(
                    SongListPage(
                        items = items,
                        total = items.size,
                        page = page,
                        pageSize = limit,
                        hasMore = hasMore
                    )
                )
            }

            // 2. 推荐歌单广场返回: data.contents 递归树
            val contents = dataObj?.get("contents")?.jsonArray
            if (contents != null) {
                val collected = mutableListOf<SongListItem>()
                collectRecommendSongLists(contents, collected)
                val items = collected.distinctBy { it.id }
                return AppResult.Success(
                    SongListPage(
                        items = items,
                        total = items.size,
                        page = page,
                        pageSize = limit,
                        hasMore = items.isNotEmpty()
                    )
                )
            }

            // 3. 兼容旧版 retMsg.playlist 结构
            val msgObj = root["retMsg"] as? JsonObject ?: return AppResult.Success(
                SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
            )
            val total = msgObj["countSize"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val playlists = msgObj["playlist"]?.jsonArray.orEmpty()
            val items = playlists.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["playListId"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["playListName"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = obj["image"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                    author = obj["createName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = obj["playCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                    trackCount = obj["contentCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                    description = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.MG
                )
            }
            AppResult.Success(
                SongListPage(
                    items = items,
                    total = total.coerceAtLeast(items.size),
                    page = page,
                    pageSize = limit,
                    hasMore = page * limit < total
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕歌单列表解析失败", e))
        }
    }

    private fun collectRecommendSongLists(
        array: kotlinx.serialization.json.JsonArray,
        out: MutableList<SongListItem>
    ) {
        array.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val resType = obj["resType"]?.jsonPrimitive?.contentOrNull
            val view = obj["view"]?.jsonPrimitive?.contentOrNull
            if (resType == "2021" || view == "ZJ-SongList-Item") {
                val id = obj["resId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: extractIdFromAction(obj["action"]?.jsonPrimitive?.contentOrNull.orEmpty())
                val name = obj["txt"]?.jsonPrimitive?.contentOrNull?.trim()
                if (!id.isNullOrEmpty() && !name.isNullOrEmpty()) {
                    out += SongListItem(
                        id = id,
                        name = name,
                        coverUrl = obj["img"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                        author = obj["txt3"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        playCount = parsePlayCountText(obj["txt4"]?.jsonPrimitive?.contentOrNull),
                        trackCount = 0,
                        description = obj["txt2"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        platform = MusicPlatform.MG
                    )
                }
            }
            val nested = obj["contents"]?.jsonArray
            if (nested != null) {
                collectRecommendSongLists(nested, out)
            }
        }
    }

    private fun extractIdFromAction(action: String): String? {
        val idx = action.indexOf("id=")
        if (idx < 0) return null
        return action.substring(idx + 3).substringBefore('&').trim().ifEmpty { null }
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
            val songList = dataObj?.get("songList")?.jsonArray ?: root["contentList"]?.jsonArray.orEmpty()
            val tracks = songList.mapNotNull { el ->
                (el as? JsonObject)?.let(::parseDetailTrack)
            }
            val totalCount = dataObj?.get("totalCount")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: tracks.size
            val info = SongListItem(
                id = root["playListId"]?.jsonPrimitive?.contentOrNull ?: listId,
                name = root["playListName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                coverUrl = root["image"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null },
                author = root["createName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                playCount = root["playCount"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                trackCount = totalCount,
                description = root["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                platform = MusicPlatform.MG
            )
            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = totalCount,
                    page = 1,
                    pageSize = tracks.size.coerceAtLeast(1),
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕歌单详情解析失败", e))
        }
    }

    fun parseLeaderboardTracks(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val list = root["result"]?.jsonObject?.get("results")?.jsonArray
                ?: root["songs"]?.jsonArray
                ?: return AppResult.Success(
                    SearchResult(tracks = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val tracks = list.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val songData = (obj["songData"] as? JsonObject) ?: obj
                parseDetailTrack(songData)
            }
            AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = tracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕排行榜曲目解析失败", e))
        }
    }

    private fun parseDetailTrack(obj: JsonObject): Track? {
        val copyrightId = obj["copyrightId"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["songId"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: obj["contentId"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        if (copyrightId.isEmpty()) return null

        val name = (obj["songName"] ?: obj["contentName"])?.jsonPrimitive?.contentOrNull?.trim()
            ?: return null
        val artist = (obj["singerName"] ?: obj["artists"])?.jsonPrimitive?.contentOrNull?.trim()
            ?.replace(",", " / ")
            .orEmpty()
        val albumName = obj["albumName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val coverUrl = (obj["picM"] ?: obj["picL"] ?: obj["cover"])
            ?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }

        return Track(
            id = "mg_$copyrightId",
            songMid = copyrightId,
            name = name,
            artist = artist,
            album = albumName,
            durationMs = 0L,
            coverUrl = coverUrl,
            platform = MusicPlatform.MG,
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC)
        )
    }
}
