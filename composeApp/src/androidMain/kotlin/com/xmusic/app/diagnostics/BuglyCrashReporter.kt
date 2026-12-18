package com.xmusic.app.diagnostics

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.tencent.bugly.crashreport.BuglyLog
import com.tencent.bugly.crashreport.CrashReport
import com.xmusic.core.model.CrashReporter
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val BUGLY_PLUGIN_TAG = "BuglyCrashReporter"
private const val DIAG_PREFS_NAME = "xmusic_diagnostics"
private const val KEY_ANON_INSTALL_ID = "anon_install_id"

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
            val deviceModel = buildDeviceModelLabel()
            val anonInstallId = getOrCreateAnonInstallId()
            val strategy = CrashReport.UserStrategy(appContext).apply {
                this.appVersion = this@BuglyCrashReporter.appVersion
                this.deviceModel = deviceModel
                this.deviceID = anonInstallId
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
                        extra["os_version"] = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                        extra["rom_display"] = Build.DISPLAY.orEmpty().take(120)
                        extra["battery_opt_ignored"] = isIgnoringBatteryOptimizations().toString()
                        runCatching { extraDataProvider() }.getOrNull()?.forEach { (k, v) ->
                            extra[k] = DiagnosticLogBuffer.redactSensitiveText(v).take(200)
                        }
                        return extra
                    }
                })
            }
            CrashReport.setDeviceModel(appContext, deviceModel)
            CrashReport.setDeviceId(appContext, anonInstallId)
            CrashReport.setIsDevelopmentDevice(appContext, isDebug)
            CrashReport.initCrashReport(appContext, appId, isDebug, strategy)
            Log.d(BUGLY_PLUGIN_TAG, "Bugly 崩溃上报插件已初始化 (debug=$isDebug, model=$deviceModel)")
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
