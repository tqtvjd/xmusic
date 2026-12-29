package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** 系统恢复交付通过校验后交给控制器写入会话与引擎的数据。 */
internal data class SystemResumeAcceptance(
    val token: Long,
    val window: String,
    val result: Resolution.Ready,
    val resource: Track,
    val positionMs: Long,
    val generation: Long?,
    val original: Track
)

/**
 * 交付握手用到的会话事实，需在会话串行上下文中读取。
 * [positionMs] 是界面当前进度（已钳制非负）；[queue]、[currentIndex]、[preferredQuality] 用于和发起握手时的快照比对。
 */
internal data class SystemResumeFacts(
    val requestId: Long,
    val positionMs: Long,
    val playAfterResolve: Boolean,
    val scriptGeneration: Long?,
    val queue: List<Track>,
    val currentIndex: Int,
    val preferredQuality: AudioQuality,
    /** 请求策略独立于快照偏好，接管前须确认其仍然有效。 */
    val requestQuality: AudioQuality
) {
    /** 会话令牌仍属于本次握手，且队列、当前索引与音质未偏离发起时的快照。 */
    fun belongsTo(token: Long, origin: PlaybackSnapshot): Boolean =
        requestId == token && queue == origin.queue && currentIndex == origin.currentIndex &&
            preferredQuality == origin.preferredQuality

    /** 用户未暂停，资源自身有效，且流式资源未跨脚本版本（允许冷启动从 null 首次初始化）。 */
    fun canDeliver(result: Resolution.Ready, generation: Long?): Boolean =
        playAfterResolve && result.eligible() &&
            !(result.target is EnginePlayTarget.Stream && generation != null && generation != scriptGeneration)
}

/**
 * 系统媒体恢复的交付握手：只持有查询任务、交付令牌、交付超时与结束断点四个字段。
 * 资源解析、窗口预留与接管校验在本类完成，会话状态与引擎窗口仍由控制器通过回调写入。
 */
internal class SystemResumeDelivery(private val scope: CoroutineScope) {

    private var systemLookup: Deferred<Resolution.Ready?>? = null
    private var delivery: Long? = null
    private var deliveryTimeout: Job? = null
    private var systemEndPosition: Long? = null

    /** 正在解析系统恢复资源或已交付等待系统接管。 */
    val isBusy: Boolean get() = systemLookup != null || delivery != null

    /** 记录恢复前的结束断点，交付被拒绝时回退到该位置。 */
    fun rememberEndPosition(positionMs: Long?) {
        systemEndPosition = positionMs
    }

    /** 取消在途查询与交付；[beforeCancelTask] 用于在取消任务前同步递增会话令牌。 */
    fun cancel(beforeCancelTask: () -> Unit): Boolean {
        val task = systemLookup
        if (task == null && delivery == null) return false
        delivery = null
        deliveryTimeout?.cancel()
        deliveryTimeout = null
        systemLookup = null
        beforeCancelTask()
        task?.cancel()
        return true
    }

    /** 取出并清空结束断点。 */
    fun consumeEndPosition(): Long? {
        val end = systemEndPosition
        systemEndPosition = null
        return end
    }

    /**
     * 解析并交付系统恢复资源。返回的请求被系统接受后通过 [Host.onAccepted] 交回控制器写状态；
     * 查询失效、取消或拒绝时通过 [Host.onRejected] 恢复原状态。
     */
    suspend fun resolve(
        snapshot: PlaybackSnapshot,
        track: Track,
        token: Long,
        generation: Long?,
        host: Host
    ): PlaybackResumeRequest? {
        val requestQuality = host.facts().requestQuality
        var resolvedGeneration = generation
        val task = scope.async {
            repeat(2) { attempt ->
                val result = host.resolve(
                    track = track,
                    quality = requestQuality,
                    onlineOnly = attempt > 0,
                    onLoadingStatus = host::updateLoadingStatus,
                    onScriptReadyGeneration = { gen -> if (gen != null) resolvedGeneration = gen }
                )
                if (result is Resolution.Ready) return@async result
            }
            null
        }
        systemLookup = task
        try {
            val result = task.await()
            currentCoroutineContext().ensureActive()
            val effectiveGeneration = resolvedGeneration
            val latest = host.facts()
            if (systemLookup !== task || !latest.playAfterResolve || result == null) return null
            if (!latest.belongsTo(token, snapshot) || latest.requestQuality != requestQuality) return null
            if (result.duration != null && latest.positionMs >= result.duration) return null
            val resource = result.track.copy(name = track.name, artist = track.artist,
                coverUrl = track.coverUrl ?: result.track.coverUrl)
            val request = when (val target = result.target) {
                is EnginePlayTarget.Cached -> PlaybackResumeRequest(resource, target.quality, null, latest.positionMs)
                is EnginePlayTarget.Stream -> PlaybackResumeRequest(resource, target.resolvedUrl.quality,
                    target.resolvedUrl.url, latest.positionMs)
            }
            if (!latest.canDeliver(result, effectiveGeneration)) return null
            val window = host.reserveWindow(resource)
            delivery = token
            fun reject() = host.scheduleReject {
                if (delivery == token) {
                    host.updateLoadingStatus(null)
                    host.cancelSystemLookup()
                }
            }
            deliveryTimeout = scope.launch {
                delay(PLAYBACK_START_TIMEOUT_MS)
                reject()
            }
            val acceptedGeneration = latest.scriptGeneration ?: effectiveGeneration
            val acceptance = SystemResumeAcceptance(
                token, window, result, resource, latest.positionMs, acceptedGeneration, track
            )
            return request.copy(mediaId = window, reject = ::reject, accept = {
                host.insert {
                    val current = host.facts()
                    if (delivery != token || current.requestId != token ||
                        !current.canDeliver(result, effectiveGeneration) ||
                        current.requestQuality != requestQuality ||
                        current.positionMs != latest.positionMs
                    ) {
                        reject()
                        return@insert false
                    }
                    delivery = null
                    deliveryTimeout?.cancel()
                    deliveryTimeout = null
                    systemEndPosition = null
                    host.updateLoadingStatus(null)
                    host.onAccepted(acceptance)
                }
            })
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            return null
        } finally {
            task.cancel()
            if (systemLookup === task) {
                systemLookup = null
                if (delivery == null) host.updateLoadingStatus(null)
                if (delivery == null && host.requestId() == token) host.onRejected()
            }
        }
    }

    /** 控制器提供的会话与引擎访问入口。 */
    interface Host {
        /** 当前会话令牌，用于轻量判断握手是否仍归本次请求所有。 */
        fun requestId(): Long
        /** 读取当前会话事实。 */
        fun facts(): SystemResumeFacts
        fun updateLoadingStatus(statusText: String?) {}
        suspend fun resolve(
            track: Track,
            quality: AudioQuality,
            onlineOnly: Boolean,
            onLoadingStatus: (String) -> Unit = {},
            onScriptReadyGeneration: (Long?) -> Unit = {}
        ): Resolution?
        fun reserveWindow(track: Track): String
        fun scheduleReject(action: () -> Unit)
        fun cancelSystemLookup()
        fun insert(action: () -> Boolean): Boolean
        fun onAccepted(acceptance: SystemResumeAcceptance): Boolean
        fun onRejected()
    }
}
