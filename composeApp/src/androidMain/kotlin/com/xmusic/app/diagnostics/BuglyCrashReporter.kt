package com.xmusic.app.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import com.tencent.bugly.crashreport.BuglyLog
import com.tencent.bugly.crashreport.CrashReport
import com.xmusic.core.model.CrashReporter
import java.util.concurrent.atomic.AtomicBoolean

private const val BUGLY_PLUGIN_TAG = "BuglyCrashReporter"

/**
 * 腾讯 Bugly 崩溃上报插件实现（仅封装第三方 SDK 细节，外部通过 [CrashReporter] 契约交互）。
 *
 * 替换说明：未来若切换为 Sentry 或 Cloudflare Worker，只需新增实现类并在 `AndroidAppModule`
 * 替换插件列表，业务代码零改动。
 */
internal class BuglyCrashReporter(
    context: Context,
    private val appId: String,
    private val isDebug: Boolean,
    private val appVersion: String,
    private val extraDataProvider: () -> Map<String, String> = { emptyMap() }
) : CrashReporter {

    private val appContext = context.applicationContext
    private val initialized = AtomicBoolean(false)

    override val id: String = "bugly"
    override val isEnabled: Boolean = appId.isNotBlank()

    override fun initialize() {
        if (!isEnabled || !initialized.compareAndSet(false, true)) return
        try {
            val strategy = CrashReport.UserStrategy(appContext).apply {
                this.appVersion = this@BuglyCrashReporter.appVersion
                // 延迟上报避开冷启动高峰，减少首帧争抢。
                appReportDelay = 5_000L
                setCrashHandleCallback(object : CrashReport.CrashHandleCallback() {
                    override fun onCrashHandleStart(
                        crashType: Int,
                        errorType: String?,
                        errorMessage: String?,
                        errorStack: String?
                    ): MutableMap<String, String> {
                        val extra = LinkedHashMap<String, String>()
                        runCatching { extraDataProvider() }.getOrNull()?.forEach { (k, v) ->
                            extra[k] = DiagnosticLogBuffer.redactSensitiveText(v).take(200)
                        }
                        return extra
                    }
                })
            }
            CrashReport.setDeviceModel(appContext, Build.MODEL)
            CrashReport.setIsDevelopmentDevice(appContext, isDebug)
            CrashReport.initCrashReport(appContext, appId, isDebug, strategy)
            Log.d(BUGLY_PLUGIN_TAG, "Bugly 崩溃上报插件已初始化 (debug=$isDebug)")
        } catch (error: Throwable) {
            initialized.set(false)
            Log.w(BUGLY_PLUGIN_TAG, "Bugly 崩溃上报插件初始化失败，已自动降级", error)
        }
    }

    override fun recordBreadcrumb(tag: String, message: String) {
        if (!initialized.get()) return
        runCatching {
            val safeMsg = DiagnosticLogBuffer.redactSensitiveText(message).take(256)
            BuglyLog.i(tag.take(32), safeMsg)
        }
    }

    override fun setContext(key: String, value: String) {
        if (!initialized.get()) return
        runCatching {
            val safeValue = DiagnosticLogBuffer.redactSensitiveText(value).take(200)
            CrashReport.putUserData(appContext, key.take(50), safeValue)
        }
    }

    override fun recordNonFatal(throwable: Throwable, tag: String, message: String?) {
        if (!initialized.get()) return
        runCatching {
            if (!message.isNullOrBlank()) {
                val safeMsg = DiagnosticLogBuffer.redactSensitiveText(message).take(256)
                BuglyLog.e(tag.take(32), safeMsg)
            }
            CrashReport.postCatchedException(throwable)
        }
    }
}
