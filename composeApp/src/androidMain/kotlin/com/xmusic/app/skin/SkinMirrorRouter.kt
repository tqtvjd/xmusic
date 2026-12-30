package com.xmusic.app.skin

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 皮肤仓库国内加速与直连路由枚举。
 */
internal enum class SkinMirrorRoute(
    val host: String,
    val prefix: String
) {
    GHPROXY_NET("ghproxy.net", "https://ghproxy.net/"),
    GH_PROXY_ORG("gh-proxy.org", "https://gh-proxy.org/"),
    GHFAST_TOP("ghfast.top", "https://ghfast.top/"),
    GH_LLKK("gh.llkk.cc", "https://gh.llkk.cc/"),
    MOEYY("github.moeyy.xyz", "https://github.moeyy.xyz/"),
    OFFICIAL("github.com", "");
}

/**
 * 独立皮肤仓库（`tqtvjd/xmusic-skins`）多线路国内加速与下载前连通性探活路由器。
 *
 * - 仅对官方皮肤仓库白名单前缀启用加速重写，防止第三方 URL 被意外拼接代理。
 * - 按官方目标域（`raw` 与 `github`）分区缓存胜出线路（TTL 5 分钟），避免仅支持 `raw` 的代理污染下载链路。
 * - 并发探活使用独立作用域 + `CompletableDeferred`，首个可用线路立即胜出返回，不被慢阻塞 Socket 拖死。
 * - 失败降权带 3 分钟自动恢复 TTL；全部线路降权时自动清空重试。
 */
internal object SkinMirrorRouter {

    const val OFFICIAL_INDEX_URL =
        "https://raw.githubusercontent.com/tqtvjd/xmusic-skins/main/skins.json"

    private const val ROUTE_CACHE_TTL_MS = 5L * 60_000L
    private const val DEMOTE_TTL_MS = 3L * 60_000L

    private val OFFICIAL_URL_PREFIXES = listOf(
        "https://raw.githubusercontent.com/tqtvjd/xmusic-skins/",
        "https://github.com/tqtvjd/xmusic-skins/"
    )

    private data class CachedRoute(
        val route: SkinMirrorRoute,
        val cachedAtMs: Long
    )

    private val probeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val probeMutex = Mutex()
    private val demotedUntilMs = ConcurrentHashMap<String, Long>()
    private val cachedRoutes = ConcurrentHashMap<String, CachedRoute>()

    fun isOfficialSkinRepoUrl(url: String): Boolean {
        val trimmed = url.trim()
        return OFFICIAL_URL_PREFIXES.any { trimmed.startsWith(it, ignoreCase = false) }
    }

    fun rewriteForRoute(officialUrl: String, route: SkinMirrorRoute): String {
        val trimmed = officialUrl.trim()
        if (!isOfficialSkinRepoUrl(trimmed) || route == SkinMirrorRoute.OFFICIAL) {
            return trimmed
        }
        return route.prefix + trimmed
    }

    internal fun bucketKeyForUrl(url: String): String {
        val host = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase().orEmpty()
        return if (host == "raw.githubusercontent.com") "raw" else "github"
    }

    internal fun resolveRouteByUrl(candidateUrl: String): SkinMirrorRoute? {
        val host = runCatching { URI(candidateUrl.trim()).host }.getOrNull()?.lowercase() ?: return null
        return SkinMirrorRoute.entries.firstOrNull { it.host == host }
            ?: if (host == "raw.githubusercontent.com") SkinMirrorRoute.OFFICIAL else null
    }

    private fun activeDemotedHosts(nowMs: Long): Set<String> {
        val expired = mutableListOf<String>()
        val active = HashSet<String>()
        for ((host, untilMs) in demotedUntilMs) {
            if (nowMs >= untilMs) {
                expired += host
            } else {
                active += host
            }
        }
        expired.forEach { demotedUntilMs.remove(it) }
        if (active.size >= SkinMirrorRoute.entries.size) {
            demotedUntilMs.clear()
            return emptySet()
        }
        return active
    }

    fun orderedRoutes(
        preferredRoute: SkinMirrorRoute?,
        demoted: Set<String>
    ): List<SkinMirrorRoute> {
        val all = SkinMirrorRoute.entries
        val healthy = mutableListOf<SkinMirrorRoute>()
        val fallback = mutableListOf<SkinMirrorRoute>()
        if (preferredRoute != null && preferredRoute.host !in demoted) {
            healthy += preferredRoute
        }
        for (route in all) {
            if (route == preferredRoute) continue
            if (route.host in demoted) {
                fallback += route
            } else {
                healthy += route
            }
        }
        if (preferredRoute != null && preferredRoute.host in demoted) {
            fallback += preferredRoute
        }
        return healthy + fallback
    }

    fun orderedCandidates(
        officialUrl: String,
        preferredRoute: SkinMirrorRoute?,
        demoted: Set<String>
    ): List<String> {
        val trimmed = officialUrl.trim()
        if (!isOfficialSkinRepoUrl(trimmed)) return listOf(trimmed)
        return orderedRoutes(preferredRoute, demoted).map { rewriteForRoute(trimmed, it) }.distinct()
    }

    /**
     * 针对已缓存的最优线路重写缩略图地址（未命中缓存时使用默认第一加速线路，不阻塞 UI）。
     */
    fun rewriteWithCachedRoute(url: String?, nowMs: Long = System.currentTimeMillis()): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (!isOfficialSkinRepoUrl(trimmed)) return trimmed
        val demoted = activeDemotedHosts(nowMs)
        val bucket = bucketKeyForUrl(trimmed)
        val cached = cachedRoutes[bucket]?.takeIf {
            it.route.host !in demoted && nowMs - it.cachedAtMs < ROUTE_CACHE_TTL_MS
        }?.route
        val route = cached
            ?: SkinMirrorRoute.entries.firstOrNull { it.host !in demoted }
            ?: SkinMirrorRoute.GHPROXY_NET
        return rewriteForRoute(trimmed, route)
    }

    fun markRouteFailed(candidateUrl: String, nowMs: Long = System.currentTimeMillis()) {
        val matched = resolveRouteByUrl(candidateUrl) ?: return
        demotedUntilMs[matched.host] = nowMs + DEMOTE_TTL_MS
        cachedRoutes.entries.removeIf { it.value.route == matched }
    }

    fun markRouteSucceeded(candidateUrl: String, officialUrl: String? = null, nowMs: Long = System.currentTimeMillis()) {
        val matched = resolveRouteByUrl(candidateUrl) ?: return
        demotedUntilMs.remove(matched.host)
        val bucket = bucketKeyForUrl(officialUrl ?: candidateUrl)
        cachedRoutes[bucket] = CachedRoute(matched, nowMs)
    }

    /**
     * 先探活确认当前网络下最快的可用加速线路，再返回按优先级排列的候选 URL 列表。
     */
    suspend fun resolveCandidates(
        url: String,
        probeOfficialUrl: String = url
    ): List<String> {
        val trimmed = url.trim()
        if (!isOfficialSkinRepoUrl(trimmed)) return listOf(trimmed)
        val now = System.currentTimeMillis()
        val best = probeBestRoute(probeOfficialUrl = probeOfficialUrl)
        return orderedCandidates(trimmed, best, activeDemotedHosts(now))
    }

    internal suspend fun probeBestRoute(
        probeOfficialUrl: String = OFFICIAL_INDEX_URL,
        nowMs: () -> Long = { System.currentTimeMillis() },
        probeCall: suspend (String) -> Boolean = { target -> AndroidSkinDownloader.probeUrl(target) }
    ): SkinMirrorRoute? = withContext(Dispatchers.IO) {
        val bucket = bucketKeyForUrl(probeOfficialUrl)
        val now = nowMs()
        val demoted = activeDemotedHosts(now)
        val current = cachedRoutes[bucket]
        if (current != null && current.route.host !in demoted && now - current.cachedAtMs < ROUTE_CACHE_TTL_MS) {
            return@withContext current.route
        }
        probeMutex.withLock {
            val recheckNow = nowMs()
            val recheckDemoted = activeDemotedHosts(recheckNow)
            val recheck = cachedRoutes[bucket]
            if (recheck != null && recheck.route.host !in recheckDemoted && recheckNow - recheck.cachedAtMs < ROUTE_CACHE_TTL_MS) {
                return@withLock recheck.route
            }
            val routes = orderedRoutes(null, recheckDemoted)
            val winner = raceProbe(
                routes = routes,
                probeOfficialUrl = probeOfficialUrl,
                probeCall = probeCall
            )
            if (winner != null) {
                demotedUntilMs.remove(winner.host)
                cachedRoutes[bucket] = CachedRoute(winner, nowMs())
            }
            winner
        }
    }

    internal suspend fun raceProbe(
        routes: List<SkinMirrorRoute>,
        probeOfficialUrl: String,
        probeCall: suspend (String) -> Boolean
    ): SkinMirrorRoute? {
        if (routes.isEmpty()) return null
        val winnerDeferred = CompletableDeferred<SkinMirrorRoute?>()
        val remaining = AtomicInteger(routes.size)
        val jobs = routes.map { route ->
            val targetUrl = rewriteForRoute(probeOfficialUrl, route)
            probeScope.launch {
                val ok = try {
                    probeCall(targetUrl)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    false
                }
                if (ok) {
                    winnerDeferred.complete(route)
                } else if (remaining.decrementAndGet() == 0) {
                    winnerDeferred.complete(null)
                }
            }
        }
        return try {
            winnerDeferred.await()
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    internal fun resetForTest() {
        cachedRoutes.clear()
        demotedUntilMs.clear()
    }
}
