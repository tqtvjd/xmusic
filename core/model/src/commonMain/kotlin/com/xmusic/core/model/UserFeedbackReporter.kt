package com.xmusic.core.model

/**
 * 用户主动提交的意见反馈内容（纯跨平台领域模型）。
 *
 * @property message 反馈正文（必填，建议已做前后空白裁剪）。
 * @property contact 可选联系方式（邮箱 / QQ / 微信等，便于维护者必要时回访）。
 * @property includeDiagnostics 是否附带脱敏后的本地运行诊断摘要（默认开启，不含音源脚本或隐私内容）。
 */
data class FeedbackSubmission(
    val message: String,
    val contact: String? = null,
    val includeDiagnostics: Boolean = true
)

/**
 * 用户意见反馈提交结果。
 */
sealed interface FeedbackSubmitResult {
    /** 已提交至上报通道（或进入 SDK 离线重试队列，网络恢复后自动送达）。 */
    data object Submitted : FeedbackSubmitResult

    /** 触发防刷冷却，需等待剩余秒数后再试。 */
    data class Cooldown(val remainingSeconds: Int) : FeedbackSubmitResult

    /** 当前构建未启用在线反馈或用户尚未同意协议。 */
    data object Disabled : FeedbackSubmitResult

    /** 输入校验不通过或提交发生异常。 */
    data class Failed(val reason: String) : FeedbackSubmitResult
}

/**
 * 可插拔的用户意见反馈上报契约（纯跨平台接口，零第三方 SDK 耦合）。
 */
interface UserFeedbackReporter {
    /** 当前反馈上报通道是否可用（已配置有效 DSN 且已完成初始化）。 */
    val isEnabled: Boolean

    /** 距离下次允许提交的剩余冷却秒数（0 表示可立即提交）。 */
    fun remainingCooldownSeconds(): Int = 0

    /** 异步提交用户反馈（实现内负责脱敏、可选诊断摘要附加与防刷冷却）。 */
    suspend fun submitFeedback(submission: FeedbackSubmission): FeedbackSubmitResult
}

/**
 * 空实现：用于单测、未配置反馈通道或显式关闭上报的场景。
 */
object NoOpUserFeedbackReporter : UserFeedbackReporter {
    override val isEnabled: Boolean = false
    override suspend fun submitFeedback(submission: FeedbackSubmission): FeedbackSubmitResult =
        FeedbackSubmitResult.Disabled
}
