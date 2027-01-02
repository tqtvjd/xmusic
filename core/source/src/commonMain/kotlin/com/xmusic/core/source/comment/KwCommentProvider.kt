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
import kotlinx.serialization.json.longOrNull

/**
 * 酷我音乐（kw）公开评论适配器（HTTPS 免加密）。
 */
class KwCommentProvider(
    private val httpClient: NetworkHttpClient
) : TrackCommentProvider {

    override val platform: MusicPlatform = MusicPlatform.KW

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
        val rid = track.songMid.trim().removePrefix("MUSIC_").ifEmpty {
            track.id.trim().removePrefix("MUSIC_")
        }
        if (!CommentFormatUtils.isDigits(rid)) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少合法酷我歌曲 ID"))
        }
        val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val safeLimit = limit.coerceIn(1, 50)
        val start = (page - 1) * safeLimit
        val type = when (sort) {
            CommentSort.HOT -> "get_rec_comment"
            CommentSort.NEW -> "get_comment"
        }

        val request = HttpRequestSpec(
            url = "https://ncomment.kuwo.cn/com.s?f=web&type=$type&aapiver=1&prod=kwplayer_ar_10.5.2.0" +
                "&digest=15&sid=$rid&start=$start&msgflag=1&count=$safeLimit&newver=3&uid=0",
            method = "GET",
            headers = mapOf("User-Agent" to KUWO_UA)
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷我评论请求失败 (HTTP ${response.data.statusCode})",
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
                ?: return AppResult.Failure(AppError.ParseError("酷我评论响应格式异常"))
            val code = root.strOrNull("code")
            if (code != "200") {
                return AppResult.Failure(AppError.ParseError("酷我评论响应异常 (code=$code)"))
            }
            val listKey = if (sort == CommentSort.HOT) "hot_comments" else "comments"
            val totalKey = if (sort == CommentSort.HOT) "hot_comments_counts" else "comments_counts"
            val total = root.intOrNull(totalKey)
            val items = root.arrOrNull(listKey).orEmpty()
                .mapNotNull { el -> (el as? JsonObject)?.let(::parseCommentItem) }
            val hasMore = computePageHasMore(page, limit, total, items.size)
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.KW,
                    sort = sort,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) (page + 1).toString() else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷我评论解析失败：${e.message}", e))
        }
    }

    private fun parseCommentItem(obj: JsonObject, depth: Int = 0): CommentItem? {
        val id = obj.strOrNull("id") ?: return null
        val userName = obj.strOrNull("u_name")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val avatar = CommentFormatUtils.normalizeImageUrl(obj.strOrNull("u_pic"))
        val content = obj.strOrNull("msg").orEmpty()
        val timeSec = obj.longOrNull("time") ?: 0L
        val timeText = if (timeSec > 0L) {
            CommentFormatUtils.formatCommentEpochMs(timeSec * 1000L)
        } else {
            ""
        }
        val likes = obj.intOrNull("like_num")
        val mpic = obj.strOrNull("mpic")
            ?.let { CommentFormatUtils.decodeUrlComponent(it) }
            ?.let { CommentFormatUtils.normalizeImageUrl(it) }
        val children = if (depth < MAX_REPLY_DEPTH) {
            obj.arrOrNull("child_comments").orEmpty()
                .mapNotNull { el -> (el as? JsonObject)?.let { parseCommentItem(it, depth + 1) } }
        } else {
            emptyList()
        }
        val images = if (mpic != null) listOf(mpic) else emptyList()
        if (content.isBlank() && images.isEmpty() && children.isEmpty()) return null

        return CommentItem(
            id = id,
            userName = userName,
            avatarUrl = avatar,
            content = content,
            timeText = timeText,
            likedCount = likes,
            images = images,
            replies = children,
            replyTotalCount = maxOf(children.size, obj.intOrNull("child_comment_count") ?: 0)
        )
    }

    private companion object {
        private const val MAX_REPLY_DEPTH = 12
        private const val KUWO_UA = "Dalvik/2.1.0 (Linux; U; Android 9;)"
    }
}
