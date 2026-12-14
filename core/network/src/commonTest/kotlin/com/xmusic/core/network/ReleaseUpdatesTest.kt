package com.xmusic.core.network

import com.xmusic.core.model.AppResult
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ReleaseUpdatesTest {
    @Test
    fun 自动限频且手动可重新查看已跳过版本() {
        val policy = UpdatePolicy(lastAttemptMs = 100L, skippedCode = 20)
        assertFalse(policy.shouldCheck(101, false))
        assertTrue(policy.shouldCheck(86400100, false))
        assertTrue(policy.shouldCheck(99, false))
        assertFalse(UpdatePolicy(false).shouldCheck(100, false))
        assertTrue(UpdatePolicy(false).shouldCheck(100, true))
        assertFalse(policy.shouldNotify(10, 20, false))
        assertTrue(policy.shouldNotify(10, 20, true))
        assertTrue(policy.shouldNotify(10, 21, false))
        assertFalse(policy.shouldNotify(20, 20, true))
        assertFalse(policy.shouldNotify(21, 20, true))
    }

    @Test
    fun 仅接受可信正式版清单() = runTest {
        val body = """{"versionName":"1.0.1","versionCode":10001999,"channel":"stable",
            "changelog":"修复播放问题","apk":{"abi":"arm64-v8a","size":42,
            "sha256":"${"a".repeat(64)}",
            "url":"https://github.com/tqtvjd/xmusic/releases/download/v1.0.1/xmusic-v1.0.1-arm64-v8a.apk"}}"""
        suspend fun fetch(text: String, status: Int = 200) = ReleaseUpdates(object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                assertEquals("https://github.com/tqtvjd/xmusic/releases/latest/download/update.json", request.url)
                return AppResult.Success(HttpResponseData(status, emptyMap(), text))
            }
        }).fetch()
        assertEquals("1.0.1", assertIs<AppResult.Success<ReleaseUpdate>>(fetch(body)).data.versionName)
        assertIs<AppResult.Failure>(fetch(body, 404))
        assertIs<AppResult.Failure>(fetch("无效"))
        assertIs<AppResult.Failure>(fetch(body.replace("stable", "preview")))
        assertIs<AppResult.Failure>(fetch(body.replace("github.com", "example.org")))
    }
}
