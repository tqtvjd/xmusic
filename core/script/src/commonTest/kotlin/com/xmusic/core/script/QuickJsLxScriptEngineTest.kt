package com.xmusic.core.script

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuickJsLxScriptEngineTest {

    private class FakeNetworkHttpClient(
        private val delayMs: Long = 0L,
        private val handler: (HttpRequestSpec) -> AppResult<HttpResponseData>
    ) : NetworkHttpClient {
        var lastRequest: HttpRequestSpec? = null

        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            lastRequest = request
            if (delayMs > 0L) {
                delay(delayMs)
            }
            return handler(request)
        }
    }

    private fun sampleTrack(platform: MusicPlatform = MusicPlatform.KW): Track {
        return Track(
            id = "${platform.id}_123",
            songMid = "mid_123",
            name = "测试歌曲",
            artist = "测试歌手",
            album = "测试专辑",
            durationMs = 180_000L,
            platform = platform
        )
    }

    @Test
    fun `标准 Mock LX 脚本初始化成功并解析能力`() = runTest {
        val fakeHttp = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
        }
        val engine = QuickJsLxScriptEngine(fakeHttp)
        val script = """
            /**
             * @name 离线测试源
             * @version 2.0.0
             * @author XMusic
             */
            const { EVENT_NAMES, send } = globalThis.lx;
            send(EVENT_NAMES.inited, {
              openDevTools: false,
              sources: {
                kw: {
                  name: '酷我音乐',
                  type: 'music',
                  actions: ['musicUrl'],
                  qualitys: ['128k', '320k', 'flac']
                }
              }
            });
        """.trimIndent()

        val result = engine.loadScript(script, scriptId = "test-1")
        engine.close()

        assertIs<AppResult.Success<*>>(result)
        val initData = result.data as com.xmusic.core.model.ScriptInitResult
        assertEquals("离线测试源", initData.meta.name)
        assertEquals("2.0.0", initData.meta.version)
        val kw = initData.sources["kw"]
        assertEquals("酷我音乐", kw?.name)
        assertEquals(listOf("128k", "320k", "flac"), kw?.qualities)
    }

    @Test
    fun `通过 globalThis lx request 解析音频直链`() = runTest {
        val fakeHttp = FakeNetworkHttpClient { req ->
            AppResult.Success(
                HttpResponseData(
                    statusCode = 200,
                    headers = mapOf("Content-Type" to "application/json"),
                    body = """{"url":"https://mock.local/audio/mid_123_320k.mp3"}"""
                )
            )
        }
        val engine = QuickJsLxScriptEngine(fakeHttp)
        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            on(EVENT_NAMES.request, ({ source, action, info }) => {
              return new Promise((resolve, reject) => {
                request('https://mock.local/resolve?mid=' + info.musicInfo.songmid + '&q=' + info.type, {
                  method: 'GET',
                  headers: { 'X-Test': 'xmusic' }
                }, (err, resp, body) => {
                  if (err) return reject(err);
                  resolve(body.url);
                });
              });
            });
            send(EVENT_NAMES.inited, {
              sources: {
                kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['320k'] }
              }
            });
        """.trimIndent()

        val initResult = engine.loadScript(script)
        assertIs<AppResult.Success<*>>(initResult)

        val resolveResult = engine.resolveMusicUrl(sampleTrack(MusicPlatform.KW), AudioQuality.HIGH_320K)
        engine.close()

        assertTrue(
            resolveResult is AppResult.Success,
            "resolveMusicUrl 失败: ${(resolveResult as? AppResult.Failure)?.error}"
        )
        val resolved = resolveResult.data as com.xmusic.core.model.ResolvedMusicUrl
        assertEquals("https://mock.local/audio/mid_123_320k.mp3", resolved.url)
        assertEquals(AudioQuality.HIGH_320K, resolved.quality)
        assertEquals("xmusic", fakeHttp.lastRequest?.headers?.get("X-Test"))
    }

    @Test
    fun `验证沙箱 utils crypto md5 与 utils buffer 编解码`() = runTest {
        val fakeHttp = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
        }
        val engine = QuickJsLxScriptEngine(fakeHttp)
        val script = """
            const { EVENT_NAMES, on, send, utils } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              const digest = utils.crypto.md5('abc');
              const buf = utils.buffer.from('hello', 'utf8');
              const b64 = utils.buffer.bufToString(buf, 'base64');
              const decoded = utils.buffer.bufToString(utils.buffer.from(b64, 'base64'), 'utf8');
              return Promise.resolve('https://mock.local/' + digest + '/' + b64 + '/' + decoded);
            });
            send(EVENT_NAMES.inited, {
              sources: {
                wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
              }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(MusicPlatform.WY), AudioQuality.STANDARD_128K)
        engine.close()

        assertIs<AppResult.Success<*>>(res)
        val resolved = res.data as com.xmusic.core.model.ResolvedMusicUrl
        assertEquals(
            "https://mock.local/900150983cd24fb0d6963f7d28e17f72/aGVsbG8=/hello",
            resolved.url
        )
    }

    @Test
    fun `语法错误或运行时异常被安全隔离不崩溃`() = runTest {
        val fakeHttp = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
        }
        val engine = QuickJsLxScriptEngine(fakeHttp)

        val syntaxErrResult = engine.loadScript("const a = ;")
        assertIs<AppResult.Failure>(syntaxErrResult)
        assertIs<AppError.ScriptInitFailed>(syntaxErrResult.error)

        val runtimeErrScript = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              throw new Error('模拟解析异常');
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: 'kw', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()
        assertIs<AppResult.Success<*>>(engine.loadScript(runtimeErrScript))

        val execErr = engine.resolveMusicUrl(sampleTrack(MusicPlatform.KW), AudioQuality.STANDARD_128K)
        engine.close()

        assertIs<AppResult.Failure>(execErr)
        assertIs<AppError.ScriptExecutionFailed>(execErr.error)
        assertTrue(execErr.error.message.contains("模拟解析异常"))
    }

    @Test
    fun `脚本未发送 inited 事件触发初始化超时`() = runTest {
        val fakeHttp = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
        }
        val engine = QuickJsLxScriptEngine(fakeHttp)
        val scriptWithoutInited = """
            const { EVENT_NAMES, on } = globalThis.lx;
            on(EVENT_NAMES.request, () => Promise.resolve('https://mock.local/a.mp3'));
        """.trimIndent()

        val result = engine.loadScript(scriptWithoutInited, initTimeoutMs = 200L)
        engine.close()

        assertIs<AppResult.Failure>(result)
        assertIs<AppError.ScriptTimeout>(result.error)
    }

    @Test
    fun `请求超时与不支持的平台返回结构化错误`() = runTest {
        val slowHttp = FakeNetworkHttpClient(delayMs = 400L) {
            AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/slow.mp3"}"""))
        }
        val engine = QuickJsLxScriptEngine(slowHttp)
        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            on(EVENT_NAMES.request, () => new Promise((resolve, reject) => {
              request('https://mock.local/slow', (err, resp, body) => {
                if (err) return reject(err);
                resolve(body.url);
              });
            }));
            send(EVENT_NAMES.inited, {
              sources: {
                kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
              }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))

        val unsupported = engine.resolveMusicUrl(sampleTrack(MusicPlatform.TX), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Failure>(unsupported)
        assertIs<AppError.UnsupportedAction>(unsupported.error)

        val timedOut = engine.resolveMusicUrl(
            sampleTrack(MusicPlatform.KW),
            AudioQuality.STANDARD_128K,
            timeoutMs = 150L
        )
        engine.close()

        assertIs<AppResult.Failure>(timedOut)
        assertIs<AppError.ScriptTimeout>(timedOut.error)
    }
}
