package com.xmusic.bench

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import kotlinx.serialization.Serializable

/**
 * 压测采样来源类型。
 */
@Serializable
enum class BenchSampleSource {
    /** 从各平台默认排行榜抽样。 */
    LEADERBOARD,
    /** 按关键词搜索抽样。 */
    KEYWORDS
}

/**
 * Windows 纯 JVM 换源压测配置（通常放在 `_reference/` 目录，禁止提交至仓库）。
 */
@Serializable
data class BenchConfig(
    /** 自定义源脚本本地路径或 HTTP(S) 地址。 */
    val scriptPath: String,
    /** 待压测平台 ID 列表（如 `tx`、`kw`、`kg`、`wy`、`mg`）。 */
    val platforms: List<String> = listOf("tx", "kw", "kg"),
    /** 自动换源策略模式。 */
    val mode: AutoSwitchSourceMode = AutoSwitchSourceMode.PLAYABLE_FIRST,
    /** 请求目标音质（支持 `flac`/`320k`/`128k`/`flac24bit` 或 `AudioQuality` 枚举名）。 */
    val quality: String = "flac",
    /** 抽样来源类型。 */
    val sampleSource: BenchSampleSource = BenchSampleSource.LEADERBOARD,
    /** 当 [sampleSource] 为 [BenchSampleSource.KEYWORDS] 时使用的关键词列表。 */
    val keywords: List<String> = listOf("晴天", "海阔天空", "起风了"),
    /** 单次压测最大曲目数上限（防风控护栏，默认 20）。 */
    val maxTracks: Int = 20,
    /** 曲目之间的冷却间隔（毫秒），防止短时间高频打满远端接口。 */
    val cooldownBetweenTracksMs: Long = 1_000L,
    /** 是否在每轮压测前清理 URL/换源内存缓存（纯冷态）。 */
    val coldCache: Boolean = true,
    /** 单曲等待起播/结算的最大超时时间（毫秒）。 */
    val perTrackTimeoutMs: Long = 28_000L,
    /** 可选模拟兜底探测耗时（毫秒，用于估算真机 MMR 延迟；null 表示不模拟）。 */
    val simulateFallbackProbeMs: Long? = null,
    /** 报表输出目录。 */
    val outputDir: String = "build/benchmark/jvm",
    /** 是否在终端打印脱敏 `[PlaybackPerf]` 实时事件。 */
    val verboseLog: Boolean = false,
    /** 可选 A/B 同曲对照实验组列表；非空时为每组独立初始化栈并对同一批曲目对比运行。 */
    val abVariants: List<BenchVariantConfig> = emptyList()
) {
    /** 解析后的强类型目标音质。 */
    val resolvedQuality: AudioQuality
        get() = AudioQuality.fromLxKey(quality)
            ?: AudioQuality.entries.firstOrNull { it.name.equals(quality.trim(), ignoreCase = true) }
            ?: error("不支持的压测音质配置: $quality（支持 flac / 320k / 128k / flac24bit）")
}

/**
 * 单个 A/B 对照变体配置，未指定的字段继承外层 [BenchConfig]。
 */
@Serializable
data class BenchVariantConfig(
    val name: String,
    val mode: AutoSwitchSourceMode? = null,
    val quality: String? = null,
    val preSearchDelayMs: Long? = null,
    val primaryGraceMs: Long? = null,
    val aggregatePrimaryGraceMs: Long? = null,
    val earlyAlternativeMs: Long? = null,
    val slowAlternativeMs: Long? = null,
    val trustedAlternativeMs: Long? = null
)

/**
 * 单首曲目的脱敏压测指标记录（严禁包含曲名、直链 URL 或脚本路径）。
 */
@Serializable
data class BenchAttemptMetrics(
    val index: Int,
    val reqId: Long?,
    val platform: String,
    val srcPlatform: String,
    val switched: Boolean,
    val ok: Boolean,
    val reqQuality: String,
    val actualQuality: String?,
    val resolveMs: Long?,
    val probeMs: Long?,
    val totalMs: Long,
    val probeSource: String,
    val candidateCount: Int,
    val earlyTimeout: Boolean,
    val cooldownCount: Int,
    val errorKind: String? = null
)

/**
 * 分平台汇总统计。
 */
@Serializable
data class BenchPlatformSummary(
    val platform: String,
    val total: Int,
    val succeeded: Int,
    val successRatePct: Double,
    val switchedCount: Int,
    val switchRatePct: Double,
    val totalP50Ms: Double?,
    val totalP90Ms: Double?,
    val totalMaxMs: Double?,
    val resolveP50Ms: Double?,
    val probeP50Ms: Double?,
    val headerProbeCount: Int,
    val unverifiedProbeCount: Int,
    val avgCandidateCount: Double,
    val earlyTimeoutCount: Int,
    val cooldownCount: Int
)

/**
 * 全量脱敏压测报告。
 */
@Serializable
data class BenchReport(
    val mode: String,
    val requestedQuality: String,
    val coldCache: Boolean,
    val hasFallbackProbe: Boolean,
    val totalAttempts: Int,
    val succeededAttempts: Int,
    val successRatePct: Double,
    val switchedAttempts: Int,
    val switchRatePct: Double,
    val totalP50Ms: Double?,
    val totalP90Ms: Double?,
    val totalMaxMs: Double?,
    val resolveP50Ms: Double?,
    val resolveP90Ms: Double?,
    val probeP50Ms: Double?,
    val probeP90Ms: Double?,
    val headerProbeCount: Int,
    val unverifiedProbeCount: Int,
    val avgCandidateCount: Double,
    val earlyTimeoutCount: Int,
    val cooldownCount: Int,
    val platformSummaries: List<BenchPlatformSummary>,
    val attempts: List<BenchAttemptMetrics>
)
