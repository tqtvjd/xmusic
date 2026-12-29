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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 咪咕音乐（mg）公开评论适配器（HTTPS，最新评论采用无状态游标分页）。
 */
class MgCommentProvider(
    private val httpClient: NetworkHttpClient
) : TrackCommentProvider {

    override val platform: MusicPlatform = MusicPlatform.MG

    override val supportsReplies: Boolean = true

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun getComments(
        track: Track,
        sort: CommentSort,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        val songId = track.extra["songId"]?.trim()?.takeIf { CommentFormatUtils.isDigits(it) }
            ?: track.id.trim().takeIf { CommentFormatUtils.isDigits(it) }
            ?: track.songMid.trim().takeIf { CommentFormatUtils.isDigits(it) }
            ?: return AppResult.Failure(AppError.UnsupportedAction("缺少咪咕数字歌曲 ID"))

        val safeLimit = limit.coerceIn(1, 50)
        val url = when (sort) {
            CommentSort.HOT -> {
                val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val start = (page - 1) * safeLimit
                "https://app.c.nf.migu.cn/MIGUM3.0/user/comment/stack/v1.0" +
                    "?pageSize=$safeLimit&queryType=2&resourceId=$songId&resourceType=2&hotCommentStart=$start"
            }
            CommentSort.NEW -> {
                val lastCommentId = cursor.orEmpty()
                "https://app.c.nf.migu.cn/MIGUM3.0/user/comment/stack/v1.0" +
                    "?pageSize=$safeLimit&queryType=1&resourceId=$songId&resourceType=2&commentId=$lastCommentId"
            }
        }

        val request = HttpRequestSpec(
            url = url,
            method = "GET",
            headers = mapOf("User-Agent" to MIGU_MOBILE_UA)
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕评论请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    parseResponse(response.data.body, sort, cursor, safeLimit)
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
        val songId = track.extra["songId"]?.trim()?.takeIf { CommentFormatUtils.isDigits(it) }
            ?: track.id.trim().takeIf { CommentFormatUtils.isDigits(it) }
            ?: track.songMid.trim().takeIf { CommentFormatUtils.isDigits(it) }
            ?: return AppResult.Failure(AppError.UnsupportedAction("缺少咪咕数字歌曲 ID"))
        val cleanRootId = rootCommentId.trim()
        if (!CommentFormatUtils.isDigits(cleanRootId)) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少合法咪咕主评论 ID"))
        }

        val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val safeLimit = limit.coerceIn(1, 50)
        val start = (page - 1) * safeLimit
        val url = "https://app.c.nf.migu.cn/MIGUM3.0/user/comment/stack/$cleanRootId/v1.0" +
            "?pageSize=$safeLimit&queryType=2&resourceId=$songId&resourceType=2&start=$start"

        val request = HttpRequestSpec(
            url = url,
            method = "GET",
            headers = mapOf("User-Agent" to MIGU_MOBILE_UA)
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "咪咕回复请求失败 (HTTP ${response.data.statusCode})",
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
            val root = json.parseToJsonElement(rawJson).jsonObject
            val code = root["code"]?.jsonPrimitive?.contentOrNull
            if (code != "000000") {
                return AppResult.Failure(AppError.ParseError("咪咕回复响应异常 (code=$code)"))
            }
            val dataObj = root.objOrNull("data")
                ?: return AppResult.Success(CommentPage(MusicPlatform.MG, CommentSort.HOT, emptyList()))
            val mainItem = dataObj.objOrNull("mainCommentItem")
            val rawReplies = mainItem?.arrOrNull("replyComments").orEmpty()
            val items = rawReplies.mapNotNull { el -> (el as? JsonObject)?.let(::parseReplyItem) }
            val rawTotal = dataObj.strOrNull("replyTotalCount")?.toIntOrNull()
            val total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
            val hasMore = when {
                total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                total == 0 -> false
                else -> rawReplies.size >= limit && items.isNotEmpty()
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.MG,
                    sort = CommentSort.HOT,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) (page + 1).toString() else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕回复解析失败：${e.message}", e))
        }
    }

    internal fun parseResponse(
        rawJson: String,
        sort: CommentSort,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        return try {
            val root = CommentJson.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("咪咕评论响应格式异常"))
            val code = root.strOrNull("code")
            if (code != "000000") {
                return AppResult.Failure(AppError.ParseError("咪咕评论响应异常 (code=$code)"))
            }
            val dataObj = root.objOrNull("data")
                ?: return AppResult.Success(CommentPage(MusicPlatform.MG, sort, emptyList()))
            val listKey = if (sort == CommentSort.HOT) "hotComments" else "comments"
            val totalKey = if (sort == CommentSort.HOT) "cfgHotCount" else "commentNums"
            val rawList = dataObj.arrOrNull(listKey).orEmpty()
            val items = rawList.mapNotNull { el -> (el as? JsonObject)?.let(::parseCommentItem) }
            val rawTotal = dataObj.strOrNull(totalKey)?.toIntOrNull()

            val total: Int?
            val nextCursor: String?
            val hasMore: Boolean
            when (sort) {
                CommentSort.HOT -> {
                    val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
                    hasMore = when {
                        total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                        total == 0 -> false
                        else -> rawList.size >= limit && items.isNotEmpty()
                    }
                    nextCursor = if (hasMore) (page + 1).toString() else null
                }
                CommentSort.NEW -> {
                    total = rawTotal?.takeIf { it > 0 || (cursor.isNullOrBlank() && items.isEmpty()) }
                    val lastId = items.lastOrNull()?.id
                    hasMore = !lastId.isNullOrEmpty() && lastId != cursor && rawList.size >= limit
                    nextCursor = if (hasMore) lastId else null
                }
            }

            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.MG,
                    sort = sort,
                    items = items,
                    totalCount = total,
                    nextCursor = nextCursor,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("咪咕评论解析失败：${e.message}", e))
        }
    }

    private fun parseCommentItem(obj: JsonObject): CommentItem? {
        val id = obj.strOrNull("commentId") ?: return null
        val userObj = obj.objOrNull("user")
        val userName = userObj?.strOrNull("nickName")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val avatar = CommentFormatUtils.normalizeImageUrl(
            userObj?.strOrNull("middleIcon")
                ?: userObj?.strOrNull("bigIcon")
                ?: userObj?.strOrNull("smallIcon")
        )
        val content = obj.strOrNull("commentInfo").orEmpty()
        val timeText = CommentFormatUtils.formatCommentDateString(obj.strOrNull("commentTime"))
        val likes = obj.objOrNull("opNumItem")?.intOrNull("thumbNum")
        val replies = obj.arrOrNull("replyComments").orEmpty()
            .mapNotNull { el -> (el as? JsonObject)?.let(::parseReplyItem) }
        val replyTotal = (obj.strOrNull("replyTotalCount")?.toIntOrNull() ?: replies.size)
            .coerceAtLeast(replies.size)
        if (content.isBlank() && replies.isEmpty()) return null

        return CommentItem(
            id = id,
            userName = userName,
            avatarUrl = avatar,
            content = content,
            timeText = timeText,
            likedCount = likes,
            replies = replies,
            replyTotalCount = replyTotal,
            replyTargetId = id
        )
    }

    private fun parseReplyItem(obj: JsonObject): CommentItem? {
        val id = obj.strOrNull("replyId") ?: return null
        val userObj = obj.objOrNull("user")
        val userName = userObj?.strOrNull("nickName")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val content = obj.strOrNull("replyInfo").orEmpty()
        if (content.isBlank()) return null
        val likes = obj.strOrNull("praiseCount")?.toIntOrNull()
        val replyToUser = (obj.objOrNull("targetUser") ?: obj.objOrNull("toUser"))
            ?.strOrNull("nickName")?.trim()?.takeIf { it.isNotEmpty() }
        return CommentItem(
            id = id,
            userName = userName,
            avatarUrl = CommentFormatUtils.normalizeImageUrl(
                userObj?.strOrNull("middleIcon")
                    ?: userObj?.strOrNull("smallIcon")
            ),
            content = content,
            timeText = CommentFormatUtils.formatCommentDateString(obj.strOrNull("replyTime")),
            likedCount = likes,
            replyToUser = replyToUser
        )
    }

    private companion object {
        private const val MIGU_MOBILE_UA =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 13_2_3 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0.3 Mobile/15E148 Safari/604.1"
    }
}
