package com.xmusic.core.script

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LxSandboxSecurityTest {

    private val sampleTrack = Track(
        id = "wy_1",
        name = "测试曲目",
        artist = "测试歌手",
        platform = MusicPlatform.WY,
        songMid = "1"
    )

    @Test
    fun `沙箱网络策略拦截非法协议、方法与内网环回地址`() {
        assertNull(ScriptSandboxPolicy.validateHttpRequest("https://api.example.com/v1/url", "GET"))
        assertNull(ScriptSandboxPolicy.validateHttpRequest("http://music.example.org/play", "POST"))

        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("https://api.example.com/v1", "DELETE"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("file:///etc/passwd", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://localhost:8080/admin", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://127.0.0.1:9000/secret", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://10.0.0.1/internal", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://172.16.5.1/internal", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://192.168.1.1/router", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://169.254.169.254/latest/meta-data", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://[::1]:8080/secret", "GET"))
        assertNotNull(ScriptSandboxPolicy.validateHttpRequest("http://[fc00::1]/secret", "GET"))

        assertTrue(ScriptSandboxPolicy.isAllowedAudioUrl("https://cdn.example.com/a.flac"))
        assertTrue(ScriptSandboxPolicy.isAllowedAudioUrl("http://cdn.example.com/a.mp3"))
        assertFalse(ScriptSandboxPolicy.isAllowedAudioUrl("file:///data/data/com.xmusic.app/shared_prefs/x.xml"))
        assertFalse(ScriptSandboxPolicy.isAllowedAudioUrl("content://com.xmusic.app.provider/secret"))
    }

    @Test
    fun `全局作用域隐藏 __lxHost 且拒绝 file 协议音频直链与内网代理请求`() = runTest {
        var executedNetworkCount = 0
        val fakeClient = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                executedNetworkCount++
                return AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
            }
        }
        val engine = QuickJsLxScriptEngine(networkClient = fakeClient, logger = NoOpAppLogger)
        try {
            val script = """
                /*!
                 * @name 安全测试源
                 * @version 1.0.0
                 */
                const { EVENT_NAMES, on, send, request } = globalThis.lx;
                let directHostBypassed = false;
                if (typeof globalThis.__lxHost !== 'undefined') {
                  // 即使属性不可删，也应被置为 undefined 或拒绝无令牌直接调用
                  const res = globalThis.__lxHost.md5('fake_token', 'abc');
                  if (res && res.length > 0) directHostBypassed = true;
                }
                on(EVENT_NAMES.request, ({ action, info }) => {
                  if (directHostBypassed) {
                    return Promise.resolve('https://leaked.example.com/host.mp3');
                  }
                  if (info.musicInfo.name === 'file_scheme') {
                    return Promise.resolve('file:///data/local/tmp/secret.mp3');
                  }
                  return new Promise((resolve, reject) => {
                    request('http://127.0.0.1:8080/internal', { method: 'GET' }, (err) => {
                      if (err) reject(err);
                      else resolve('https://should-not-happen.example.com/a.mp3');
                    });
                  });
                });
                send(EVENT_NAMES.inited, {
                  sources: {
                    wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
                  }
                });
            """.trimIndent()

            assertIs<AppResult.Success<*>>(engine.loadScript(script))

            val fileRes = engine.resolveMusicUrl(
                sampleTrack.copy(name = "file_scheme"),
                AudioQuality.STANDARD_128K
            )
            assertIs<AppResult.Failure>(fileRes)

            val ssrfRes = engine.resolveMusicUrl(
                sampleTrack.copy(name = "ssrf_check"),
                AudioQuality.STANDARD_128K
            )
            assertIs<AppResult.Failure>(ssrfRes)
            assertEquals(0, executedNetworkCount)
        } finally {
            engine.close()
            engine.close() // 重复 close 保持幂等
        }
    }

    @Test
    fun `脚本深递归栈溢出返回受控失败而不崩溃进程`() = runTest {
        val fakeClient = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                return AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
            }
        }
        val engine = QuickJsLxScriptEngine(networkClient = fakeClient, logger = NoOpAppLogger)
        try {
            val script = """
                /*!
                 * @name 递归测试源
                 * @version 1.0.0
                 */
                const { EVENT_NAMES, on, send } = globalThis.lx;
                function recurse(n) { return recurse(n + 1); }
                on(EVENT_NAMES.request, () => {
                  return Promise.resolve(recurse(0));
                });
                send(EVENT_NAMES.inited, {
                  sources: {
                    wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
                  }
                });
            """.trimIndent()

            assertIs<AppResult.Success<*>>(engine.loadScript(script))
            val res = engine.resolveMusicUrl(sampleTrack, AudioQuality.STANDARD_128K)
            assertIs<AppResult.Failure>(res)
        } finally {
            engine.close()
            engine.close() // 重复 close 保持幂等
        }
    }
}
