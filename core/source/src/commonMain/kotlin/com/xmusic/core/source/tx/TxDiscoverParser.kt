package com.xmusic.core.source.tx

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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * QQ音乐（tx）歌单广场、歌单详情与排行榜响应解析器。
 */
internal object TxDiscoverParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseSearchSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val data = (root["req_0"] as? JsonObject)?.get("data") as? JsonObject
                ?: return AppResult.Success(
                    SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )
            val meta = data["meta"] as? JsonObject
            val total = meta?.get("sum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: meta?.get("estimate_sum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: 0
            val body = data["body"] as? JsonObject
            val mobileList = body?.get("item_songlist")?.jsonArray
            val songlistObj = body?.get("songlist") as? JsonObject
            val rawList = mobileList ?: songlistObj?.get("list")?.jsonArray.orEmpty()

            val items = rawList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = (obj["dissid"] ?: obj["tid"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val rawName = (obj["dissname"] ?: obj["title"])?.jsonPrimitive?.contentOrNull.orEmpty()
                val name = stripHtmlTags(rawName).trim()
                if (name.isEmpty()) return@mapNotNull null
                val creatorObj = obj["creator"] as? JsonObject
                val author = stripHtmlTags(
                    creatorObj?.get("name")?.jsonPrimitive?.contentOrNull
                        ?: creatorObj?.get("nick")?.jsonPrimitive?.contentOrNull
                        ?: obj["nickname"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                ).trim()
                val coverUrl = (obj["imgurl"] ?: obj["cover_url_big"] ?: obj["cover"] ?: obj["logo"])
                    ?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { null }
                val playCount = (obj["listennum"] ?: obj["listen_num"] ?: obj["access_num"])
                    ?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                val trackCount = (obj["song_count"] ?: obj["songnum"])
                    ?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val desc = stripHtmlTags(
                    (obj["introduction"] ?: obj["desc"] ?: obj["description"] ?: obj["subhead"])
                        ?.jsonPrimitive?.contentOrNull.orEmpty()
                ).trim()

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = coverUrl,
                    author = author,
                    playCount = playCount,
                    trackCount = trackCount,
                    description = desc,
                    platform = MusicPlatform.TX
                )
            }

            val rawCount = rawList.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val nextPageFlag = meta?.get("nextpage")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
            val hasMore = when {
                rawCount == 0 -> false
                nextPageFlag != null -> nextPageFlag > 0
                total > 0 -> page * limit < resolvedTotal
                else -> rawCount >= limit
            }
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "QQ音乐歌单搜索结果异常"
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
            AppResult.Failure(AppError.ParseError("QQ音乐歌单搜索响应解析失败", e))
        }
    }

    private val htmlTagRegex = Regex("<[^>]+>")
    private val htmlBrRegex = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)

    private fun decodeHtmlEntities(text: String): String =
        text.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")

    private fun stripHtmlTags(text: String): String =
        decodeHtmlEntities(text.replace(htmlTagRegex, ""))

    private fun decodeDescText(text: String): String =
        decodeHtmlEntities(text.replace(htmlBrRegex, "\n"))

    private fun parseSquareBasicItem(basic: JsonObject): SongListItem? {
        val id = basic["tid"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val name = decodeHtmlEntities(basic["title"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
            .takeIf { it.isNotEmpty() } ?: return null
        val coverObj = basic["cover"] as? JsonObject
        val coverUrl = listOf("medium_url", "big_url", "default_url").firstNotNullOfOrNull { key ->
            coverObj?.get(key)?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        }
        val author = decodeHtmlEntities(
            (basic["creator"] as? JsonObject)?.get("nick")?.jsonPrimitive?.contentOrNull.orEmpty()
        ).trim()
        val playCount = basic["play_cnt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val trackCount = basic["song_cnt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
        val description = decodeDescText(basic["desc"]?.jsonPrimitive?.contentOrNull.orEmpty()).trim()
        return SongListItem(
            id = id,
            name = name,
            coverUrl = coverUrl,
            author = author,
            playCount = playCount,
            trackCount = trackCount,
            description = description,
            platform = MusicPlatform.TX
        )
    }

    fun parseSongLists(rawJson: String, page: Int, limit: Int): AppResult<SongListPage> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val rootCode = root["code"]?.jsonPrimitive?.intOrNull
            if (rootCode != null && rootCode != 0) {
                return AppResult.Failure(AppError.Network("QQ音乐歌单接口返回错误 (code=$rootCode)"))
            }

            val playlistObj = root["playlist"] as? JsonObject
            val playlistCode = playlistObj?.get("code")?.jsonPrimitive?.intOrNull
            if (playlistCode != null && playlistCode != 0) {
                return AppResult.Failure(AppError.Network("QQ音乐歌单接口返回错误 (code=$playlistCode)"))
            }

            val playlistData = playlistObj?.get("data") as? JsonObject

            val feedRsp = playlistData?.get("FeedRsp") as? JsonObject
            if (feedRsp != null) {
                val rawList = (feedRsp["List"] as? JsonArray).orEmpty()
                val items = rawList.mapNotNull { element ->
                    val playlist = (element as? JsonObject)?.get("Playlist") as? JsonObject
                        ?: return@mapNotNull null
                    val basic = playlist["basic"] as? JsonObject ?: return@mapNotNull null
                    parseSquareBasicItem(basic)
                }
                val rawCount = rawList.size
                val fromLimit = feedRsp["FromLimit"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val resolvedTotal = fromLimit.coerceAtLeast(rawCount)
                val hasMoreFlag = feedRsp["HasMore"]?.jsonPrimitive?.booleanOrNull
                val hasMore = when {
                    rawCount == 0 -> false
                    hasMoreFlag != null -> hasMoreFlag && (fromLimit == 0 || page * limit < resolvedTotal)
                    fromLimit > 0 -> page * limit < resolvedTotal
                    else -> rawCount >= limit
                }
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = items.size,
                    hasMore = hasMore,
                    errorMessage = "QQ音乐歌单列表异常"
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

            val content = playlistData?.get("content") as? JsonObject
            if (content != null) {
                val rawList = (content["v_item"] as? JsonArray).orEmpty()
                val items = rawList.mapNotNull { element ->
                    val basic = (element as? JsonObject)?.get("basic") as? JsonObject
                        ?: return@mapNotNull null
                    parseSquareBasicItem(basic)
                }
                val rawCount = rawList.size
                val total = content["total_cnt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
                val resolvedTotal = total.coerceAtLeast(rawCount)
                val hasMore = rawCount > 0 && (if (total > 0) page * limit < resolvedTotal else rawCount >= limit)
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = items.size,
                    hasMore = hasMore,
                    errorMessage = "QQ音乐歌单列表异常"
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

            val recomData = (root["recomPlaylist"] as? JsonObject)?.get("data") as? JsonObject
            val vHot = recomData?.get("v_hot")?.jsonArray
            if (vHot != null) {
                val hotItems = vHot.mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val id = (obj["content_id"] ?: obj["tid"] ?: obj["dissid"])
                        ?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                    val name = (obj["title"] ?: obj["dissname"])
                        ?.jsonPrimitive?.contentOrNull?.trim() ?: return@mapNotNull null
                    val coverUrl = (obj["cover"] ?: obj["cover_url_big"] ?: obj["imgurl"])
                        ?.jsonPrimitive?.contentOrNull?.trim()
                    val playCount = (obj["listen_num"] ?: obj["access_num"])
                        ?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                    SongListItem(
                        id = id,
                        name = name,
                        coverUrl = coverUrl,
                        author = (obj["username"] ?: obj["nick"])
                            ?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        playCount = playCount,
                        trackCount = 0,
                        description = obj["rcmdcontent"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        platform = MusicPlatform.TX
                    )
                }
                val rawCount = vHot.size
                return MetadataNormalizer.checkedParsedPage(
                    rawCount = rawCount,
                    parsedCount = hotItems.size,
                    hasMore = false,
                    errorMessage = "QQ音乐推荐歌单异常"
                ) {
                    SongListPage(
                        items = hotItems,
                        total = rawCount,
                        page = page,
                        pageSize = hotItems.size.coerceAtLeast(1),
                        hasMore = false
                    )
                }
            }

            val data = (root["playlist"] as? JsonObject)?.get("data") as? JsonObject
                ?: (root["req_0"] as? JsonObject)?.get("data") as? JsonObject
                ?: return AppResult.Success(
                    SongListPage(items = emptyList(), total = 0, page = page, pageSize = limit, hasMore = false)
                )

            val total = data["total"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            val rawList = (data["v_playlist"] ?: data["list"])?.jsonArray.orEmpty()

            val items = rawList.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = (obj["tid"] ?: obj["dissid"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val name = (obj["title"] ?: obj["dissname"])?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@mapNotNull null
                val creatorNick = (obj["creator_info"] as? JsonObject)
                    ?.get("nick")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val coverUrl = (obj["cover_url_big"] ?: obj["cover_url_medium"] ?: obj["imgurl"])
                    ?.jsonPrimitive?.contentOrNull?.trim()
                val playCount = (obj["access_num"] ?: obj["listennum"])
                    ?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                val songIdsSize = obj["song_ids"]?.jsonArray?.size ?: 0

                SongListItem(
                    id = id,
                    name = name,
                    coverUrl = coverUrl,
                    author = creatorNick,
                    playCount = playCount,
                    trackCount = songIdsSize,
                    description = obj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    platform = MusicPlatform.TX
                )
            }

            val rawCount = rawList.size
            val resolvedTotal = total.coerceAtLeast(rawCount)
            val hasMore = rawCount >= limit && (total == 0 || page * limit < resolvedTotal)
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = items.size,
                hasMore = hasMore,
                errorMessage = "QQ音乐歌单列表异常"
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
            AppResult.Failure(AppError.ParseError("QQ音乐歌单列表解析失败", e))
        }
    }

    fun parseSongListDetail(rawJson: String, listId: String): AppResult<SongListDetail> {
        return try {
            val cleaned = unwrapJsonp(rawJson)
            val root = json.parseToJsonElement(cleaned).jsonObject

            val musicuData = (root["req_0"] as? JsonObject)?.get("data") as? JsonObject
            if (musicuData != null) {
                val dirInfo = musicuData["dirinfo"] as? JsonObject
                val rawSongList = musicuData["songlist"]?.jsonArray.orEmpty()
                val tracks = rawSongList.mapNotNull { element ->
                    (element as? JsonObject)?.let(TxResponseParser::parseMusicuTrack)
                }
                val declaredSongNum = dirInfo?.get("songnum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                if ((rawSongList.isNotEmpty() || (declaredSongNum ?: 0) > 0) && tracks.isEmpty()) {
                    return AppResult.Failure(AppError.ParseError("QQ音乐歌单详情曲目异常"))
                }
                if (dirInfo != null || tracks.isNotEmpty()) {
                    val total = (declaredSongNum ?: tracks.size).coerceAtLeast(rawSongList.size)
                    val info = SongListItem(
                        id = dirInfo?.get("id")?.jsonPrimitive?.contentOrNull?.trim() ?: listId,
                        name = dirInfo?.get("title")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        coverUrl = dirInfo?.get("picurl")?.jsonPrimitive?.contentOrNull?.trim(),
                        author = dirInfo?.get("host_nick")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        playCount = dirInfo?.get("listennum")?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                        trackCount = total,
                        description = dirInfo?.get("desc")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                        platform = MusicPlatform.TX
                    )
                    return AppResult.Success(
                        SongListDetail(
                            info = info,
                            tracks = tracks,
                            total = total,
                            page = 1,
                            pageSize = tracks.size.coerceAtLeast(1),
                            hasMore = false
                        )
                    )
                }
            }

            val cdObj = root["cdlist"]?.jsonArray?.firstOrNull() as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐歌单详情为空"))

            val rawCdSongs = cdObj["songlist"]?.jsonArray.orEmpty()
            val tracks = rawCdSongs.mapNotNull { element ->
                (element as? JsonObject)?.let(TxResponseParser::parseMusicuTrack)
            }
            if (rawCdSongs.isNotEmpty() && tracks.isEmpty()) {
                return AppResult.Failure(AppError.ParseError("QQ音乐歌单详情曲目异常"))
            }
            val total = rawCdSongs.size.coerceAtLeast(tracks.size)
            val info = SongListItem(
                id = cdObj["dissid"]?.jsonPrimitive?.contentOrNull ?: listId,
                name = cdObj["dissname"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                coverUrl = cdObj["logo"]?.jsonPrimitive?.contentOrNull?.trim(),
                author = cdObj["nickname"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                playCount = cdObj["visitnum"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
                trackCount = total,
                description = cdObj["desc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                platform = MusicPlatform.TX
            )
            AppResult.Success(
                SongListDetail(
                    info = info,
                    tracks = tracks,
                    total = total,
                    page = 1,
                    pageSize = tracks.size.coerceAtLeast(1),
                    hasMore = false
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐歌单详情解析失败", e))
        }
    }

    private fun unwrapJsonp(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) return trimmed
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace >= 0 && lastBrace > firstBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else {
            trimmed
        }
    }

    fun parseLeaderboardTracks(rawJson: String, page: Int, limit: Int): AppResult<SearchResult> {
        return try {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val data = (root["detail"] as? JsonObject)?.get("data") as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("榜单响应缺少详情"))
            val songInfoList = data["songInfoList"]?.jsonArray
                ?: return AppResult.Failure(AppError.ParseError("榜单曲目列表字段缺失"))
            val rawCount = songInfoList.size
            val total = ((data["data"] as? JsonObject)?.get("totalNum")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                ?: 0).coerceAtLeast(rawCount)
            val tracks = songInfoList.mapNotNull { element ->
                (element as? JsonObject)?.let(TxResponseParser::parseMusicuTrack)
            }
            val hasMore = page * limit < total
            MetadataNormalizer.checkedParsedPage(
                rawCount = rawCount,
                parsedCount = tracks.size,
                hasMore = hasMore,
                errorMessage = "QQ音乐排行榜曲目异常"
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
            AppResult.Failure(AppError.ParseError("QQ音乐排行榜曲目解析失败", e))
        }
    }
}
