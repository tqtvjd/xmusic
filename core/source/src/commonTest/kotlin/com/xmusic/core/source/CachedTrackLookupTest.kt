package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CachedTrackLookupTest {
    private class Fixture(val body: String) : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            assertTrue(request.url.startsWith("https://"))
            assertTrue(!request.binaryResponse)
            return AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
    }

    @Test
    fun `按平台歌曲标识读取详情且拒收其他歌曲`() = runTest {
        val hash = "0123456789abcdef0123456789abcdef"
        val providers = listOf(
            WyMetadataProvider(Fixture("""{"code":200,"songs":[{"id":123,"name":"样例","ar":[{"name":"歌手"}]}]}""")) to "123",
            TxMetadataProvider(Fixture("""{"songinfo":{"data":{"track_info":{"mid":"ABC","name":"样例"}}}}""")) to "ABC",
            KgMetadataProvider(Fixture("""{"error_code":0,"data":[{"hash":"$hash","info":{"audio_name":"样例"}}]}""")) to hash,
            KwMetadataProvider(Fixture("""{"data":{"musicInfo":{"rid":123,"name":"样例"}}}""")) to "123",
            MgMetadataProvider(Fixture("""{"resource":[{"copyrightId":"ABC","songName":"样例"}]}""")) to "ABC"
        )
        for ((provider, id) in providers) {
            val track = provider.trackById(id)
            assertEquals("样例", track?.name, provider.platform.id)
            assertEquals("${provider.platform.id}_$id", track?.id)
            assertNull(provider.trackById(if (id == hash) "1".repeat(32) else "456"))
        }
    }
}
