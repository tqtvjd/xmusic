package com.xmusic.core.model

/**
 * 可插拔的崩溃与诊断上报契约（纯跨平台接口，零第三方 SDK 耦合）。
 *
 * 业务层与日志层只依赖本接口；底层实现可在 DI 装配处无痛切换或组合（如 Bugly、Sentry、Cloudflare Worker 等），
 * 无需修改任何业务代码。
 */
interface CrashReporter {
    /** 插件唯一标识（如 "bugly"、"sentry"、"worker"）。 */
    val id: String

    /** 当前插件是否已完成有效配置（例如已注入 AppID / DSN / 上报地址）。 */
    val isEnabled: Boolean

    /**
     * 初始化上报插件（必须幂等，且仅在用户同意许可与隐私协议后由宿主触发）。
     */
    fun initialize()

    /**
     * 记录关键运行面包屑（传入前或实现内应保证敏感信息已脱敏）。
     */
    fun recordBreadcrumb(tag: String, message: String)

    /**
     * 写入附随崩溃的脱敏上下文键值对（如播放状态、平台、音质）。
     */
    fun setContext(key: String, value: String)

    /**
     * 上报已捕获但需关注的非致命异常（如后台前台服务受限、IPC 异常、脚本沙箱崩溃）。
     */
    fun recordNonFatal(throwable: Throwable, tag: String = "NonFatal", message: String? = null)

    /**
     * 记录按周期限频的特征事件（默认 24 小时同一 category+key 最多上报一次），
     * 用于统计暂未支持的能力或关键降级路径的真实触发情况。
     */
    fun recordRateLimitedEvent(
        category: String,
        key: String,
        message: String,
        tags: Map<String, String> = emptyMap(),
        extras: Map<String, String> = emptyMap(),
        windowMs: Long = 24L * 60L * 60L * 1000L
    ) = Unit
}

/**
 * 空实现：用于单测、未配置上报凭证或显式关闭上报的场景。
 */
object NoOpCrashReporter : CrashReporter {
    override val id: String = "noop"
    override val isEnabled: Boolean = false
    override fun initialize() = Unit
    override fun recordBreadcrumb(tag: String, message: String) = Unit
    override fun setContext(key: String, value: String) = Unit
    override fun recordNonFatal(throwable: Throwable, tag: String, message: String?) = Unit
}

/**
 * 组合式插件分发器：支持挂载 0 个、1 个或多个 [CrashReporter] 实现，并提供幂等初始化与单插件故障隔离。
 */
class CompositeCrashReporter(
    plugins: List<CrashReporter>
) : CrashReporter {

    private val activePlugins: List<CrashReporter> = plugins.filter { it.isEnabled }
    private var initialized: Boolean = false

    override val id: String = if (activePlugins.isEmpty()) {
        "composite(empty)"
    } else {
        activePlugins.joinToString("+") { it.id }
    }

    override val isEnabled: Boolean
        get() = activePlugins.isNotEmpty()

    override fun initialize() {
        if (initialized || activePlugins.isEmpty()) return
        initialized = true
        activePlugins.forEach { plugin ->
            runCatching { plugin.initialize() }
        }
    }

    override fun recordBreadcrumb(tag: String, message: String) {
        if (!initialized) return
        activePlugins.forEach { plugin ->
            runCatching { plugin.recordBreadcrumb(tag, message) }
        }
    }

    override fun setContext(key: String, value: String) {
        if (!initialized) return
        activePlugins.forEach { plugin ->
            runCatching { plugin.setContext(key, value) }
        }
    }

    override fun recordNonFatal(throwable: Throwable, tag: String, message: String?) {
        if (!initialized) return
        activePlugins.forEach { plugin ->
            runCatching { plugin.recordNonFatal(throwable, tag, message) }
        }
    }

    override fun recordRateLimitedEvent(
        category: String,
        key: String,
        message: String,
        tags: Map<String, String>,
        extras: Map<String, String>,
        windowMs: Long
    ) {
        if (!initialized) return
        activePlugins.forEach { plugin ->
            runCatching {
                plugin.recordRateLimitedEvent(category, key, message, tags, extras, windowMs)
            }
        }
    }
}
