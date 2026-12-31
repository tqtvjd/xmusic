package com.xmusic.core.source.mg

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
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
 * 咪咕音乐（mg）歌单广场、歌单详情与排行榜响应解析器。
 */
internal object MgDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val newData = root["songListResultData"] as? JsonObject
            if (newData != null) {
                val total = newData["totalCount"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val listArr = newData["result"]?.jsonArray.orEmpty()
                val items = listArr.mapNotNull { el ->
                    val obj = el as? JsonObject ?: return@mapNotNull null
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    val rawCover = (obj["musicListPicUrl"] ?: obj["img"] ?: obj["imageUrl"])
                        ?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val coverUrl = when {
                        rawCover == null -> null
                        rawCover.startsWith("//") -> "https:$rawCover"
                        rawCover.startsWith("http") -> rawCover
                        else -> "https://d.musicapp.migu.cn$rawCover"
                    }
                    val playCount = (obj["playNum"] ?: obj["playCount"])
                        ?.jsonPrimitive?.contentOrNull?.let { raw -> raw.toLongOrNull() ?: parsePlayCountText(raw) } ?: 0L
                    val trackCount = (obj["musicNum"] ?: obj["songCount"])
                        ?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                    SongListItem(
                        id = id,
                        name = name,
                        coverUrl = coverUrl,
                        author = (obj["userName"] ?: obj["ownerName"] ?: obj["nickname"])
                            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        playCount = playCount,
                        trackCount = trackCount,
                        description = (obj["intro"] ?: obj["description"])?.jsonPrimitive?.contentOrNull
                            ?.trim().orEmpty(),
                        platform = MusicPlatform.MG
                    )
                }
                val rawCount = listArr.size
                val resolvedTotal = total.coerceAtLeast(rawCount)
                val hasMore = page * limit < resolvedTotal
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = items.size,
                    hasMore = hasMore,
                    errorMessage = "咪咕歌单搜索结果异常"
                ) {
                    SongListPage(
                        items = items,
                        total = resolvedTotal,
                        page = page,
                        pageSize = limit,
                        hasMore = hasMore
                    )
                }
            }
            val total = root["pgt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?.let { it * limit }
                ?: root["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: 0
            val totalPages = root["pgt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val listArr = (root["songLists"] ?: (root["data"] as? JsonObject)?.get("list"))
                ?.jsonArray.orEmpty()

            val items = listArr.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                val rawImg = (obj["img"] ?: obj["imageUrl"])?.jsonPrimitive?.contentOrNull?.trim()
                val coverUrl = when {
                    rawImg.isNullOrBlank() -> null
                    rawImg.startsWith("//") -> "https:$rawImg"
                    else -> rawImg
                }
                val playCount = (obj["playNum"] ?: obj["playCount"])?.jsonPrimitive?.contentOrNull?.let { raw ->
                    raw.toLongOrNull() ?: parsePlayCountText(raw)
                } ?: 0L
                val trackCount = (obj["musicNum"] ?: obj["songCount"])?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = coverUrl,
                    author = (obj["userName"] ?: obj["author"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    playCount = playCount,
                    trackCount = trackCount,
                    description = (obj["intro"] ?: obj["desc"])?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.MG
                )
            }

            val rawCount = listArr.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = when {
                rawCount == 0 -> false
                totalPages > 0 -> page < totalPages
                total > 0 -> page * limit < resolvedTotal
                else -> false
            }
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "咪咕歌单搜索结果异常"
            ) {
                SongListPage(
                    items = items,
                    total = resolvedTotal,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕歌单搜索响应解析失败", e))
        }
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val dataObj = root["data"] as? JsonObject

            // 1. 按标签筛选返回: data.contentItemList[].itemList[]
            val contentItemList = dataObj?.get("contentItemList")?.jsonArray
            if (contentItemList != null) {
                val rawItems = contentItemList
                    .asSequence()
                    .mapNotNull { it as? JsonObject }
                    .flatMap { it["itemList"]?.jsonArray.orEmpty().asSequence() }
                    .mapNotNull { it as? JsonObject }
                    .toList()
                val items = rawItems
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
                val hasMore = !dataObj["nextPageUrl"]?.jsonPrimitive?.contentOrNull.isNullOrBlank()
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawItems.size,
                    parsedCount = items.size,
                    hasMore = hasMore,
                    errorMessage = "咪咕歌单列表异常"
                ) {
                    SongListPage(
                        items = items,
                        total = rawItems.size,
                        page = page,
                        pageSize = limit,
                        hasMore = hasMore
                    )
                }
            }

            // 2. 推荐歌单广场返回: data.contents 递归树
            val contents = dataObj?.get("contents")?.jsonArray
            if (contents != null) {
                val collected = mutableListOf<SongListItem>()
                val rawCount = collectRecommendSongLists(contents, collected)
                val items = collected.distinctBy { it.id }
                val hasMore = rawCount > 0
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = items.size,
                    hasMore = hasMore,
                    errorMessage = "咪咕推荐歌单列表异常"
                ) {
                    SongListPage(
                        items = items,
                        total = rawCount,
                        page = page,
                        pageSize = limit,
                        hasMore = hasMore
                    )
                }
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
            val rawCount = playlists.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = page * limit < resolvedTotal
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "咪咕歌单列表异常"
            ) {
                SongListPage(
                    items = items,
                    total = resolvedTotal,
                    page = page,
                    pageSize = limit,
                    hasMore = hasMore
                )
            }
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕歌单列表解析失败", e))
        }
    }

    private fun collectRecommendSongLists(
        array: kotlinx.serialization.json.JsonArray,
        out: MutableList<SongListItem>
    ): Int {
        var rawCount = 0
        array.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val resType = obj["resType"]?.jsonPrimitive?.contentOrNull
            val view = obj["view"]?.jsonPrimitive?.contentOrNull
            if (resType == "2021" || view == "ZJ-SongList-Item") {
                rawCount++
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
                rawCount += collectRecommendSongLists(nested, out)
            }
        }
        return rawCount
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
                (el as? JsonObject)?.let { MgResponseParser.parseDiscoverTrack(it, requireSongId = false) }
            }
            if (songList.isNotEmpty() && tracks.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("咪咕歌单详情曲目异常"))
            }
            val totalCount = (dataObj?.get("totalCount")?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0)
                .coerceAtLeast(songList.size)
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
            val code = root.text("code")
                ?: return AppResult.Failure(AppError.ParseError("咪咕排行榜响应缺少状态码"))
            if (code != "000000") {
                return AppResult.Failure(AppError.Network("咪咕排行榜接口返回错误（$code）"))
            }
            val contents = (root["columnInfo"] as? JsonObject)?.get("contents") as? JsonArray
                ?: return AppResult.Failure(AppError.ParseError("咪咕排行榜响应缺少曲目列表"))
            val tracks = contents.mapNotNull { entry ->
                val song = (entry as? JsonObject)?.get("objectInfo") as? JsonObject
                song?.let { MgResponseParser.parseDiscoverTrack(it, requireSongId = true) }
            }.distinctBy { it.id }

            if (contents.isNotEmpty() && tracks.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("榜单中没有可识别的曲目"))
            }
            // 接口一次返回整个榜单，按调用方要求在本地分页。
            val offset = (page.toLong() - 1).coerceAtLeast(0) * limit
            val start = offset.coerceAtMost(tracks.size.toLong()).toInt()
            val end = (offset + limit).coerceAtMost(tracks.size.toLong()).toInt()
            AppResult.Success(
                SearchResult(
                    tracks = tracks.subList(start, end),
                    total = tracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = end < tracks.size
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕排行榜曲目解析失败", e))
        }
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}
