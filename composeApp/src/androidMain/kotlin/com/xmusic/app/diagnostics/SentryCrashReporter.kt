package com.xmusic.app.diagnostics

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.FeedbackSubmission
import com.xmusic.core.model.FeedbackSubmitResult
import com.xmusic.core.model.UserFeedbackReporter
import io.sentry.Attachment
import io.sentry.Breadcrumb
import io.sentry.Hint
import io.sentry.Sentry
import io.sentry.SentryLevel
import io.sentry.SentryOptions
import io.sentry.android.core.SentryAndroid
import io.sentry.protocol.Feedback
import io.sentry.protocol.User
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SENTRY_PLUGIN_TAG = "SentryCrashReporter"
private const val DIAG_PREFS_NAME = "xmusic_diagnostics"
private const val KEY_ANON_INSTALL_ID = "anon_install_id"
private const val NON_FATAL_THROTTLE_WINDOW_MS = 60_000L
private const val FEEDBACK_COOLDOWN_MS = 60_000L
private const val FEEDBACK_MIN_LENGTH = 5
private const val FEEDBACK_MAX_LENGTH = 500
private const val FEEDBACK_CONTACT_MAX_LENGTH = 100
private const val MAX_DIAGNOSTIC_ATTACHMENT_BYTES = 64 * 1024

/**
 * Sentry 崩溃与用户反馈上报插件实现（仅封装第三方 SDK 细节，外部通过 [CrashReporter] / [UserFeedbackReporter] 契约交互）。
 *
 * 合规与额度说明：
 * 1. AndroidManifest 已禁用 `io.sentry.auto-init`，仅在用户同意许可协议后由宿主调用 [initialize]；
 * 2. 关闭性能 Tracing、默认 PII 采集及自动截图，并对瞬时网络噪音和重复非致命异常做节流，保护免费版月度配额；
 * 3. 用户主动提交意见反馈时支持附带脱敏诊断日志附件，并执行 60 秒防刷冷却。
 */
internal class SentryCrashReporter(
    context: Context,
    private val dsn: String,
    private val isDebug: Boolean,
    private val appVersion: String,
    private val versionCode: Int,
    private val proguardUuid: String = "",
    private val extraDataProvider: () -> Map<String, String> = { emptyMap() }
) : CrashReporter, UserFeedbackReporter {

    private val appContext = context.applicationContext
    private val initialized = AtomicBoolean(false)
    private val nonFatalLastSentAt = ConcurrentHashMap<String, Long>()
    private val lastFeedbackElapsedMs = AtomicLong(-FEEDBACK_COOLDOWN_MS)

    override val id: String = "sentry"
    override val isEnabled: Boolean = dsn.isNotBlank()

    override fun initialize() {
        if (!isEnabled || !initialized.compareAndSet(false, true)) return
        try {
            val deviceModel = buildDeviceModelLabel()
            val anonInstallId = getOrCreateAnonInstallId()
            SentryAndroid.init(appContext) { options ->
                options.dsn = dsn
                options.release = "${appContext.packageName}@$appVersion+$versionCode"
                options.environment = if (isDebug) "debug" else "production"
                if (proguardUuid.isNotBlank()) {
                    options.proguardUuid = proguardUuid
                }
                // 免费版额度保护与隐私收口：专注崩溃与反馈，不开启性能采样、默认 PII 及自动截图。
                options.tracesSampleRate = 0.0
                options.isSendDefaultPii = false
                options.isAttachScreenshot = false
                options.isAttachViewHierarchy = false
                options.maxBreadcrumbs = 100
                options.isDebug = false

                options.beforeSend = SentryOptions.BeforeSendCallback { event, _ ->
                    val throwable = event.throwable
                    if (throwable != null && shouldDropNoiseThrowable(throwable, event.isCrashed)) {
                        return@BeforeSendCallback null
                    }
                    event.setExtra("os_version", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    event.setExtra("rom_display", Build.DISPLAY.orEmpty().take(120))
                    event.setExtra("battery_opt_ignored", isIgnoringBatteryOptimizations().toString())
                    runCatching { extraDataProvider() }.getOrNull()?.forEach { (k, v) ->
                        event.setExtra(k, DiagnosticLogBuffer.redactSensitiveText(v).take(200))
                    }
                    event
                }
            }
            Sentry.setUser(User().apply { this.id = anonInstallId })
            Sentry.setTag("device_model", deviceModel)
            Log.d(SENTRY_PLUGIN_TAG, "Sentry 崩溃上报插件已初始化 (debug=$isDebug, model=$deviceModel)")
        } catch (error: Throwable) {
            initialized.set(false)
            Log.w(SENTRY_PLUGIN_TAG, "Sentry 崩溃上报插件初始化失败，已自动降级", error)
        }
    }

    override fun recordBreadcrumb(tag: String, message: String) {
        if (!initialized.get()) return
        runCatching {
            val safeMsg = DiagnosticLogBuffer.redactSensitiveText(message).take(256)
            val crumb = Breadcrumb().apply {
                category = tag.take(32)
                this.message = safeMsg
                level = SentryLevel.INFO
            }
            Sentry.addBreadcrumb(crumb)
        }
    }

    override fun setContext(key: String, value: String) {
        if (!initialized.get()) return
        runCatching {
            val safeValue = DiagnosticLogBuffer.redactSensitiveText(value).take(200)
            Sentry.setExtra(key.take(50), safeValue)
        }
    }

    override fun recordNonFatal(throwable: Throwable, tag: String, message: String?) {
        if (!initialized.get()) return
        if (throwable is CancellationException) return
        if (shouldDropNoiseThrowable(throwable, isCrashed = false)) return
        val throttleKey = "${tag.take(32)}:${throwable::class.java.name}"
        val now = SystemClock.elapsedRealtime()
        val prev = nonFatalLastSentAt[throttleKey]
        if (prev != null && now - prev < NON_FATAL_THROTTLE_WINDOW_MS) return
        nonFatalLastSentAt[throttleKey] = now

        runCatching {
            val safeMsg = message?.takeIf { it.isNotBlank() }
                ?.let { DiagnosticLogBuffer.redactSensitiveText(it).take(256) }
            Sentry.captureException(throwable) { scope ->
                scope.setTag("non_fatal_tag", tag.take(32))
                if (safeMsg != null) {
                    scope.setExtra("non_fatal_message", safeMsg)
                }
            }
        }
    }

    override fun remainingCooldownSeconds(): Int {
        val elapsed = SystemClock.elapsedRealtime() - lastFeedbackElapsedMs.get()
        if (elapsed >= FEEDBACK_COOLDOWN_MS) return 0
        return ((FEEDBACK_COOLDOWN_MS - elapsed + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    override suspend fun submitFeedback(submission: FeedbackSubmission): FeedbackSubmitResult {
        if (!isEnabled || !initialized.get()) {
            return FeedbackSubmitResult.Disabled
        }
        val remaining = remainingCooldownSeconds()
        if (remaining > 0) {
            return FeedbackSubmitResult.Cooldown(remaining)
        }
        val trimmedMessage = submission.message.trim()
        if (trimmedMessage.length < FEEDBACK_MIN_LENGTH) {
            return FeedbackSubmitResult.Failed("反馈内容至少需要 $FEEDBACK_MIN_LENGTH 个字")
        }
        if (trimmedMessage.length > FEEDBACK_MAX_LENGTH) {
            return FeedbackSubmitResult.Failed("反馈内容请控制在 $FEEDBACK_MAX_LENGTH 字以内")
        }
        val trimmedContact = submission.contact?.trim()?.take(FEEDBACK_CONTACT_MAX_LENGTH).orEmpty()

        return withContext(Dispatchers.IO) {
            runCatching {
                val safeMessage = DiagnosticLogBuffer.redactSensitiveText(trimmedMessage)
                val fullMessage = buildString {
                    append(safeMessage)
                    if (trimmedContact.isNotBlank() && !looksLikeEmail(trimmedContact)) {
                        append("\n\n[联系方式] ")
                        append(trimmedContact)
                    }
                }
                val feedback = Feedback(fullMessage).apply {
                    if (trimmedContact.isNotBlank()) {
                        if (looksLikeEmail(trimmedContact)) {
                            contactEmail = trimmedContact
                        } else {
                            name = trimmedContact
                        }
                    }
                }
                val hint = Hint()
                if (submission.includeDiagnostics) {
                    val report = CrashDiagnosticsManager.buildDiagnosticReport(appContext)
                    val bytes = truncateUtf8(report, MAX_DIAGNOSTIC_ATTACHMENT_BYTES)
                    hint.addAttachment(Attachment(bytes, "xmusic-diagnostics.txt", "text/plain; charset=utf-8"))
                }
                Sentry.captureFeedback(feedback, hint) { scope ->
                    scope.setExtra("feedback_with_diagnostics", submission.includeDiagnostics.toString())
                    scope.setExtra("os_version", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    scope.setExtra("rom_display", Build.DISPLAY.orEmpty().take(120))
                    if (trimmedContact.isNotBlank()) {
                        scope.setExtra("feedback_contact", trimmedContact)
                    }
                    runCatching { extraDataProvider() }.getOrNull()?.forEach { (k, v) ->
                        scope.setExtra(k, DiagnosticLogBuffer.redactSensitiveText(v).take(200))
                    }
                }
                lastFeedbackElapsedMs.set(SystemClock.elapsedRealtime())
                FeedbackSubmitResult.Submitted
            }.getOrElse { error ->
                Log.w(SENTRY_PLUGIN_TAG, "提交意见反馈失败", error)
                FeedbackSubmitResult.Failed("提交失败，请稍后重试")
            }
        }
    }

    private fun shouldDropNoiseThrowable(throwable: Throwable, isCrashed: Boolean): Boolean {
        if (isCrashed) return false
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 6) {
            if (
                current is CancellationException ||
                current is UnknownHostException ||
                current is SocketTimeoutException ||
                current is ConnectException ||
                current is SSLException
            ) {
                return true
            }
            if (current is IOException && current.message?.contains("Canceled", ignoreCase = true) == true) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun looksLikeEmail(value: String): Boolean {
        val at = value.indexOf('@')
        return at > 0 && at < value.lastIndex && !value.any { it.isWhitespace() } && value.indexOf('.', at) > at + 1
    }

    private fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        if (raw.size <= maxBytes) return raw
        return raw.copyOf(maxBytes)
    }

    private fun buildDeviceModelLabel(): String {
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        return when {
            manufacturer.isEmpty() -> model
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }.ifBlank { "unknown" }
    }

    /**
     * 生成仅存在于当前安装的纯随机匿名 UUID（不读取硬件标识、卸载即重置），
     * 用于在合规前提下准确统计崩溃影响设备数。
     */
    private fun getOrCreateAnonInstallId(): String {
        val prefs = appContext.getSharedPreferences(DIAG_PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_ANON_INSTALL_ID, null)?.takeIf { it.isNotBlank() }
        if (existing != null) return existing
        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_ANON_INSTALL_ID, generated).apply()
        return generated
    }

    private fun isIgnoringBatteryOptimizations(): Boolean = runCatching {
        val pm = appContext.getSystemService(PowerManager::class.java)
        pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
    }.getOrDefault(false)
}
