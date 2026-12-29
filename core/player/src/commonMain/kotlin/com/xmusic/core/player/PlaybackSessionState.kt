package com.xmusic.core.player

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 当前播放会话的可变状态，按生命周期分组。
 *
 * 只在 [PlaybackCoordinator] 收件箱内读写，不持有协程任务、也不触碰引擎。
 * 字段对外只读，控制器只能通过下方的意图方法迁移状态，字段间的约束由这些方法保证；
 * 需要联动任务或引擎的迁移由控制器组合这些方法完成。
 */
internal class PlaybackSessionState {

    // ---- 装载轮次：一次 loadAndPlay 发起到交付引擎（或失败）为止 ----

    /** 正在解析当前曲目的播放资源。 */
    var isResolving: Boolean = false
        private set
    /** 解析完成后是否立即播放；用户暂停会在解析期间改写它。 */
    var playAfterResolve: Boolean = true
        private set
    /** 用户手选的来源；非空时禁止自动换源抢占。 */
    var manualSelection: Track? = null
        private set
    /** 手选换源前正在播放的引擎媒体 ID，解析失败时据此恢复原音频。 */
    var previousResource: String? = null
        private set
    /** 手选换源或弱网临时降级前的已交付资源，用于失败后回滚。 */
    var rollback: Resolution.Ready? = null
        private set
    /** 换源或降级前实际的源曲目快照（未换源时为 null），用于失败回滚恢复歌词源。 */
    private var rollbackSourceTrack: Track? = null
    /** 当前回滚点是否属于弱网临时降级（区分于手动换源）。 */
    var isQualityDowngradeRollback: Boolean = false
        private set

    // ---- 已交付资源：当前曲目在底层引擎中的资源及其校验标记 ----

    /** 当前曲目已成功交付底层引擎。 */
    var hasPreparedCurrentTrack: Boolean = false
        private set
    /** 当前已交付或预期交付底层引擎的唯一曲目 ID，用于丢弃旧曲目残留回调。 */
    var activeEngineMediaId: String? = null
        private set
    /** 最近一次交付引擎的资源，可在单曲循环等场景复用。 */
    var activeResource: Resolution.Ready? = null
        private set
    /** 交付 [activeResource] 时的脚本版本，流式资源跨版本不可复用。 */
    var activeGeneration: Long? = null
        private set
    /** 当前资源来自其他平台（自动或手动换源）。 */
    var isCurrentTrackSwitched: Boolean = false
        private set
    /** 当前实际播放音频流所属平台（未换源时为原曲平台或 null，换源后为目标平台）。 */
    var activeSourcePlatform: MusicPlatform? = null
        private set
    /** 当前实际播放音频流对应的目标平台原始曲目（未换源时为 null，换源后保留真实歌名/歌手/ID）。 */
    var activeSourceTrack: Track? = null
        private set
    /** 已做过时长核对的引擎时长，避免同一资源重复判定。 */
    var checkedDurationMs: Long? = null
        private set
    /** 当前资源的引擎错误已处理过，避免重复重试。 */
    var hasHandledCurrentError: Boolean = false
        private set
    /** 当前已交付的本地缓存资源已因清缓存/关缓存而失效，单曲循环不得直接 seekTo(0) 复用。 */
    var activeCachedInvalidated: Boolean = false
        private set
    /** 当前流通过 L2（时长未知）兜底放行，等待 Media3 确认真实时长。 */
    var isUnverifiedDuration: Boolean = false
        private set
    /** L2 放行期间累计的有效播放时长（毫秒），用于判断切歌时是否听满 10 秒。 */
    var unverifiedListenedMs: Long = 0L
        private set
    private var lastPlayingPositionMs: Long? = null
    /** 当前曲目运行时已实测不合格的平台集合，重新换源时排除以避免死循环。 */
    private val _excludedPlatforms = mutableSetOf<MusicPlatform>()
    val excludedPlatforms: Set<MusicPlatform> get() = _excludedPlatforms.toSet()

    // ---- 断点意图 ----

    /** 尚未被引擎确认的目标断点；引擎在该位置起播后清空。 */
    var pendingRestorePositionMs: Long? = null
        private set
    /** 恢复播放确认起播前对外展示并在失败时回退的断点。 */
    var resumePositionUntilPlaying: Long? = null
        private set

    // ---- 切项等待 ----

    /** 已请求引擎切入预置的下一项，等待实际切项回调。 */
    var waitingForTransition: Boolean = false
        private set

    // ---- 用户意图 ----

    /** 用户请求播放：解析完成后立即起播。 */
    fun requestPlay() {
        playAfterResolve = true
    }

    /** 用户暂停：解析完成后保持暂停。 */
    fun requestPause() {
        playAfterResolve = false
    }

    /** 用户续播：确认起播前以 [positionMs] 作为失败回退断点，传空表示不保留断点。 */
    fun requestResume(positionMs: Long?) {
        playAfterResolve = true
        resumePositionUntilPlaying = positionMs
    }

    /** 用户定位：已有的续播断点跟随新位置；[pinPending] 为 true 时同时改写待确认断点。 */
    fun requestSeek(positionMs: Long, pinPending: Boolean) {
        if (resumePositionUntilPlaying != null) resumePositionUntilPlaying = positionMs
        if (pinPending) pendingRestorePositionMs = positionMs
    }

    // ---- 引擎确认 ----

    /** 续播断点不再需要：引擎已起播，或已切入其他曲目。 */
    fun clearResumePosition() {
        resumePositionUntilPlaying = null
    }

    /** 引擎已到达待确认断点。 */
    fun consumePendingRestore() {
        pendingRestorePositionMs = null
    }

    /** 记录已核对的引擎时长。 */
    fun markDurationChecked(durationMs: Long) {
        checkedDurationMs = durationMs
    }

    /** 标记当前流处于 L2 时长未知观察期，从 [startPositionMs] 起计听歌时长。 */
    fun observeUnverifiedDuration(startPositionMs: Long) {
        isUnverifiedDuration = true
        unverifiedListenedMs = 0L
        lastPlayingPositionMs = startPositionMs.coerceAtLeast(0L)
    }

    /** L2 观察期内记录 PLAYING 态进度推进。 */
    fun recordPlayingProgress(positionMs: Long) {
        if (!isUnverifiedDuration) return
        val safePos = positionMs.coerceAtLeast(0L)
        val prev = lastPlayingPositionMs
        if (prev != null && safePos > prev) {
            val delta = safePos - prev
            // 仅计入正常播放推进，过滤大幅 seek 跳点（单次回调上限 15s）。
            if (delta <= 15_000L) {
                unverifiedListenedMs += delta
            }
        }
        lastPlayingPositionMs = safePos
    }

    /** Media3 已确认时长合格（或已完成清理），退出 L2 未验证观察期。 */
    fun confirmDurationVerified() {
        isUnverifiedDuration = false
        lastPlayingPositionMs = null
    }

    /** 记录当前曲目运行时实测不合格的平台。 */
    fun excludePlatform(platform: MusicPlatform) {
        _excludedPlatforms += platform
    }

    /** 切歌或用户主动重试时清空本曲排除平台集合。 */
    fun clearExcludedPlatforms() {
        _excludedPlatforms.clear()
    }

    /** 当前资源的引擎错误已处理。 */
    fun markErrorHandled() {
        hasHandledCurrentError = true
    }

    /** 记录当前资源是否来自其他平台以及实际播放平台与目标曲目。 */
    fun markSourceSwitched(
        switched: Boolean,
        platform: MusicPlatform? = activeSourcePlatform,
        sourceTrack: Track? = if (switched) activeSourceTrack else null
    ) {
        isCurrentTrackSwitched = switched
        activeSourcePlatform = platform
        activeSourceTrack = if (switched) sourceTrack else null
    }

    // ---- 切项等待 ----

    /** 已请求引擎切入预置的下一项：清空断点意图并保持起播意图。 */
    fun awaitTransition() {
        waitingForTransition = true
        clearPositions()
        playAfterResolve = true
    }

    /** 不再等待切项回调。 */
    fun leaveTransition() {
        waitingForTransition = false
    }

    // ---- 装载与交付 ----

    /** 开始一次装载：进入解析态并清除上一次交付的引擎绑定与曲目级校验标记，同时记录断点意图。 */
    fun beginLoad(
        playWhenReady: Boolean,
        preserveSwitchedFlag: Boolean,
        startPositionMs: Long,
        resumeFailurePositionMs: Long?
    ) {
        isResolving = true
        playAfterResolve = playWhenReady
        detachEngine()
        hasHandledCurrentError = false
        checkedDurationMs = null
        activeCachedInvalidated = false
        confirmDurationVerified()
        if (!preserveSwitchedFlag) {
            isCurrentTrackSwitched = false
            activeSourcePlatform = null
            activeSourceTrack = null
        }
        resumePositionUntilPlaying = resumeFailurePositionMs
        pendingRestorePositionMs = startPositionMs.takeIf { it > 0L || resumeFailurePositionMs != null }
    }

    /** 装载入口：记录手选来源与换源前的引擎媒体 ID；自动解析且非降级回滚时不保留回滚点。 */
    fun beginSourceSwitch(selected: Track?, previous: String?, preserveQualityDowngrade: Boolean = false) {
        if (preserveQualityDowngrade) {
            previousResource = previous
            return
        }
        if (selected == null) {
            rollback = null
            rollbackSourceTrack = null
            isQualityDowngradeRollback = false
        }
        manualSelection = selected
        previousResource = previous
    }

    /** 结束解析态，不改变引擎绑定与断点。 */
    fun endResolving() {
        isResolving = false
    }

    /** 手选换源前记住可回滚的已交付资源。 */
    fun armRollback() {
        rollback = activeResource
        rollbackSourceTrack = activeSourceTrack
        isQualityDowngradeRollback = false
    }

    /** 弱网临时降级前记住可回滚的已交付资源（不污染 manualSelection）。 */
    fun armQualityDowngradeRollback() {
        rollback = activeResource
        rollbackSourceTrack = activeSourceTrack
        isQualityDowngradeRollback = true
    }

    /** 取出回滚点；无论是否使用都不再保留。 */
    fun takeRollback(): Resolution.Ready? {
        val previous = rollback
        rollback = null
        return previous
    }

    /** 消耗弱网降级回滚标记并返回原值。 */
    fun consumeQualityDowngradeRollback(): Boolean {
        val was = isQualityDowngradeRollback
        isQualityDowngradeRollback = false
        return was
    }

    /** 新资源已稳定进入 PLAYING 后清理不再需要的回滚点，防止后续播放中真正断网误触发回滚。 */
    fun clearRollbackOnPlaying() {
        rollback = null
        rollbackSourceTrack = null
        isQualityDowngradeRollback = false
    }

    /** 解析完成并开始交付：结束解析态，预先绑定引擎媒体 ID。 */
    fun bindEngine(mediaId: String) {
        isResolving = false
        activeEngineMediaId = mediaId
    }

    /** 引擎接收结果：成功即视为已交付，失败时撤回预绑定。 */
    fun markDelivery(prepared: Boolean) {
        hasPreparedCurrentTrack = prepared
        if (!prepared) activeEngineMediaId = null
    }

    /** 记录已交付资源及其脚本版本。 */
    fun commitResource(generation: Long?, resource: Resolution.Ready) {
        activeGeneration = generation
        activeResource = resource
        activeCachedInvalidated = false
    }

    /** 换源或降级失败后回到之前的已交付资源，并放弃本次手选/降级。 */
    fun rollbackToPrevious(previous: String, switched: Boolean, platform: MusicPlatform?) {
        activeEngineMediaId = previous
        if (!isQualityDowngradeRollback) {
            manualSelection = null
        }
        isCurrentTrackSwitched = switched
        activeSourcePlatform = platform
        activeSourceTrack = if (switched) rollbackSourceTrack else null
        rollback = null
        rollbackSourceTrack = null
        isQualityDowngradeRollback = false
        hasPreparedCurrentTrack = true
        pendingRestorePositionMs = null
    }

    /** 手选来源或降级失败后回滚：清理回滚态校验标记，并保留 [positionMs] 作为待确认断点。 */
    fun beginRollback(positionMs: Long, clearManualSelection: Boolean = true) {
        if (clearManualSelection) manualSelection = null
        checkedDurationMs = null
        hasHandledCurrentError = false
        pendingRestorePositionMs = positionMs
    }

    /** 回滚资源已由引擎接收。 */
    fun rollbackResource(resource: Resolution.Ready, switched: Boolean) {
        activeResource = resource
        isCurrentTrackSwitched = switched
        activeSourcePlatform = resource.track.platform
        activeSourceTrack = if (switched) rollbackSourceTrack ?: resource.track else null
        rollbackSourceTrack = null
    }

    /** 播完即停：资源不再属于会话，保留媒体 ID 供后续回调归属。 */
    fun markUnprepared() {
        hasPreparedCurrentTrack = false
    }

    /** 已交付资源的条目资料更新（如补齐封面），资源身份不变。 */
    fun relabelActiveResource(metadata: Track) {
        activeResource = activeResource?.copy(track = metadata)
    }

    /** 缓存清空或关闭后，作废指向本地缓存分片的活跃资源，避免单曲循环复用已删除的磁盘文件。 */
    fun invalidateCachedActiveResource() {
        if (activeResource?.target is EnginePlayTarget.Cached) {
            activeResource = null
            activeCachedInvalidated = true
        }
    }

    // ---- 场景迁移 ----

    /** 起播取消或超时：回到暂停意图并解除引擎绑定，只保留 [positionMs] 作为下次续播的断点。 */
    fun abortLoad(positionMs: Long) {
        playAfterResolve = false
        detachEngine()
        clearPositions()
        pendingRestorePositionMs = positionMs
    }

    /** 播放结束且没有下一项：解除引擎绑定并回到暂停意图，清掉待确认断点。 */
    fun endPlayback() {
        detachEngine()
        playAfterResolve = false
        pendingRestorePositionMs = null
    }

    /** 单曲循环复用已交付资源：清除时长核对与待确认断点，保持起播意图。 */
    fun replayResource() {
        checkedDurationMs = null
        pendingRestorePositionMs = null
        playAfterResolve = true
    }

    /** 准备或恢复解码失败：当前资源不再可用，但下次仍从同一断点重新装载。 */
    fun retainRestoreAfterFailure(resumePositionMs: Long) {
        hasPreparedCurrentTrack = false
        pendingRestorePositionMs = pendingRestorePositionMs ?: resumePositionMs
    }

    /** 以快照恢复会话：解除引擎绑定并清空曲目上下文，只保留 [positionMs] 作为待确认断点。 */
    fun adoptRestoredPosition(positionMs: Long) {
        detachEngine()
        resetTrackContext()
        pendingRestorePositionMs = positionMs
        resumePositionUntilPlaying = null
    }

    /** 系统已接管并切入恢复资源：绑定到该资源，并把恢复位置同时记为两种断点意图。 */
    fun acceptSystemResume(acceptance: SystemResumeAcceptance, mediaId: String) {
        activeGeneration = acceptance.generation
        activeResource = acceptance.result.copy(track = acceptance.resource)
        pendingRestorePositionMs = acceptance.positionMs
        resumePositionUntilPlaying = acceptance.positionMs
        hasPreparedCurrentTrack = true
        activeEngineMediaId = mediaId
        isCurrentTrackSwitched = acceptance.resource.platform != acceptance.original.platform ||
            acceptance.resource.id != acceptance.original.id
        activeSourcePlatform = acceptance.resource.platform
        activeSourceTrack = if (isCurrentTrackSwitched) acceptance.resource else null
    }

    /** 系统已在播放队列中的当前曲目：直接绑定到该曲目，不经过解析。 */
    fun adoptSystemPlayback(mediaId: String?, generation: Long?, platform: MusicPlatform? = null) {
        hasPreparedCurrentTrack = mediaId != null
        activeEngineMediaId = mediaId
        activeGeneration = generation
        activeCachedInvalidated = false
        activeSourcePlatform = platform
        activeSourceTrack = null
    }

    // ---- 通用重置 ----

    /** 解除与底层引擎资源的绑定，之后的引擎回调不再归属当前曲目。 */
    fun detachEngine() {
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
    }

    /** 清空全部断点意图。 */
    fun clearPositions() {
        pendingRestorePositionMs = null
        resumePositionUntilPlaying = null
    }

    /** 清空曲目级上下文：时长核对、错误处理、换源标记、手选来源、回滚点与已交付资源。 */
    fun resetTrackContext() {
        checkedDurationMs = null
        hasHandledCurrentError = false
        isCurrentTrackSwitched = false
        activeSourcePlatform = null
        activeSourceTrack = null
        manualSelection = null
        rollback = null
        rollbackSourceTrack = null
        isQualityDowngradeRollback = false
        activeResource = null
        confirmDurationVerified()
        clearExcludedPlatforms()
    }

    /** 回到空闲：解除引擎绑定、清空断点意图与时长核对，不保留旧曲目上下文。 */
    fun resetIdle() {
        detachEngine()
        clearPositions()
        checkedDurationMs = null
        isCurrentTrackSwitched = false
        activeSourcePlatform = null
        activeSourceTrack = null
        rollbackSourceTrack = null
        activeCachedInvalidated = false
        confirmDurationVerified()
        clearExcludedPlatforms()
    }

    /** 确认新资源已由引擎切入：结束解析态并记录新的已交付资源与断点意图。 */
    fun commitPrepared(
        mediaId: String,
        generation: Long?,
        resource: Resolution.Ready?,
        restorePositionMs: Long?
    ) {
        isResolving = false
        hasPreparedCurrentTrack = true
        activeEngineMediaId = mediaId
        activeGeneration = generation
        activeResource = resource
        manualSelection = null
        rollback = null
        rollbackSourceTrack = null
        hasHandledCurrentError = false
        checkedDurationMs = null
        activeCachedInvalidated = false
        clearExcludedPlatforms()
        if (resource != null && !resource.durationVerified && resource.target is EnginePlayTarget.Stream) {
            observeUnverifiedDuration(restorePositionMs ?: 0L)
        } else {
            confirmDurationVerified()
        }
        pendingRestorePositionMs = restorePositionMs
    }

    /** 作废当前交付：结束解析态并解除引擎绑定。 */
    fun invalidateActive() {
        isResolving = false
        detachEngine()
    }

    /** 播放失败但需保留断点供后续 play()/resume 恢复时记录待恢复位置。 */
    fun retainPositionOnFailure(positionMs: Long) {
        pendingRestorePositionMs = positionMs.coerceAtLeast(0L)
    }
}
