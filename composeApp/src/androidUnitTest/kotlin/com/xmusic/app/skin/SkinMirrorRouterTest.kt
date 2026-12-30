package com.xmusic.app.skin

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkinMirrorRouterTest {

    @AfterTest
    fun tearDown() {
        SkinMirrorRouter.resetForTest()
    }

    @Test
    fun `isOfficialSkinRepoUrl matches only official repository prefixes`() {
        assertTrue(
            SkinMirrorRouter.isOfficialSkinRepoUrl(
                "https://raw.githubusercontent.com/tqtvjd/xmusic-skins/main/skins.json"
            )
        )
        assertTrue(
            SkinMirrorRouter.isOfficialSkinRepoUrl(
                "https://github.com/tqtvjd/xmusic-skins/releases/download/spring-2027-v7/spring-2027-v7.zip"
            )
        )
        assertFalse(SkinMirrorRouter.isOfficialSkinRepoUrl("https://evil.example.com/skins.json"))
        assertFalse(SkinMirrorRouter.isOfficialSkinRepoUrl("http://raw.githubusercontent.com/tqtvjd/xmusic-skins/main/skins.json"))
    }

    @Test
    fun `orderedCandidates prioritizes preferred route and demotes failed hosts`() {
        val url = "https://github.com/tqtvjd/xmusic-skins/releases/download/v7/spring-2027-v7.zip"
        val candidates = SkinMirrorRouter.orderedCandidates(
            officialUrl = url,
            preferredRoute = SkinMirrorRoute.GH_PROXY_ORG,
            demoted = setOf(SkinMirrorRoute.GHPROXY_NET.host, SkinMirrorRoute.GHFAST_TOP.host)
        )
        assertEquals("https://gh-proxy.org/$url", candidates.first())
        assertEquals("https://ghfast.top/$url", candidates.last())
        assertEquals(SkinMirrorRoute.entries.size, candidates.size)
        assertTrue(candidates.contains(url))
    }

    @Test
    fun `third-party URLs are returned verbatim without mirror prefix`() {
        val thirdParty = "https://cdn.example.com/skins/custom.zip"
        val candidates = SkinMirrorRouter.orderedCandidates(
            officialUrl = thirdParty,
            preferredRoute = SkinMirrorRoute.GHPROXY_NET,
            demoted = emptySet()
        )
        assertEquals(listOf(thirdParty), candidates)
    }

    @Test
    fun `probeBestRoute selects fastest healthy route and caches it within TTL`() = runTest {
        var calls = 0
        var clock = 1_000L
        val winner = SkinMirrorRouter.probeBestRoute(
            probeOfficialUrl = SkinMirrorRouter.OFFICIAL_INDEX_URL,
            nowMs = { clock },
            probeCall = { target ->
                calls++
                when {
                    target.startsWith("https://gh-proxy.org/") -> {
                        delay(20)
                        true
                    }
                    target.startsWith("https://ghproxy.net/") -> {
                        delay(150)
                        true
                    }
                    else -> false
                }
            }
        )
        assertEquals(SkinMirrorRoute.GH_PROXY_ORG, winner)
        val firstBatchCalls = calls

        // 缓存期内复用，不再次探活
        clock += 60_000L
        val cached = SkinMirrorRouter.probeBestRoute(
            nowMs = { clock },
            probeCall = {
                calls++
                true
            }
        )
        assertEquals(SkinMirrorRoute.GH_PROXY_ORG, cached)
        assertEquals(firstBatchCalls, calls)
    }

    @Test
    fun `raceProbe returns immediately when fast route succeeds even if another hangs`() = runTest {
        val elapsedStart = System.currentTimeMillis()
        val winner = SkinMirrorRouter.raceProbe(
            routes = listOf(SkinMirrorRoute.GHPROXY_NET, SkinMirrorRoute.GH_PROXY_ORG),
            probeOfficialUrl = SkinMirrorRouter.OFFICIAL_INDEX_URL,
            probeCall = { target ->
                if (target.startsWith("https://gh-proxy.org/")) {
                    delay(20)
                    true
                } else {
                    delay(5_000)
                    false
                }
            }
        )
        val elapsedMs = System.currentTimeMillis() - elapsedStart
        assertEquals(SkinMirrorRoute.GH_PROXY_ORG, winner)
        assertTrue(elapsedMs < 1_000L, "raceProbe should not block on hanging route, elapsed=${elapsedMs}ms")
    }

    @Test
    fun `demoted routes expire after TTL and raw vs github buckets are isolated`() = runTest {
        val rawUrl = SkinMirrorRouter.OFFICIAL_INDEX_URL
        val releaseUrl = "https://github.com/tqtvjd/xmusic-skins/releases/download/v7/spring-2027-v7.zip"

        // raw 桶缓存 GHPROXY_NET，github 桶缓存 GH_PROXY_ORG，互不污染
        SkinMirrorRouter.markRouteSucceeded("https://ghproxy.net/$rawUrl", officialUrl = rawUrl, nowMs = 1_000L)
        SkinMirrorRouter.markRouteSucceeded("https://gh-proxy.org/$releaseUrl", officialUrl = releaseUrl, nowMs = 1_000L)
        assertEquals("https://ghproxy.net/$rawUrl", SkinMirrorRouter.rewriteWithCachedRoute(rawUrl, nowMs = 2_000L))
        assertEquals("https://gh-proxy.org/$releaseUrl", SkinMirrorRouter.rewriteWithCachedRoute(releaseUrl, nowMs = 2_000L))

        // 标记 raw 直连失败 -> 降权并在 3 分钟 TTL 后自动恢复
        SkinMirrorRouter.markRouteFailed(rawUrl, nowMs = 2_000L)
        assertEquals(SkinMirrorRoute.OFFICIAL, SkinMirrorRouter.resolveRouteByUrl(rawUrl))
        // TTL 未到期前，GH_PROXY_ORG 仍在可用列表中
        val beforeExpire = SkinMirrorRouter.rewriteWithCachedRoute(rawUrl, nowMs = 10_000L)
        assertFalse(beforeExpire == rawUrl)
        // 超过 5 分钟路由缓存与 3 分钟降权 TTL 后自动恢复
        val recoveredRoute = SkinMirrorRouter.probeBestRoute(
            probeOfficialUrl = rawUrl,
            nowMs = { 400_000L },
            probeCall = { target -> target == rawUrl }
        )
        assertEquals(SkinMirrorRoute.OFFICIAL, recoveredRoute)
    }
}
