package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality

/**
 * 引擎媒体项回调的决策入参：只含判断所需的值。
 * 与队列、预置窗口相关的查询由控制器在调用前算好，决策函数不持有任何回调。
 */
internal class EngineItemChangeInput(
    val naturallyEnded: Boolean,
    val isResolving: Boolean,
    val hasPreparedCurrentTrack: Boolean,
    /** 引擎当前采样就是回调的媒体项，即切项已经真实发生。 */
    val transitioned: Boolean,
    val plan: PrefetchManager.Plan?,
    val revoked: PrefetchManager.Plan?,
    /** 预置目标在最新队列中的索引；队列条目已变化时为空。 */
    val planIndex: Int?,
    /** 撤销目标在最新队列中唯一对应的索引；已删除或重复时为空。 */
    val revokedIndex: Int?,
    val currentQuality: AudioQuality,
    /** 回调的媒体项不是当前已交付的资源。 */
    val leftCurrentItem: Boolean,
    val stopAfterCurrent: Boolean,
    val playAfterResolve: Boolean,
    val pendingRestorePositionMs: Long?,
    val resumePositionUntilPlaying: Long?
)

/** 引擎切项回调的处理决策，由控制器负责执行副作用。 */
internal sealed interface EngineItemChangeDecision {
    /** 忽略本次回调（主动解析期、旧队列残留或无法归属的窗口）。 */
    data object Ignore : EngineItemChangeDecision

    /**
     * 按新目标重建播放：先暂停，必要时切换队列索引后再装载。
     * [followQueue] 为 true 时目标由控制器按最新队列选取下一项，此时 [selectIndex] 为空。
     */
    data class Rebuild(
        val selectIndex: Int?,
        val positionMs: Long,
        val playWhenReady: Boolean,
        val resumeFailurePositionMs: Long? = null,
        /** 为 true 时由控制器在装载前询问自然结束监听是否接管播放。 */
        val checkNaturalEnded: Boolean = false,
        val followQueue: Boolean = false
    ) : EngineItemChangeDecision

    /** 播完即停：停止引擎并交给自然结束收尾。 */
    data object StopAfterCurrent : EngineItemChangeDecision

    /** 已确认切入预置或撤销项，同步会话与队列。 */
    data class Enter(
        val index: Int,
        val entered: PrefetchManager.Plan?,
        /** 从撤销窗口定位到目标时，先清除引擎中残留的预置后续项。 */
        val clearUpcoming: Boolean = false
    ) : EngineItemChangeDecision
}

/**
 * 根据引擎切项回调与预置/撤销窗口决定处理方式。
 * 纯函数：不触碰引擎、队列或会话，也不产生随机数等副作用。
 */
internal fun decideEngineItemChange(input: EngineItemChangeInput): EngineItemChangeDecision {
    if (input.isResolving || !input.hasPreparedCurrentTrack) return EngineItemChangeDecision.Ignore
    val plan = input.plan
    val planIndex = input.planIndex
    if (plan != null && plan.quality != input.currentQuality) {
        // 预置资源按旧音质解析，切入后按最新偏好音质重建，避免界面与实际音频不一致。
        return EngineItemChangeDecision.Rebuild(
            selectIndex = planIndex,
            positionMs = input.pendingRestorePositionMs ?: 0L,
            playWhenReady = input.playAfterResolve,
            resumeFailurePositionMs = input.resumePositionUntilPlaying
        )
    }
    val revoked = input.revoked
    if (input.naturallyEnded && input.stopAfterCurrent && input.transitioned && revoked != null &&
        (input.leftCurrentItem || revoked.instance != 0L)
    ) return EngineItemChangeDecision.StopAfterCurrent
    if (planIndex == null) {
        // 改模式或插队时，服务可能在清除预置前已经真正推进。仅凭回调或同曲通知不能改队列。
        if (!input.transitioned || revoked == null ||
            !input.leftCurrentItem && revoked.instance == 0L
        ) return EngineItemChangeDecision.Ignore
        val actual = input.revokedIndex
        if (actual == null) {
            // 已删除或重复 ID 的目标无法可靠定位，按最新队列重新选取。
            return EngineItemChangeDecision.Rebuild(
                selectIndex = null,
                positionMs = 0L,
                playWhenReady = true,
                checkNaturalEnded = input.naturallyEnded,
                followQueue = true
            )
        }
        if (revoked.invalidated) {
            return EngineItemChangeDecision.Rebuild(
                selectIndex = actual,
                positionMs = 0L,
                playWhenReady = input.playAfterResolve
            )
        }
        if (revoked.quality != input.currentQuality) {
            return EngineItemChangeDecision.Rebuild(
                selectIndex = actual,
                positionMs = input.pendingRestorePositionMs ?: 0L,
                playWhenReady = input.playAfterResolve,
                resumeFailurePositionMs = input.resumePositionUntilPlaying
            )
        }
        return EngineItemChangeDecision.Enter(actual, plan ?: revoked, clearUpcoming = true)
    }
    return EngineItemChangeDecision.Enter(planIndex, plan ?: revoked, clearUpcoming = false)
}
