package com.xmusic.bench

import com.xmusic.core.model.AppLogger
import java.io.File
import java.util.Collections
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 脱敏 `[PlaybackPerf]` 日志与引擎结果收集器：
 * - 严格过滤 `scope=PREFETCH` 后台预取，仅统计前台采样；
 * - 显式区分 `HEADER`（轻量流头命中）与 `UNVERIFIED_NO_MMR`（无头且无平台兜底探测）；
 * - 生成脱敏 Markdown 与 JSON 报表，绝不落盘曲名、直链 URL 或脚本路径。
 */
class BenchMetricsCollector(
    private val verboseLog: Boolean = false
) : AppLogger {

    private val rawEvents = Collections.synchronizedList(mutableListOf<Map<String, String>>())

    override fun playback(tag: String, message: String) {
        if (verboseLog) {
            println("[P/$tag] $message")
        }
        captureIfPerf(message)
    }

    override fun d(tag: String, message: String) {
        if (verboseLog && message.contains("[PlaybackPerf]")) {
            println("[D/$tag] $message")
        }
        captureIfPerf(message)
    }

    override fun w(tag: String, message: String, throwable: Throwable?) {
        if (verboseLog) {
            println("[W/$tag] $message")
        }
        captureIfPerf(message)
    }

    override fun e(tag: String, message: String, throwable: Throwable?) {
        if (verboseLog) {
            println("[E/$tag] $message")
        }
        captureIfPerf(message)
    }

    private fun captureIfPerf(message: String) {
        val idx = message.indexOf(PERF_PREFIX)
        if (idx < 0) return
        val payload = message.substring(idx + PERF_PREFIX.length).trim()
        val parsed = parseKv(payload)
        if (parsed["scope"] == "PREFETCH") return
        rawEvents.add(parsed)
    }

    /**
     * 读取并清空本轮单曲收集到的前台性能事件，供单曲结算指标提取。
     */
    fun drainAttemptEvents(): List<Map<String, String>> {
        synchronized(rawEvents) {
            val copy = rawEvents.toList()
            rawEvents.clear()
            return copy
        }
    }

    companion object {
        private const val PERF_PREFIX = "[PlaybackPerf]"
        private val KV_REGEX = Regex("""([A-Za-z0-9_]+)=([^\s]+)""")
        private val reportJson = Json {
            prettyPrint = true
            encodeDefaults = true
        }

        internal fun parseKv(payload: String): Map<String, String> =
            KV_REGEX.findAll(payload).associate { it.groupValues[1] to it.groupValues[2] }

        internal fun percentile(values: List<Long>, p: Double): Double? {
            if (values.isEmpty()) return null
            val ordered = values.sorted()
            if (ordered.size == 1) return ordered[0].toDouble()
            val rank = (ordered.size - 1) * (p / 100.0)
            val lo = floor(rank).toInt()
            val hi = ceil(rank).toInt()
            if (lo == hi) return ordered[lo].toDouble()
            return ordered[lo] + (ordered[hi] - ordered[lo]) * (rank - lo)
        }

        /**
         * 基于单曲观测事件与引擎起播结果构建脱敏单曲指标。
         */
        fun buildAttemptMetrics(
            index: Int,
            originalPlatform: String,
            requestedQuality: String,
            events: List<Map<String, String>>,
            succeeded: Boolean,
            actualPlatform: String?,
            actualQuality: String?,
            wallElapsedMs: Long,
            errorKind: String?,
            hasFallbackProbe: Boolean
        ): BenchAttemptMetrics {
            val summary = events.lastOrNull { it["event"] == "RESOLVE_SUMMARY" }
            val ready = events.lastOrNull { it["event"] == "PLAYING_READY" }
            val loadEnd = events.lastOrNull { it["event"] == "LOAD_END" }
            val probes = events.filter { it["event"] == "PROBE" }
            val candidateCount = events.count { it["event"] == "CANDIDATE_START" }
            val earlyTimeout = events.any { it["event"] == "RACE_STAGE" && it["stage"] == "EARLY_TIMEOUT" }
            val resolveCooldown = events.count {
                it["event"] == "RESOLVE_SUMMARY" && it["errorKind"] == "COOLDOWN"
            }
            val altCooldown = events.count {
                it["event"] == "RACE_STAGE" && it["stage"] == "ALT_QUALITY" && it["reason"] == "COOLDOWN"
            }
            val loadEndCooldown = if (loadEnd?.get("errorKind") == "COOLDOWN" && resolveCooldown == 0) 1 else 0
            val cooldownCount = resolveCooldown + altCooldown + loadEndCooldown

            val reqId = (ready?.get("reqId") ?: summary?.get("reqId") ?: loadEnd?.get("reqId"))?.toLongOrNull()
            val srcPlatform = actualPlatform
                ?: ready?.get("srcPlatform")
                ?: summary?.get("srcPlatform")
                ?: "none"
            val switched = succeeded && srcPlatform != "none" && srcPlatform != originalPlatform

            val resolveMs = summary?.get("ms")?.toLongOrNull()
                ?: ready?.get("resolveMs")?.toLongOrNull()
            val probeMs = probes.lastOrNull()?.get("ms")?.toLongOrNull()
            val totalMs = ready?.get("totalMs")?.toLongOrNull()
                ?: loadEnd?.get("totalMs")?.toLongOrNull()
                ?: wallElapsedMs

            val lastProbe = probes.lastOrNull()
            val probeSource = when {
                lastProbe == null -> if (hasFallbackProbe) "NONE" else "UNVERIFIED_NO_MMR"
                lastProbe["source"] == "HEADER" -> "HEADER"
                lastProbe["outcome"] == "UNKNOWN" && !hasFallbackProbe -> "UNVERIFIED_NO_MMR"
                else -> lastProbe["source"] ?: if (hasFallbackProbe) "FALLBACK" else "UNVERIFIED_NO_MMR"
            }

            return BenchAttemptMetrics(
                index = index,
                reqId = reqId,
                platform = originalPlatform,
                srcPlatform = srcPlatform,
                switched = switched,
                ok = succeeded,
                reqQuality = requestedQuality,
                actualQuality = actualQuality ?: ready?.get("quality") ?: summary?.get("quality"),
                resolveMs = resolveMs,
                probeMs = probeMs,
                totalMs = totalMs,
                probeSource = probeSource,
                candidateCount = candidateCount,
                earlyTimeout = earlyTimeout,
                cooldownCount = cooldownCount,
                errorKind = if (succeeded) null else (errorKind ?: loadEnd?.get("errorKind") ?: "UNKNOWN")
            )
        }

        /**
         * 汇总生成脱敏压测报告。
         */
        fun summarize(
            config: BenchConfig,
            attempts: List<BenchAttemptMetrics>
        ): BenchReport {
            val hasFallback = config.simulateFallbackProbeMs != null
            val total = attempts.size
            val succeededList = attempts.filter { it.ok }
            val succeeded = succeededList.size
            val switched = succeededList.count { it.switched }

            val totalMsValues = succeededList.map { it.totalMs }
            val resolveMsValues = succeededList.mapNotNull { it.resolveMs }
            val probeMsValues = attempts.mapNotNull { it.probeMs }

            val byPlatform = attempts.groupBy { it.platform }.entries
                .sortedBy { it.key }
                .map { (platform, list) ->
                    val pSucc = list.filter { it.ok }
                    val pSwitched = pSucc.count { it.switched }
                    val pTotals = pSucc.map { it.totalMs }
                    val pResolves = pSucc.mapNotNull { it.resolveMs }
                    val pProbes = list.mapNotNull { it.probeMs }
                    BenchPlatformSummary(
                        platform = platform,
                        total = list.size,
                        succeeded = pSucc.size,
                        successRatePct = pct(pSucc.size, list.size),
                        switchedCount = pSwitched,
                        switchRatePct = pct(pSwitched, pSucc.size),
                        totalP50Ms = percentile(pTotals, 50.0),
                        totalP90Ms = percentile(pTotals, 90.0),
                        totalMaxMs = pTotals.maxOrNull()?.toDouble(),
                        resolveP50Ms = percentile(pResolves, 50.0),
                        probeP50Ms = percentile(pProbes, 50.0),
                        headerProbeCount = list.count { it.probeSource == "HEADER" },
                        unverifiedProbeCount = list.count { it.probeSource == "UNVERIFIED_NO_MMR" },
                        avgCandidateCount = if (list.isEmpty()) 0.0 else list.sumOf { it.candidateCount }.toDouble() / list.size,
                        earlyTimeoutCount = list.count { it.earlyTimeout },
                        cooldownCount = list.sumOf { it.cooldownCount }
                    )
                }

            return BenchReport(
                mode = config.mode.name,
                requestedQuality = config.resolvedQuality.lxKey,
                coldCache = config.coldCache,
                hasFallbackProbe = hasFallback,
                totalAttempts = total,
                succeededAttempts = succeeded,
                successRatePct = pct(succeeded, total),
                switchedAttempts = switched,
                switchRatePct = pct(switched, succeeded),
                totalP50Ms = percentile(totalMsValues, 50.0),
                totalP90Ms = percentile(totalMsValues, 90.0),
                totalMaxMs = totalMsValues.maxOrNull()?.toDouble(),
                resolveP50Ms = percentile(resolveMsValues, 50.0),
                resolveP90Ms = percentile(resolveMsValues, 90.0),
                probeP50Ms = percentile(probeMsValues, 50.0),
                probeP90Ms = percentile(probeMsValues, 90.0),
                headerProbeCount = attempts.count { it.probeSource == "HEADER" },
                unverifiedProbeCount = attempts.count { it.probeSource == "UNVERIFIED_NO_MMR" },
                avgCandidateCount = if (attempts.isEmpty()) 0.0 else attempts.sumOf { it.candidateCount }.toDouble() / attempts.size,
                earlyTimeoutCount = attempts.count { it.earlyTimeout },
                cooldownCount = attempts.sumOf { it.cooldownCount },
                platformSummaries = byPlatform,
                attempts = attempts
            )
        }

        /**
         * 渲染脱敏 Markdown 报告（不含曲名、直链 URL 或脚本路径）。
         */
        fun renderMarkdown(report: BenchReport): String = buildString {
            appendLine("# XMusic Windows 纯 JVM 换源压测报告（脱敏）")
            appendLine()
            appendLine("- **换源策略**：`${report.mode}`")
            appendLine("- **请求音质**：`${report.requestedQuality}`")
            appendLine("- **冷缓存**：`${report.coldCache}`")
            appendLine("- **兜底探测（模拟 MMR）**：`${if (report.hasFallbackProbe) "开启" else "关闭（仅流头直通，未命中标记 UNVERIFIED_NO_MMR）"}`")
            appendLine("- **总样本 / 成功**：`${report.totalAttempts}` / `${report.succeededAttempts}`（成功率 `${fmtPct(report.successRatePct)}`）")
            appendLine("- **换源成功数 / 换源率**：`${report.switchedAttempts}`（`${fmtPct(report.switchRatePct)}`）")
            appendLine("- **端到端耗时**：P50 `${fmtMs(report.totalP50Ms)}` · P90 `${fmtMs(report.totalP90Ms)}` · Max `${fmtMs(report.totalMaxMs)}`")
            appendLine("- **解析耗时**：P50 `${fmtMs(report.resolveP50Ms)}` · P90 `${fmtMs(report.resolveP90Ms)}`")
            appendLine("- **探测耗时**：P50 `${fmtMs(report.probeP50Ms)}` · P90 `${fmtMs(report.probeP90Ms)}`")
            appendLine("- **探测来源拆分**：`HEADER=${report.headerProbeCount}` / `UNVERIFIED_NO_MMR=${report.unverifiedProbeCount}`")
            appendLine("- **单曲候选均值**：`${String.format(Locale.US, "%.2f", report.avgCandidateCount)}` · `EARLY_TIMEOUT=${report.earlyTimeoutCount}` · `COOLDOWN=${report.cooldownCount}`")
            appendLine()
            appendLine("## 分平台统计")
            appendLine()
            appendLine("| 平台 | 成功率 | 换源率 | Total P50 | Total P90 | Probe P50 | HEADER / NO_MMR | 候选均值 | EARLY_TIMEOUT | COOLDOWN |")
            appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |")
            for (p in report.platformSummaries) {
                appendLine(
                    "| `${p.platform}` | ${fmtPct(p.successRatePct)} (${p.succeeded}/${p.total}) | " +
                        "${fmtPct(p.switchRatePct)} (${p.switchedCount}/${p.succeeded}) | " +
                        "${fmtMs(p.totalP50Ms)} | ${fmtMs(p.totalP90Ms)} | ${fmtMs(p.probeP50Ms)} | " +
                        "${p.headerProbeCount} / ${p.unverifiedProbeCount} | " +
                        "${String.format(Locale.US, "%.2f", p.avgCandidateCount)} | ${p.earlyTimeoutCount} | ${p.cooldownCount} |"
                )
            }
            appendLine()
            appendLine("## 逐曲脱敏明细")
            appendLine()
            appendLine("| # | 原平台 | 实际源 | 换源 | 结果 | 请求/实际音质 | Total | Resolve | Probe | 探测来源 | 候选数 | 错误类型 |")
            appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |")
            for (a in report.attempts) {
                val status = if (a.ok) "OK" else "FAIL"
                val q = "${a.reqQuality}/${a.actualQuality ?: "-"}"
                appendLine(
                    "| ${a.index} | `${a.platform}` | `${a.srcPlatform}` | ${if (a.switched) "是" else "否"} | " +
                        "$status | `$q` | ${a.totalMs} ms | ${a.resolveMs?.let { "$it ms" } ?: "-"} | " +
                        "${a.probeMs?.let { "$it ms" } ?: "-"} | `${a.probeSource}` | ${a.candidateCount} | `${a.errorKind ?: "-"}` |"
                )
            }
        }

        /**
         * 导出脱敏 Markdown 与 JSON 报表至指定目录。
         */
        fun writeReports(report: BenchReport, outputDir: File): Pair<File, File> {
            outputDir.mkdirs()
            val mdFile = File(outputDir, "latest-report.md")
            val jsonFile = File(outputDir, "latest-report.json")
            mdFile.writeText(renderMarkdown(report), Charsets.UTF_8)
            jsonFile.writeText(reportJson.encodeToString(report), Charsets.UTF_8)
            return mdFile to jsonFile
        }

        /**
         * 渲染多组同曲 A/B 对照脱敏 Markdown 报表（以第 1 组为基线计算 Δ 变化）。
         */
        fun renderAbComparisonMarkdown(results: List<Pair<String, BenchReport>>): String = buildString {
            appendLine("# XMusic Windows 纯 JVM 同曲 A/B 策略对照报告（脱敏）")
            appendLine()
            val baseline = results.firstOrNull()?.second
            appendLine("| 变体 | 成功率 | 换源率 | Total P50 | Total P90 | Total Max | 探测 P50 | 候选均值 | 相对基线 (P50 / P90) |")
            appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |")
            for ((name, report) in results) {
                val deltaStr = if (baseline == null || report === baseline) {
                    "基线"
                } else {
                    "${fmtDeltaMs(report.totalP50Ms, baseline.totalP50Ms)} / ${fmtDeltaMs(report.totalP90Ms, baseline.totalP90Ms)}"
                }
                appendLine(
                    "| `$name` | ${fmtPct(report.successRatePct)} (${report.succeededAttempts}/${report.totalAttempts}) | " +
                        "${fmtPct(report.switchRatePct)} | ${fmtMs(report.totalP50Ms)} | ${fmtMs(report.totalP90Ms)} | " +
                        "${fmtMs(report.totalMaxMs)} | ${fmtMs(report.probeP50Ms)} | " +
                        "${String.format(Locale.US, "%.2f", report.avgCandidateCount)} | $deltaStr |"
                )
            }
            appendLine()
            for ((name, report) in results) {
                appendLine("## 变体 `$name` 分平台明细")
                appendLine()
                appendLine("| 平台 | 成功率 | 换源率 | Total P50 | Total P90 | Probe P50 | 候选均值 |")
                appendLine("| :--- | :--- | :--- | :--- | :--- | :--- | :--- |")
                for (p in report.platformSummaries) {
                    appendLine(
                        "| `${p.platform}` | ${fmtPct(p.successRatePct)} (${p.succeeded}/${p.total}) | " +
                            "${fmtPct(p.switchRatePct)} | ${fmtMs(p.totalP50Ms)} | ${fmtMs(p.totalP90Ms)} | " +
                            "${fmtMs(p.probeP50Ms)} | ${String.format(Locale.US, "%.2f", p.avgCandidateCount)} |"
                    )
                }
                appendLine()
            }
        }

        /**
         * 导出脱敏 A/B 对照 Markdown 报表至指定目录。
         */
        fun writeAbComparisonReport(results: List<Pair<String, BenchReport>>, outputDir: File): File {
            outputDir.mkdirs()
            val file = File(outputDir, "latest-ab-report.md")
            file.writeText(renderAbComparisonMarkdown(results), Charsets.UTF_8)
            return file
        }

        private fun fmtDeltaMs(current: Double?, baseline: Double?): String {
            if (current == null || baseline == null) return "-"
            val diff = current - baseline
            val sign = if (diff > 0) "+" else ""
            return String.format(Locale.US, "%s%.0f ms", sign, diff)
        }

        private fun pct(num: Int, den: Int): Double =
            if (den <= 0) 0.0 else (num * 100.0) / den

        private fun fmtPct(v: Double): String = String.format(Locale.US, "%.1f%%", v)

        private fun fmtMs(v: Double?): String =
            if (v == null) "-" else String.format(Locale.US, "%.0f ms", v)
    }
}
