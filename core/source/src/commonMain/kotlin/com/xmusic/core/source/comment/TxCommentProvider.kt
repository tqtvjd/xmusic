package com.xmusic.core.source.comment

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentItem
import com.xmusic.core.model.CommentPage
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * QQ音乐（tx）公开评论适配器：统一走 HTTPS `musicu.fcg`（支持热评与最新评论）。
 */
class TxCommentProvider(
    private val httpClient: NetworkHttpClient
) : TrackCommentProvider {

    override val platform: MusicPlatform = MusicPlatform.TX

    override val supportsReplies: Boolean = true

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val songIdMutex = Mutex()
    private val songIdCache = LinkedHashMap<String, String>()
    private val inFlightResolves = mutableMapOf<String, CompletableDeferred<String?>>()

    override suspend fun getComments(
        track: Track,
        sort: CommentSort,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        val numericSongId = resolveNumericSongId(track)
            ?: return AppResult.Failure(AppError.UnsupportedAction("未能获取 QQ 音乐数字歌曲 ID"))

        val (page, lastSeqNo) = parseCursor(cursor)
        val safeLimit = limit.coerceIn(1, 50)
        val method = when (sort) {
            CommentSort.HOT -> "GetHotCommentList"
            CommentSort.NEW -> "GetNewCommentList"
        }

        val payload = buildJsonObject {
            putJsonObject("comm") {
                put("cv", 4747474)
                put("ct", 24)
                put("format", "json")
                put("inCharset", "utf-8")
                put("outCharset", "utf-8")
                put("notice", 0)
                put("platform", "yqq.json")
                put("needNewCode", 1)
                put("uin", 0)
            }
            putJsonObject("req") {
                put("module", "music.globalComment.CommentRead")
                put("method", method)
                putJsonObject("param") {
                    put("BizType", 1)
                    put("BizId", numericSongId)
                    put("LastCommentSeqNo", lastSeqNo)
                    put("PageSize", safeLimit)
                    put("PageNum", page - 1)
                    if (sort == CommentSort.HOT) {
                        put("HotType", 1)
                    } else {
                        put("FromCommentId", "")
                    }
                    put("WithAirborne", 0)
                    put("PicEnable", 1)
                }
            }
        }.toString()

        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Referer" to "https://y.qq.com/",
                "Origin" to "https://y.qq.com",
                "User-Agent" to DEFAULT_UA
            ),
            body = payload
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐评论请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    parseResponse(response.data.body, sort, page, safeLimit)
                }
            }
        }
    }

    override suspend fun getReplies(
        track: Track,
        rootCommentId: String,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        val numericSongId = resolveNumericSongId(track)
            ?: return AppResult.Failure(AppError.UnsupportedAction("未能获取 QQ 音乐数字歌曲 ID"))
        val cleanRootId = rootCommentId.trim()
        if (cleanRootId.isEmpty()) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少主评论 ID"))
        }
        val (page, lastSeqNo) = parseCursor(cursor)
        val safeLimit = limit.coerceIn(1, 50)

        val payload = buildJsonObject {
            putJsonObject("comm") {
                put("cv", 4747474)
                put("ct", 24)
                put("format", "json")
                put("inCharset", "utf-8")
                put("outCharset", "utf-8")
                put("notice", 0)
                put("platform", "yqq.json")
                put("needNewCode", 1)
                put("uin", 0)
            }
            putJsonObject("req") {
                put("module", "music.globalComment.CommentRead")
                put("method", "GetReplyCommentList")
                putJsonObject("param") {
                    put("BizType", 1)
                    put("BizId", numericSongId)
                    put("RootCmId", cleanRootId)
                    put("LastCommentSeqNo", lastSeqNo)
                    put("PageSize", safeLimit)
                    put("PageNum", page - 1)
                    put("PicEnable", 1)
                }
            }
        }.toString()

        val request = HttpRequestSpec(
            url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
            method = "POST",
            headers = mapOf(
                "Content-Type" to "application/json",
                "Referer" to "https://y.qq.com/",
                "Origin" to "https://y.qq.com",
                "User-Agent" to DEFAULT_UA
            ),
            body = payload
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "QQ音乐回复请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    parseRepliesResponse(response.data.body, page, safeLimit)
                }
            }
        }
    }

    internal fun parseRepliesResponse(
        rawJson: String,
        page: Int,
        limit: Int
    ): AppResult<CommentPage> {
        return try {
            val root = CommentJson.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐回复响应格式异常"))
            val rootCode = root.intOrNull("code") ?: -1
            val reqObj = root.objOrNull("req")
            val reqCode = reqObj?.intOrNull("code") ?: -1
            if (rootCode != 0 || reqCode != 0) {
                return AppResult.Failure(AppError.ParseError("QQ音乐回复响应异常 (code=$rootCode/$reqCode)"))
            }
            val commentListObj = reqObj?.objOrNull("data")?.objOrNull("CommentList")
                ?: return AppResult.Success(
                    CommentPage(MusicPlatform.TX, CommentSort.HOT, emptyList(), totalCount = 0, hasMore = false)
                )
            val rawComments = commentListObj.arrOrNull("Comments").orEmpty()
            val items = rawComments.mapNotNull { el -> (el as? JsonObject)?.let(::parseSubComment) }
            val rawTotal = commentListObj.intOrNull("Total")
            val total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
            val lastSeqNo = rawComments.lastOrNull()
                ?.let { (it as? JsonObject)?.strOrNull("SeqNo") }
                ?.trim()
                .orEmpty()
            val hasMore = when {
                total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                total == 0 -> false
                else -> rawComments.size >= limit && items.isNotEmpty()
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.TX,
                    sort = CommentSort.HOT,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) encodeCursor(page + 1, lastSeqNo) else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐回复解析失败：${e.message}", e))
        }
    }

    internal fun parseResponse(
        rawJson: String,
        sort: CommentSort,
        page: Int,
        limit: Int
    ): AppResult<CommentPage> {
        return try {
            val root = CommentJson.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("QQ音乐评论响应格式异常"))
            val rootCode = root.intOrNull("code") ?: -1
            val reqObj = root.objOrNull("req")
            val reqCode = reqObj?.intOrNull("code") ?: -1
            if (rootCode != 0 || reqCode != 0) {
                return AppResult.Failure(AppError.ParseError("QQ音乐评论响应异常 (code=$rootCode/$reqCode)"))
            }
            val commentListObj = reqObj?.objOrNull("data")?.objOrNull("CommentList")
                ?: return AppResult.Success(
                    CommentPage(MusicPlatform.TX, sort, emptyList(), totalCount = 0, nextCursor = null, hasMore = false)
                )
            val rawComments = commentListObj.arrOrNull("Comments").orEmpty()
            val items = rawComments.mapNotNull { el -> (el as? JsonObject)?.let(::parseCommentItem) }
            val rawTotal = commentListObj.intOrNull("Total")
            val total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
            val lastSeqNo = rawComments.lastOrNull()
                ?.let { (it as? JsonObject)?.strOrNull("SeqNo") }
                ?.trim()
                .orEmpty()
            val hasMore = when {
                total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                total == 0 -> false
                else -> rawComments.size >= limit && items.isNotEmpty()
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.TX,
                    sort = sort,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) encodeCursor(page + 1, lastSeqNo) else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("QQ音乐评论解析失败：${e.message}", e))
        }
    }

    private fun parseCursor(cursor: String?): Pair<Int, String> {
        if (cursor.isNullOrBlank()) return 1 to ""
        val sep = cursor.indexOf('|')
        return if (sep >= 0) {
            val page = cursor.substring(0, sep).toIntOrNull()?.coerceAtLeast(1) ?: 1
            val seq = cursor.substring(sep + 1).trim()
            page to seq
        } else {
            (cursor.toIntOrNull()?.coerceAtLeast(1) ?: 1) to ""
        }
    }

    private fun encodeCursor(nextPage: Int, lastSeqNo: String): String =
        if (lastSeqNo.isNotBlank()) "$nextPage|$lastSeqNo" else nextPage.toString()

    private fun parseCommentItem(obj: JsonObject): CommentItem? {
        val cmId = obj.strOrNull("CmId")
            ?: obj.strOrNull("SeqNo")
            ?: return null
        val seqNo = obj.strOrNull("SeqNo").orEmpty()
        val id = if (seqNo.isNotEmpty()) "${seqNo}_$cmId" else cmId
        val userName = obj.strOrNull("Nick")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val avatar = CommentFormatUtils.normalizeImageUrl(obj.strOrNull("Avatar"))
        val content = CommentFormatUtils.replaceTxEmojis(
            obj.strOrNull("Content").orEmpty()
        )
        val pubTimeSec = obj.longOrNull("PubTime") ?: 0L
        val timeText = if (pubTimeSec > 0L) {
            CommentFormatUtils.formatCommentEpochMs(pubTimeSec * 1000L)
        } else {
            ""
        }
        val location = obj.strOrNull("Location")?.takeIf { it.isNotBlank() }
        val likes = obj.intOrNull("PraiseNum")
        val pic = CommentFormatUtils.normalizeImageUrl(obj.strOrNull("Pic"))
        val subComments = obj.arrOrNull("SubComments").orEmpty()
            .mapNotNull { el -> (el as? JsonObject)?.let(::parseSubComment) }
        val replyTotal = (obj.intOrNull("ReplyCnt") ?: subComments.size)
            .coerceAtLeast(subComments.size)
        val images = if (pic != null) listOf(pic) else emptyList()
        if (content.isBlank() && images.isEmpty() && subComments.isEmpty()) return null

        return CommentItem(
            id = id,
            userName = userName,
            avatarUrl = avatar,
            content = content,
            timeText = timeText,
            location = location,
            likedCount = likes,
            images = images,
            replies = subComments,
            replyTotalCount = replyTotal,
            replyTargetId = cmId
        )
    }

    private fun parseSubComment(obj: JsonObject): CommentItem? {
        val cmId = obj.strOrNull("CmId") ?: return null
        val pic = CommentFormatUtils.normalizeImageUrl(obj.strOrNull("Pic"))
        val content = CommentFormatUtils.replaceTxEmojis(obj.strOrNull("Content").orEmpty())
        val images = if (pic != null) listOf(pic) else emptyList()
        if (content.isBlank() && images.isEmpty()) return null
        val replyToUser = obj.arrOrNull("RepliedComments")
            ?.firstOrNull()
            ?.let { (it as? JsonObject)?.strOrNull("Nick") }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: obj.strOrNull("RepliedNick")?.trim()?.takeIf { it.isNotEmpty() }
        return CommentItem(
            id = "sub_$cmId",
            userName = obj.strOrNull("Nick")?.trim().orEmpty().ifEmpty { "匿名用户" },
            avatarUrl = CommentFormatUtils.normalizeImageUrl(obj.strOrNull("Avatar")),
            content = content,
            timeText = (obj.longOrNull("PubTime") ?: 0L).let { sec ->
                if (sec > 0L) CommentFormatUtils.formatCommentEpochMs(sec * 1000L) else ""
            },
            location = obj.strOrNull("Location")?.takeIf { it.isNotBlank() },
            likedCount = obj.intOrNull("PraiseNum"),
            replyToUser = replyToUser,
            images = images
        )
    }

    private suspend fun resolveNumericSongId(track: Track): String? {
        track.extra["songId"]?.trim()?.takeIf { CommentFormatUtils.isDigits(it) }?.let { return it }
        if (CommentFormatUtils.isDigits(track.id)) return track.id.trim()
        val mid = track.songMid.trim().ifEmpty { return null }

        var ownerDeferred: CompletableDeferred<String?>? = null
        val waitDeferred = songIdMutex.withLock {
            songIdCache[mid]?.let { return it }
            val existing = inFlightResolves[mid]
            if (existing != null) {
                existing
            } else {
                val created = CompletableDeferred<String?>()
                inFlightResolves[mid] = created
                ownerDeferred = created
                created
            }
        }
        val owned = ownerDeferred ?: return waitDeferred.await()

        val resolved = try {
            val payload = buildJsonObject {
                putJsonObject("comm") {
                    put("ct", 24)
                    put("cv", 0)
                }
                putJsonObject("songinfo") {
                    put("method", "get_song_detail_yqq")
                    put("module", "music.pf_song_detail_svr")
                    putJsonObject("param") {
                        put("song_mid", mid)
                    }
                }
            }.toString()

            val request = HttpRequestSpec(
                url = "https://u.y.qq.com/cgi-bin/musicu.fcg",
                method = "POST",
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "Referer" to "https://y.qq.com/",
                    "Origin" to "https://y.qq.com",
                    "User-Agent" to DEFAULT_UA
                ),
                body = payload
            )
            val resp = httpClient.execute(request)
            val parsedId = if (resp is AppResult.Success && resp.data.statusCode in 200..299) {
                try {
                    val root = json.parseToJsonElement(resp.data.body).jsonObject
                    val info = ((root["songinfo"] as? JsonObject)
                        ?.get("data") as? JsonObject)
                        ?.get("track_info") as? JsonObject
                    info?.get("id")?.jsonPrimitive?.contentOrNull?.takeIf { CommentFormatUtils.isDigits(it) }
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }
            if (parsedId != null) {
                songIdMutex.withLock {
                    if (songIdCache.size >= MAX_CACHE_ENTRIES) {
                        val oldestKey = songIdCache.keys.firstOrNull()
                        if (oldestKey != null) songIdCache.remove(oldestKey)
                    }
                    songIdCache[mid] = parsedId
                }
            }
            owned.complete(parsedId)
            parsedId
        } finally {
            withContext(NonCancellable) {
                songIdMutex.withLock {
                    if (inFlightResolves[mid] === owned) {
                        inFlightResolves.remove(mid)
                    }
                }
                if (!owned.isCompleted) {
                    owned.complete(null)
                }
            }
        }
        return resolved
    }

    private companion object {
        private const val MAX_CACHE_ENTRIES = 256
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
