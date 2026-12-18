package com.xmusic.app.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val DIAG_TAG = "XMusicDiagnostics"
private const val DIAG_DIR_NAME = "diagnostics"
private const val ERROR_LOG_FILE = "error.log"
private const val ERROR_LOG_BACKUP_FILE = "error.log.1"
private const val MAX_ERROR_LOG_BYTES = 256L * 1024L
private const val MAX_CRASH_FILES = 10
private const val CRASH_FILE_PREFIX = "crash_"

/**
 * XMusic 轻量级本地黑匣子：
 * 1. 全局未捕获异常（UncaughtExceptionHandler）同步落盘并保留原系统处理链路；
 * 2. 内存环形面包屑（最近 300 条日志）+ 异步滚动错误日志（W/E 级，总上限 512 KB）；
 * 3. Android 11+ 系统进程退出原因（ApplicationExitInfo）读取，用于区分 Java 崩溃、Native 崩溃、ANR 与系统后台强杀；
 * 4. 一键组装脱敏诊断报告，供用户导出排查。
 */
object CrashDiagnosticsManager {

    private val installed = AtomicBoolean(false)
    private val ringBuffer = DiagnosticLogBuffer()
    private val logWriterExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "xmusic-diag-io").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var playbackSummaryProvider: (() -> String)? = null

    /**
     * 在 Application.onCreate 最早阶段安装全局未捕获异常处理器。
     */
    fun install(context: Context) {
        appContext = context.applicationContext
        if (!installed.compareAndSet(false, true)) return
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                writeCrashLogSync(thread, throwable)
            } catch (writeError: Throwable) {
                Log.e(DIAG_TAG, "写入崩溃日志失败", writeError)
            } finally {
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    /**
     * 注入播放状态摘要提供器（仅返回脱敏状态，不含直链与敏感字段）。
     */
    fun setPlaybackSummaryProvider(provider: () -> String) {
        playbackSummaryProvider = provider
    }

    /**
     * 记录应用日志到内存环形缓冲区；W/E 级日志同时异步落盘到滚动错误日志文件。
     */
    fun recordLog(level: String, tag: String, message: String, throwable: Throwable? = null) {
        val line = ringBuffer.append(level, tag, message, throwable)
        if (level == "W" || level == "E") {
            val ctx = appContext ?: return
            logWriterExecutor.execute {
                runCatching {
                    appendToRollingErrorLog(ctx, line, throwable)
                }
            }
        }
    }

    /**
     * 查询是否存在已记录的本地崩溃日志，供设置页提示用户导出。
     */
    fun listCrashFiles(context: Context): List<File> {
        val dir = diagnosticsDir(context)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { file ->
            file.isFile && file.name.startsWith(CRASH_FILE_PREFIX) && file.name.endsWith(".log")
        }?.sortedByDescending { it.lastModified() }.orEmpty()
    }

    /**
     * 清空本地已归档的崩溃与滚动错误日志（保留当前内存缓冲区可按需清空）。
     */
    fun clearArchivedLogs(context: Context) {
        runCatching {
            val dir = diagnosticsDir(context)
            dir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    /**
     * 生成完整脱敏诊断报告文本，供导出或分享排查（建议在 IO 线程调用）。
     */
    fun buildDiagnosticReport(context: Context): String {
        val sb = StringBuilder(8192)
        sb.appendLine("=== XMusic 诊断报告 ===")
        sb.appendLine("生成时间: ${formatDateTime(System.currentTimeMillis())}")
        sb.appendLine(buildEnvironmentHeader(context))
        sb.appendLine()
        sb.appendLine("=== 当前播放状态摘要 ===")
        sb.appendLine(safePlaybackSummary())
        sb.appendLine()
        sb.appendLine("=== 系统进程退出历史 (Android 11+) ===")
        sb.appendLine(collectProcessExitSummary(context))
        sb.appendLine()

        val crashFiles = listCrashFiles(context).take(3)
        sb.appendLine("=== 最近崩溃记录 (共 ${listCrashFiles(context).size} 份，展示最新 ${crashFiles.size} 份) ===")
        if (crashFiles.isEmpty()) {
            sb.appendLine("无本地崩溃记录")
        } else {
            crashFiles.forEach { file ->
                sb.appendLine("--- ${file.name} ---")
                sb.appendLine(runCatching { file.readText().take(16_384) }.getOrDefault("<读取失败>"))
            }
        }
        sb.appendLine()

        sb.appendLine("=== 最近运行轨迹 (内存最近 ${DiagnosticLogBuffer.DEFAULT_MAX_ENTRIES} 条) ===")
        val breadcrumbs = ringBuffer.snapshot()
        if (breadcrumbs.isEmpty()) {
            sb.appendLine("无")
        } else {
            breadcrumbs.forEach { sb.appendLine(it) }
        }
        sb.appendLine()

        sb.appendLine("=== 滚动错误日志 (error.log 尾部) ===")
        val errorLog = File(diagnosticsDir(context), ERROR_LOG_FILE)
        if (errorLog.exists()) {
            val tail = runCatching {
                val text = errorLog.readText()
                if (text.length > 24_000) text.takeLast(24_000) else text
            }.getOrDefault("<读取失败>")
            sb.appendLine(tail)
        } else {
            sb.appendLine("无")
        }
        return sb.toString()
    }

    /**
     * 读取 Android 11+ 系统记录的最近进程退出原因，精准区分 Java Crash / Native Crash / ANR / LMK 强杀。
     */
    fun collectProcessExitSummary(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return "当前系统低于 Android 11 (API ${Build.VERSION.SDK_INT})，不支持 ApplicationExitInfo"
        }
        return runCatching {
            val am = context.getSystemService(ActivityManager::class.java)
                ?: return@runCatching "无法获取 ActivityManager"
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
            if (reasons.isEmpty()) {
                "暂无系统进程退出记录"
            } else {
                reasons.joinToString("\n") { info ->
                    val time = formatDateTime(info.timestamp)
                    val reasonLabel = translateExitReason(info.reason)
                    val rssMb = info.rss / 1024L
                    val pssMb = info.pss / 1024L
                    val desc = DiagnosticLogBuffer.redactSensitiveText(info.description.orEmpty()).take(200)
                    "$time | $reasonLabel(code=${info.reason}, status=${info.status}) | PSS=${pssMb}MB RSS=${rssMb}MB | $desc"
                }
            }
        }.getOrElse { error ->
            "读取系统进程退出历史失败: ${error::class.java.simpleName}"
        }
    }

    private fun writeCrashLogSync(thread: Thread, throwable: Throwable) {
        val ctx = appContext ?: return
        val dir = diagnosticsDir(ctx).apply { mkdirs() }
        val now = System.currentTimeMillis()
        val file = File(dir, "$CRASH_FILE_PREFIX$now.log")
        val stackTrace = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString()

        val content = buildString(4096) {
            appendLine("时间: ${formatDateTime(now)}")
            appendLine(buildEnvironmentHeader(ctx))
            appendLine("崩溃线程: ${thread.name} (id=${thread.id})")
            appendLine("播放状态: ${safePlaybackSummary()}")
            appendLine()
            appendLine("--- 异常堆栈 ---")
            appendLine(DiagnosticLogBuffer.redactSensitiveText(stackTrace))
            appendLine("--- 最近运行轨迹 ---")
            ringBuffer.snapshot().forEach { appendLine(it) }
        }
        file.writeText(content)
        pruneOldCrashFiles(dir)
    }

    private fun appendToRollingErrorLog(context: Context, line: String, throwable: Throwable?) {
        val dir = diagnosticsDir(context).apply { mkdirs() }
        val file = File(dir, ERROR_LOG_FILE)
        if (file.exists() && file.length() >= MAX_ERROR_LOG_BYTES) {
            val backup = File(dir, ERROR_LOG_BACKUP_FILE)
            if (backup.exists()) backup.delete()
            file.renameTo(backup)
        }
        val entry = buildString {
            appendLine(line)
            if (throwable != null) {
                val topFrames = throwable.stackTrace.take(6).joinToString("\n") { "    at $it" }
                if (topFrames.isNotEmpty()) appendLine(topFrames)
            }
        }
        file.appendText(entry)
    }

    private fun pruneOldCrashFiles(dir: File) {
        val files = dir.listFiles { f ->
            f.isFile && f.name.startsWith(CRASH_FILE_PREFIX) && f.name.endsWith(".log")
        }?.sortedByDescending { it.lastModified() } ?: return
        files.drop(MAX_CRASH_FILES).forEach { it.delete() }
    }

    private fun diagnosticsDir(context: Context): File = File(context.filesDir, DIAG_DIR_NAME)

    private fun safePlaybackSummary(): String =
        runCatching { playbackSummaryProvider?.invoke() }.getOrNull().orEmpty().ifBlank { "未初始化" }

    private fun buildEnvironmentHeader(context: Context): String {
        val versionInfo = runCatching {
            @Suppress("DEPRECATION")
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            "${pkg.versionName} (${pkg.versionCode})"
        }.getOrDefault("unknown")
        val abis = Build.SUPPORTED_ABIS.joinToString(",")
        return "应用版本: $versionInfo | 设备: ${Build.MANUFACTURER} ${Build.MODEL} | " +
            "系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ABI: $abis"
    }

    private fun translateExitReason(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "Java崩溃"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native崩溃"
        ApplicationExitInfo.REASON_ANR -> "主线程无响应(ANR)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "系统低内存回收(LMK)"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "后台耗电/资源超限被杀"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "用户主动关闭/滑掉"
        ApplicationExitInfo.REASON_USER_STOPPED -> "用户强行停止"
        ApplicationExitInfo.REASON_EXIT_SELF -> "应用主动退出"
        ApplicationExitInfo.REASON_SIGNALED -> "系统信号终止"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "权限变更重启"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "进程初始化失败"
        ApplicationExitInfo.REASON_FREEZER -> "系统后台冻结中止"
        else -> "其他原因"
    }

    private fun formatDateTime(epochMs: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(epochMs))
}
