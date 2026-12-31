package com.xmusic.bench

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.player.TrackResolveTimingPolicy
import java.io.File
import kotlinx.serialization.json.Json

private val benchConfigJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * Windows 纯 JVM 换源压测入口（使用 `suspend fun main`，不引入 `runBlocking`）。
 */
suspend fun main(args: Array<String>) {
    val configPath = System.getProperty("xmusic.bench.config")?.trim()?.takeIf { it.isNotEmpty() }
        ?: args.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        ?: error("请通过 -Dxmusic.bench.config=<json路径> 或命令行首参传入压测配置文件路径")

    val configFile = File(configPath)
    require(configFile.isFile) { "压测配置文件不存在: $configPath" }
    val config = benchConfigJson.decodeFromString<BenchConfig>(configFile.readText(Charsets.UTF_8))

    val samplerCollector = BenchMetricsCollector(verboseLog = config.verboseLog)
    val samplerStack = BenchAssembly.createProductionStack(config, samplerCollector)
    val rawScript: String
    val sampledTracks: List<Track>
    try {
        rawScript = loadScriptText(samplerStack, config.scriptPath)
            ?: error("无法读取或下载音源脚本")
        val initResult = samplerStack.scriptEngine.loadScript(rawScript, scriptId = "bench-sampler")
        if (initResult is AppResult.Failure) {
            error("脚本初始化失败: ${initResult.error.message}")
        }
        sampledTracks = sampleTracks(samplerStack, config)
        if (sampledTracks.isEmpty()) {
            error("未抽样到任何待压测曲目，请检查 platforms 与网络状态")
        }
    } finally {
        samplerStack.close()
    }

    if (config.abVariants.isNotEmpty()) {
        val abResults = mutableListOf<Pair<String, BenchReport>>()
        for (variant in config.abVariants) {
            val variantConfig = config.copy(
                mode = variant.mode ?: config.mode,
                quality = variant.quality ?: config.quality
            )
            val defaults = TrackResolveTimingPolicy()
            val timingPolicy = TrackResolveTimingPolicy(
                preSearchDelayMs = variant.preSearchDelayMs ?: defaults.preSearchDelayMs,
                primaryGraceMs = variant.primaryGraceMs ?: defaults.primaryGraceMs,
                aggregatePrimaryGraceMs = variant.aggregatePrimaryGraceMs ?: defaults.aggregatePrimaryGraceMs,
                earlyAlternativeMs = variant.earlyAlternativeMs ?: defaults.earlyAlternativeMs,
                slowAlternativeMs = variant.slowAlternativeMs ?: defaults.slowAlternativeMs,
                trustedAlternativeMs = variant.trustedAlternativeMs ?: defaults.trustedAlternativeMs
            )
            println("\n>>> 开始运行变体 [${variant.name}]（曲数=${sampledTracks.size}, timing=$timingPolicy）")
            val report = runSingleBench(variantConfig, rawScript, sampledTracks, timingPolicy)
            abResults += variant.name to report
        }
        val abMarkdown = BenchMetricsCollector.renderAbComparisonMarkdown(abResults)
        val abFile = BenchMetricsCollector.writeAbComparisonReport(abResults, File(config.outputDir))
        println()
        println(abMarkdown)
        println("脱敏 A/B 对照报表已保存: ${abFile.absolutePath}")
    } else {
        println("已抽样 ${sampledTracks.size} 首曲目，模式=${config.mode}，音质=${config.resolvedQuality.lxKey}，冷缓存=${config.coldCache}")
        val report = runSingleBench(config, rawScript, sampledTracks, TrackResolveTimingPolicy())
        val (mdFile, jsonFile) = BenchMetricsCollector.writeReports(report, File(config.outputDir))
        println()
        println(BenchMetricsCollector.renderMarkdown(report))
        println("脱敏报表已保存: ${mdFile.absolutePath}")
        println("JSON 数据已保存: ${jsonFile.absolutePath}")
    }
}

private suspend fun runSingleBench(
    config: BenchConfig,
    rawScript: String,
    tracks: List<Track>,
    timingPolicy: TrackResolveTimingPolicy
): BenchReport {
    val collector = BenchMetricsCollector(verboseLog = config.verboseLog)
    val stack = BenchAssembly.createProductionStack(config, collector, timingPolicy)
    return try {
        val initResult = stack.scriptEngine.loadScript(rawScript, scriptId = "bench-source")
        if (initResult is AppResult.Failure) {
            error("脚本初始化失败: ${initResult.error.message}")
        }
        val runner = PlaybackBenchRunner(
            config = config,
            controller = stack.controller,
            engine = stack.engine,
            collector = collector,
            sessionDispatcher = stack.sessionDispatcher,
            onBeforeTrack = { track ->
                if (config.coldCache) {
                    stack.repository.invalidatePlayUrlCache(track, null)
                }
            }
        )
        runner.run(tracks)
    } finally {
        stack.close()
    }
}

private suspend fun loadScriptText(stack: BenchProductionStack, scriptPath: String): String? {
    val trimmed = scriptPath.trim()
    if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        val response = stack.httpClient.execute(HttpRequestSpec(url = trimmed))
        return (response as? AppResult.Success)?.data?.body
    }
    val file = File(trimmed)
    return if (file.isFile) file.readText(Charsets.UTF_8) else null
}

private suspend fun sampleTracks(stack: BenchProductionStack, config: BenchConfig): List<Track> {
    val platforms = config.platforms.mapNotNull { MusicPlatform.fromId(it) }
    if (platforms.isEmpty()) return emptyList()

    val collected = mutableListOf<Track>()
    val seenIds = mutableSetOf<String>()
    val limit = config.maxTracks.coerceAtLeast(1)

    when (config.sampleSource) {
        BenchSampleSource.LEADERBOARD -> {
            val perPlatform = ((limit + platforms.size - 1) / platforms.size).coerceAtLeast(1)
            for (platform in platforms) {
                if (collected.size >= limit) break
                val firstBoard = stack.repository.getLeaderboards(platform).firstOrNull() ?: continue
                val detailResult = stack.repository.getLeaderboardTracks(platform, firstBoard.bangId, page = 1, limit = 20)
                val tracks = (detailResult as? AppResult.Success)?.data?.tracks.orEmpty()
                var added = 0
                for (track in tracks) {
                    if (collected.size >= limit || added >= perPlatform) break
                    if (seenIds.add(track.id)) {
                        collected += track
                        added++
                    }
                }
            }
        }
        BenchSampleSource.KEYWORDS -> {
            val perBucket = (limit / (platforms.size * config.keywords.size.coerceAtLeast(1))).coerceAtLeast(1)
            for (platform in platforms) {
                for (kw in config.keywords) {
                    if (collected.size >= limit) break
                    val searchRes = stack.repository.search(platform, kw, page = 1, limit = perBucket + 2)
                    val tracks = (searchRes as? AppResult.Success)?.data?.tracks.orEmpty()
                    var added = 0
                    for (track in tracks) {
                        if (collected.size >= limit || added >= perBucket) break
                        if (seenIds.add(track.id)) {
                            collected += track
                            added++
                        }
                    }
                }
            }
        }
    }
    return collected
}
