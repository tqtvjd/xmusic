package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.mg.MgMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MgMetadataProviderTest {
    @Test
    fun `小咪榜单使用洛雪的分类与栏目 ID`() {
        val boards = providerWithFixture("mg-rank.json").getLeaderboards()

        assertEquals(
            listOf(
                "27553319" to "新歌榜",
                "27186466" to "热歌榜",
                "27553408" to "原创榜",
                "75959118" to "音乐风向榜",
                "76557036" to "彩铃分贝榜",
                "76557745" to "会员臻爱榜",
                "23189800" to "港台榜",
                "23189399" to "内地榜",
                "83176390" to "国风金曲榜"
            ),
            boards.map { it.bangId to it.name }
        )
    }

    @Test
    fun `榜单按栏目请求并解析曲目元数据和分页`() = runTest {
        val provider = providerWithFixture("mg-rank.json") { request ->
            assertEquals("GET", request.method)
            assertEquals(
                "https://app.c.nf.migu.cn/MIGUM2.0/v1.0/content/querycontentbyId.do?columnId=27553319&needAll=0",
                request.url
            )
        }
        val first = assertIs<AppResult.Success<SearchResult>>(
            provider.getLeaderboardTracks("27553319", page = 1, limit = 1)
        ).data
        val second = assertIs<AppResult.Success<SearchResult>>(
            provider.getLeaderboardTracks("27553319", page = 2, limit = 1)
        ).data

        assertEquals(2, first.total)
        assertTrue(first.hasMore)
        assertFalse(second.hasMore)
        assertEquals("TEST002", second.tracks.single().songMid)
        val track = first.tracks.single()
        assertEquals("TEST001", track.songMid)
        assertEquals(MusicPlatform.MG, track.platform)
        assertEquals("榜首测试曲", track.name)
        assertEquals("歌手甲 / 歌手乙", track.artist)
        assertEquals("测试专辑", track.album)
        assertEquals("https://example.invalid/cover.jpg", track.coverUrl)
        assertEquals(189_000L, track.durationMs)
        assertEquals("10001", track.extra["songId"])
        assertEquals("https://example.invalid/lyrics.lrc", track.extra["lyricUrl"])
        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.FLAC_24BIT), track.availableQualities)
    }

    @Test
    fun `接口业务错误返回加载失败`() = runTest {
        val provider = providerWithFixture("mg-rank-unavailable.json")
        val failure = assertIs<AppResult.Failure>(provider.getLeaderboardTracks("19190036"))

        assertIs<AppError.Network>(failure.error)
    }

    private fun providerWithFixture(
        fixture: String,
        inspectRequest: (HttpRequestSpec) -> Unit = {}
    ): MgMetadataProvider {
        val body = checkNotNull(javaClass.getResourceAsStream("/fixtures/$fixture")).bufferedReader()
            .use { it.readText() }
        return MgMetadataProvider(object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                inspectRequest(request)
                return AppResult.Success(HttpResponseData(200, emptyMap(), body))
            }
        })
    }
}
