package com.xmusic.core.source.comment

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CommentPage
import com.xmusic.core.model.CommentSort
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 单平台歌曲评论适配器接口（纯只读元数据，不涉及登录或发评）。
 * 每个平台独立实现，由 [TrackCommentGateway] 统一路由，支持可插拔增删与替换。
 */
interface TrackCommentProvider {
    val platform: MusicPlatform

    val supportsReplies: Boolean get() = false

    fun supportsReplies(track: Track): Boolean = supportsReplies

    suspend fun getComments(
        track: Track,
        sort: CommentSort,
        cursor: String? = null,
        limit: Int = 20
    ): AppResult<CommentPage>

    suspend fun getReplies(
        track: Track,
        rootCommentId: String,
        cursor: String? = null,
        limit: Int = 10
    ): AppResult<CommentPage> =
        AppResult.Failure(AppError.UnsupportedAction("${platform.displayName} 暂不支持加载更多回复"))
}

/**
 * 歌曲评论统一出口网关。
 * UI 与 ViewModel 仅依赖本接口与 [com.xmusic.core.model.CommentPage]，与上游平台协议完全解耦。
 */
interface TrackCommentGateway {
    fun isSupported(platform: MusicPlatform): Boolean

    fun supportsReplies(platform: MusicPlatform): Boolean = false

    fun supportsReplies(track: Track): Boolean = supportsReplies(track.platform)

    fun supportedPlatforms(): Set<MusicPlatform>

    suspend fun getComments(
        track: Track,
        sort: CommentSort,
        cursor: String? = null,
        limit: Int = 20
    ): AppResult<CommentPage>

    suspend fun getReplies(
        track: Track,
        rootCommentId: String,
        cursor: String? = null,
        limit: Int = 10
    ): AppResult<CommentPage> =
        AppResult.Failure(AppError.UnsupportedAction("${track.platform.displayName} 暂不支持加载更多回复"))
}

/**
 * 基于注册表的默认评论路由网关，按 [Track.platform] 分发至对应 [TrackCommentProvider]。
 */
class DefaultTrackCommentGateway(
    providers: List<TrackCommentProvider>
) : TrackCommentGateway {

    private val providerMap: Map<MusicPlatform, TrackCommentProvider> =
        providers.associateBy { it.platform }

    override fun isSupported(platform: MusicPlatform): Boolean =
        providerMap.containsKey(platform)

    override fun supportsReplies(platform: MusicPlatform): Boolean =
        providerMap[platform]?.supportsReplies == true

    override fun supportsReplies(track: Track): Boolean =
        providerMap[track.platform]?.supportsReplies(track) == true

    override fun supportedPlatforms(): Set<MusicPlatform> =
        providerMap.keys

    override suspend fun getComments(
        track: Track,
        sort: CommentSort,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("${track.platform.displayName} 暂不支持查看评论")
            )
        return provider.getComments(
            track = track,
            sort = sort,
            cursor = cursor,
            limit = limit.coerceIn(1, 50)
        )
    }

    override suspend fun getReplies(
        track: Track,
        rootCommentId: String,
        cursor: String?,
        limit: Int
    ): AppResult<CommentPage> {
        val provider = providerMap[track.platform]
            ?: return AppResult.Failure(
                AppError.UnsupportedAction("${track.platform.displayName} 暂不支持加载更多回复")
            )
        return provider.getReplies(
            track = track,
            rootCommentId = rootCommentId,
            cursor = cursor,
            limit = limit.coerceIn(1, 50)
        )
    }
}
