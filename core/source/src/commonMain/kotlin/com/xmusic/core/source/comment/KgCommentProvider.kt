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
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 酷狗音乐（kg）公开评论适配器：使用 MD5 参数签名与单域名明文 HTTP 通道。
 */
@OptIn(ExperimentalTime::class)
class KgCommentProvider(
    private val httpClient: NetworkHttpClient,
    private val nowEpochMs: () -> Long = { Clock.System.now().toEpochMilliseconds() }
) : TrackCommentProvider {

    override val platform: MusicPlatform = MusicPlatform.KG

    override val supportsReplies: Boolean = true

    override fun supportsReplies(track: Track): Boolean =
        CommentFormatUtils.isDigits(track.audioId) || HEX_HASH_REGEX.matches(track.fileHash ?: track.songMid.trim())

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
        val hash = track.fileHash
            ?: track.songMid.trim().takeIf { it.isNotEmpty() }
        if (hash == null || !HEX_HASH_REGEX.matches(hash)) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少合法酷狗歌曲 hash"))
        }

        val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val safeLimit = limit.coerceIn(1, 50)
        val ts = nowEpochMs()
        val params = "dfid=0&mid=$FIXED_MID&clienttime=$ts&uuid=0&extdata=$hash" +
            "&appid=1005&code=$FIXED_CODE&schash=$hash&clientver=11409" +
            "&p=$page&clienttoken=&pagesize=$safeLimit&ver=10&kugouid=0"
        val signature = signParams(params)
        val endpoint = when (sort) {
            CommentSort.HOT -> "topliked"
            CommentSort.NEW -> "newest"
        }

        val request = HttpRequestSpec(
            url = "http://m.comment.service.kugou.com/r/v1/rank/$endpoint?$params&signature=$signature",
            method = "GET",
            headers = mapOf("User-Agent" to DEFAULT_UA)
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗评论请求失败 (HTTP ${response.data.statusCode})",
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
        // 歌单和旧缓存可能只有歌曲哈希。评论列表返回的 childrenid 与楼层一起传递，避免跨曲共享状态。
        val audioId = rootCommentId.substringBefore(':', "").takeIf { CommentFormatUtils.isDigits(it) }
            ?: track.audioId?.takeIf { CommentFormatUtils.isDigits(it) }
            ?: return AppResult.Failure(AppError.UnsupportedAction("缺少酷狗音频 ID，暂无法拉取更多回复"))
        val cleanTid = rootCommentId.substringAfter(':').trim()
        if (!CommentFormatUtils.isDigits(cleanTid)) {
            return AppResult.Failure(AppError.UnsupportedAction("缺少合法酷狗主评论 ID"))
        }

        val page = cursor?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val safeLimit = limit.coerceIn(1, 50)
        val url = "http://comment.service.kugou.com/index.php?r=commentsv2/getReplyWithLike" +
            "&code=$FIXED_CODE&p=$page&pagesize=$safeLimit&ver=1.01&clientver=8373" +
            "&kugouid=687373022&need_show_image=1&appid=1001&childrenid=$audioId&tid=$cleanTid"

        val request = HttpRequestSpec(
            url = url,
            method = "GET",
            headers = mapOf("User-Agent" to REPLY_UA)
        )

        return when (val response = httpClient.execute(request)) {
            is AppResult.Failure -> response
            is AppResult.Success -> {
                if (response.data.statusCode !in 200..299) {
                    AppResult.Failure(
                        AppError.Network(
                            message = "酷狗回复请求失败 (HTTP ${response.data.statusCode})",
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
                ?: return AppResult.Failure(AppError.ParseError("酷狗回复响应格式异常"))
            val errCode = root.intOrNull("err_code") ?: -1
            if (errCode != 0) {
                return AppResult.Failure(AppError.ParseError("酷狗回复响应异常 (err_code=$errCode)"))
            }
            val rawList = root.arrOrNull("list").orEmpty()
            val items = rawList.mapNotNull { el -> (el as? JsonObject)?.let { parseCommentItem(it, isSubReply = true) } }
            // 回复页会过滤部分记录，短页仍可能有下一页。
            val rawTotal = root.intOrNull("comments_num")?.takeIf { it > 0 } ?: root.intOrNull("count")
            val total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
            val hasMore = when {
                total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                total == 0 -> false
                else -> rawList.size >= limit && items.isNotEmpty()
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.KG,
                    sort = CommentSort.HOT,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) (page + 1).toString() else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗回复解析失败：${e.message}", e))
        }
    }

    internal fun signParams(params: String): String {
        val sorted = params.split('&').sorted().joinToString("")
        return CommentFormatUtils.md5Hex("$ANDROID_SIGN_KEY$sorted$ANDROID_SIGN_KEY")
    }

    internal fun parseResponse(
        rawJson: String,
        sort: CommentSort,
        page: Int,
        limit: Int
    ): AppResult<CommentPage> {
        return try {
            val root = CommentJson.parseToJsonElement(rawJson) as? JsonObject
                ?: return AppResult.Failure(AppError.ParseError("酷狗评论响应格式异常"))
            val errCode = root.intOrNull("err_code") ?: -1
            if (errCode != 0) {
                return AppResult.Failure(AppError.ParseError("酷狗评论响应异常 (err_code=$errCode)"))
            }
            val rawList = root.arrOrNull("list").orEmpty()
            val childrenId = root.strOrNull("childrenid")?.takeIf { CommentFormatUtils.isDigits(it) }
            val items = rawList.mapNotNull { el ->
                val item = parseCommentItem(el as? JsonObject ?: return@mapNotNull null) ?: return@mapNotNull null
                if (childrenId != null && item.replyTargetId != null) {
                    item.copy(replyTargetId = "$childrenId:${item.replyTargetId}")
                } else item
            }
            val rawTotal = root.intOrNull("count")
            val total = rawTotal?.takeIf { it > 0 || (page == 1 && items.isEmpty()) }
            val hasMore = when {
                total != null && total > 0 -> page * limit < total && items.isNotEmpty()
                total == 0 -> false
                else -> rawList.size >= limit && items.isNotEmpty()
            }
            AppResult.Success(
                CommentPage(
                    platform = MusicPlatform.KG,
                    sort = sort,
                    items = items,
                    totalCount = total,
                    nextCursor = if (hasMore) (page + 1).toString() else null,
                    hasMore = hasMore
                )
            )
        } catch (e: Exception) {
            AppResult.Failure(AppError.ParseError("酷狗评论解析失败：${e.message}", e))
        }
    }

    private fun parseCommentItem(
        obj: JsonObject,
        isSubReply: Boolean = false
    ): CommentItem? {
        val id = obj.strOrNull("id") ?: return null
        val userName = obj.strOrNull("user_name")?.trim().orEmpty()
            .ifEmpty { "匿名用户" }
        val avatar = CommentFormatUtils.normalizeImageUrl(
            obj.strOrNull("user_pic")
        )
        val atMap = buildMap {
            obj.arrOrNull("atlist").orEmpty().forEach { el ->
                val atObj = el as? JsonObject ?: return@forEach
                val atId = atObj.strOrNull("id") ?: return@forEach
                val atName = atObj.strOrNull("name") ?: return@forEach
                put(atId, atName)
            }
        }
        val content = CommentFormatUtils.replaceKgAtMentions(
            obj.strOrNull("content").orEmpty(),
            atMap
        )
        val timeText = CommentFormatUtils.formatCommentDateString(
            obj.strOrNull("addtime"),
            nowEpochMs = nowEpochMs()
        )
        val location = obj.strOrNull("location")?.takeIf { it.isNotBlank() }
        val likes = obj.objOrNull("like")?.intOrNull("likenum")
        val images = obj.arrOrNull("images").orEmpty().mapNotNull { el ->
            CommentFormatUtils.normalizeImageUrl((el as? JsonObject)?.strOrNull("url"))
        }
        val replyNum = obj.intOrNull("reply_num") ?: 0

        val mainItem = CommentItem(
            id = id,
            userName = userName,
            avatarUrl = avatar,
            content = content,
            timeText = timeText,
            location = location,
            likedCount = likes,
            images = images,
            replyTotalCount = replyNum,
            replyTargetId = id
        )

        val parentUser = obj.strOrNull("puser")?.trim()?.takeIf { it.isNotEmpty() }
        val pContent = obj.strOrNull("pcontent")?.takeIf { it.isNotBlank() }
        return if (isSubReply) {
            if (content.isBlank() && images.isEmpty()) return null
            if (parentUser != null) {
                mainItem.copy(replyToUser = parentUser)
            } else {
                mainItem
            }
        } else if (pContent != null) {
            if (content.isBlank() && images.isEmpty()) return null
            // 翻转为原评论在上、当前回复在下
            CommentItem(
                id = "${id}_parent",
                userName = parentUser ?: "原评论",
                content = pContent,
                replies = listOf(mainItem.copy(replyToUser = parentUser ?: "原评论"))
            )
        } else {
            if (content.isBlank() && images.isEmpty()) return null
            mainItem
        }
    }

    private companion object {
        private val HEX_HASH_REGEX = Regex("^[0-9a-fA-F]{16,64}$")
        private const val ANDROID_SIGN_KEY = "OIlwieks28dk2k092lksi2UIkp"
        private const val FIXED_MID = "16249512204336365674023395779019"
        private const val FIXED_CODE = "fc4be23b4e972707f36b8a828a93ba8a"
        private const val REPLY_UA = "Android712-AndroidPhone-8983-18-0-COMMENT-wifi"
        private const val DEFAULT_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/107.0.0.0 Safari/537.36 Edg/107.0.1418.24"
    }
}
