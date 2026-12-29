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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * 网易云音乐（wy）公开评论适配器：使用免加密明文 HTTPS 接口。
 */
class WyCommentProvider(
    private val httpClient: NetworkHttpClient
) : TrackCommentProvider {

    override val platform: MusicPlatform = MusicPlatform.WY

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
        val songId = track.songMid.trim().ifEmpty { track.id.trim() }
        if (!CommentFormatUtils.isDigits(songId)) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少合法网易云歌曲 ID"))
        }
        val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val safeLimit = limit.coerceIn(1, 50)
        val offset = (page - 1) * safeLimit
        val endpoint = when (sort) {
            CommentSort.HOT -> "https://music.163.com/api/v1/resource/hotcomments/R_SO_4_$songId?limit=$safeLimit&offset=$offset"
            CommentSort.NEW -> "https://music.163.com/api/v1/resource/comments/R_SO_4_$songId?limit=$safeLimit&offset=$offset"
        }

        val request = HttpRequestSpec(
            url = endpoint,
            method = "GET",
            headers = mapOf(
                "Referer" to "https://music.163.com/",
                "User-Agent" to DEFAULT_UA
            )
        )
        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "网易云评论请求失败 (HTTP ${response.data.statusCode})",
                            statusCode = response.data.statusCode
                        )
                    )
                } else {
                    parseResponse(response.data.body, sort, page, safeLimit)
                }
            }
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
                ?: return AppResult.Failure(AppError.ParseError("网易云评论响应格式异常"))
            val code = root.intOrNull("code") ?: -1
            if (code != 200) {
                return AppResult.Failure(AppError.ParseError("网易云评论响应异常 (code=$code)"))
            }
            val arrayKey = if (sort == CommentSort.HOT) "hotComments" else "comments"
            val rawList = root.arrOrNull(arrayKey).orEmpty()
            val items = rawList.mapNotNull { el -> (el as? JsonObject)?.let(::parseCommentItem) }
            val total = root.intOrNull("total")
            val hasMore = if (total != null) {
                page * limit < total && items.isNotEmpty()
            } else {
                root.boolOrNull("moreHot") == true ||
                    root.boolOrNull("more") == true ||
                    items.size >= limit
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.WY,
                    sort = sort,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) (page + 1).toString() else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("网易云评论解析失败：${e.message}", e))
        }
    }

    private fun parseCommentItem(obj: JsonObject): CommentItem? {
        val commentId = obj.strOrNull("commentId") ?: return null
        val userObj = obj.objOrNull("user")
        val userName = userObj?.strOrNull("nickname")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val avatar = CommentFormatUtils.normalizeImageUrl(
            userObj?.strOrNull("avatarUrl")
        )
        val content = CommentFormatUtils.replaceWyEmojis(
            obj.strOrNull("content").orEmpty()
        )
        val timeMs = obj.longOrNull("time") ?: 0L
        val timeText = CommentFormatUtils.formatCommentEpochMs(timeMs)
        val location = obj.objOrNull("ipLocation")
            ?.strOrNull("location")?.takeIf { it.isNotBlank() }
        val likedCount = obj.intOrNull("likedCount")

        val mainItem = CommentItem(
            id = commentId,
            userName = userName,
            avatarUrl = avatar,
            content = content,
            timeText = timeText,
            location = location,
            likedCount = likedCount
        )

        val beRepliedArr = obj.arrOrNull("beReplied").orEmpty()
        val replyTargetObj = beRepliedArr.firstOrNull() as? JsonObject
        if (replyTargetObj != null) {
            val targetUser = replyTargetObj.objOrNull("user")
            val targetName = targetUser?.strOrNull("nickname")?.trim().orEmpty()
                .ifEmpty { "原评论" }
            val targetStatus = replyTargetObj.intOrNull("status") ?: 0
            val targetContent = CommentFormatUtils.replaceWyEmojis(
                replyTargetObj.strOrNull("content").orEmpty()
            )
            return if (targetStatus == 0 && targetContent.isNotBlank()) {
                // 网易云新评把“当前回复”放在外层、“被回复的原评论”放在 beReplied[0]，翻转为原评在上、新回复在下
                CommentItem(
                    id = "${commentId}_parent_${replyTargetObj.strOrNull("beRepliedCommentId").orEmpty()}",
                    userName = targetName,
                    avatarUrl = CommentFormatUtils.normalizeImageUrl(
                        targetUser?.strOrNull("avatarUrl")
                    ),
                    content = targetContent,
                    timeText = "",
                    location = replyTargetObj.objOrNull("ipLocation")
                        ?.strOrNull("location")?.takeIf { it.isNotBlank() },
                    replies = listOf(mainItem.copy(replyToUser = targetName))
                )
            } else {
                if (content.isBlank()) return null
                mainItem.copy(replyToUser = targetName)
            }
        }
        if (content.isBlank()) return null
        return mainItem
    }

    private companion object {
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
