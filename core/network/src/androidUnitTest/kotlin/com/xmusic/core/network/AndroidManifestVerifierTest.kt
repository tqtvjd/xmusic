package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*

/** 使用发布脚本对 v1.0.1 的公开数据生成的真实签名样本。 */
class AndroidManifestVerifierTest {
    private val signed = checkNotNull(javaClass.getResource("/signed-v1.0.1.json")).readText()
    private val requests = mutableListOf<String>()

    private fun updates(code: Int = 1, response: suspend (String) -> String) = ReleaseUpdates(
        AndroidManifestVerifier,
        object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                requests += request.url
                return AppResult.Success(HttpResponseData(200, emptyMap(), response(request.url)))
            }
        },
        code
    )

    @Test
    fun 正式签名可验证且快速直连无需代理() = runTest {
        val release = assertIs<AppResult.Success<ReleaseUpdate>>(updates { signed }.fetch()).data
        assertEquals(10001999, release.versionCode)
        assertEquals(listOf("https://github.com/tqtvjd/xmusic/releases/latest/download/update.json"), requests)
        val url = release.apk.url
        assertEquals("https://ghfast.top/$url", UpdateRoute.FAST.url(url))
        assertEquals("https://gh-proxy.org/$url", UpdateRoute.BACKUP.url(url))
        assertEquals(url, UpdateRoute.OFFICIAL.url(url))
    }

    @Test
    fun 改动正文或签名一律拒绝() = runTest {
        val json = Json.parseToJsonElement(signed).jsonObject
        val signature = json.getValue("signature").jsonPrimitive.content
        for (bad in listOf(
            signed.replace("自动检查", "篡改说明"),
            signed.replace("github.com", "example.org"),
            signed.replace(signature, signature.reversed()),
            signed.replace(signature, "!!!"),
            signed.replaceFirst("10001999", "10002999")
        )) {
            val failure = assertIs<AppResult.Failure>(updates { bad }.fetch())
            assertIs<AppError.ParseError>(failure.error)
        }
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun 官方慢且首个镜像验签失败时备用镜像仍可成功() = runTest {
        val result = updates { url ->
            when {
                url.startsWith("https://github.com/") -> { delay(15000); signed }
                url.startsWith("https://ghfast.top/") -> "{}"
                else -> signed
            }
        }.fetch()
        assertIs<AppResult.Success<ReleaseUpdate>>(result)
        assertEquals(3, requests.size)
        assertTrue(requests.last().startsWith("https://gh-proxy.org/https://github.com/"))
        assertEquals(3000L, testScheduler.currentTime)
    }

    @Test
    fun 比本机更老的已签名缓存不会误报最新版() = runTest {
        assertIs<AppResult.Failure>(updates(10002999) { signed }.fetch())
    }
}
