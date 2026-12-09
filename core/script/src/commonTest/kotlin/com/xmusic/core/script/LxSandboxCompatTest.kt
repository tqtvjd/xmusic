package com.xmusic.core.script

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class LxSandboxCompatTest {

    private class RecordingLogger : AppLogger {
        val logs = mutableListOf<Pair<String, String>>()
        override fun d(tag: String, message: String) {
            logs.add("D" to message)
        }
        override fun w(tag: String, message: String, throwable: Throwable?) {
            logs.add("W" to message)
        }
        override fun e(tag: String, message: String, throwable: Throwable?) {
            logs.add("E" to message)
        }
    }

    private class FakeNetworkHttpClient(
        private val responder: (HttpRequestSpec) -> AppResult<HttpResponseData>
    ) : NetworkHttpClient {
        val requests = mutableListOf<HttpRequestSpec>()
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            requests.add(request)
            return responder(request)
        }
    }

    private fun sampleTrack() = Track(
        id = "kw_99",
        songMid = "99",
        name = "兼容测试曲",
        artist = "歌手",
        platform = MusicPlatform.KW,
        extra = mapOf("hash" to "abc123")
    )

    @Test
    fun `支持 console 多级别输出与对象及 Error 格式化`() = runTest {
        val logger = RecordingLogger()
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http, logger = logger)

        val script = """
            console.log('启动日志', { version: 2 });
            console.info('info消息');
            console.warn('警告消息');
            console.error(new Error('模拟非致命错误'));
            console.debug('debug消息');
            globalThis.lx.send(globalThis.lx.EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        val result = engine.loadScript(script)
        engine.close()

        assertIs<AppResult.Success<ScriptInitResult>>(result)
        assertTrue(logger.logs.any { it.first == "D" && it.second.contains("启动日志") && it.second.contains("\"version\":2") })
        assertTrue(logger.logs.any { it.first == "W" && it.second.contains("警告消息") })
        assertTrue(logger.logs.any { it.first == "E" && it.second.contains("模拟非致命错误") })
    }

    @Test
    fun `支持 global 与 self 别名以及 setTimeout 和 clearTimeout`() = runTest {
        val logger = RecordingLogger()
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http, logger = logger)

        val script = """
            const { EVENT_NAMES, send } = global.lx;
            if (self.lx !== global.lx) {
              throw new Error('self.lx 与 global.lx 不一致');
            }
            const canceledId = setTimeout(() => {
              console.error('不应该被执行');
            }, 20);
            clearTimeout(canceledId);

            setTimeout((tag) => {
              console.log('定时器触发:', tag);
              send(EVENT_NAMES.inited, {
                sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['320k'] } }
              });
            }, 30, 'ok');
        """.trimIndent()

        val result = engine.loadScript(script)
        engine.close()

        assertIs<AppResult.Success<ScriptInitResult>>(result)
        assertTrue(logger.logs.any { it.second.contains("定时器触发: ok") })
        assertTrue(logger.logs.none { it.second.contains("不应该被执行") })
    }

    @Test
    fun `支持 atob btoa 与 URLSearchParams 全局垫片`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              const encoded = btoa('xmusic');
              const decoded = atob(encoded);
              const params = new URLSearchParams({ id: '99', q: decoded });
              params.append('fmt', 'mp3');
              return Promise.resolve('https://mock.local/play?' + params.toString());
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K)
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals("https://mock.local/play?id=99&q=xmusic&fmt=mp3", res.data.url)
    }

    @Test
    fun `模拟社区脚本先发请求与 updateAlert 再异步 inited 并校验表单与双字段兼容`() = runTest {
        val logger = RecordingLogger()
        val http = FakeNetworkHttpClient { req ->
            if (req.url.contains("version")) {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"latest":"2.0.0"}"""))
            } else {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/stream.mp3"}"""))
            }
        }
        val engine = QuickJsLxScriptEngine(http, logger = logger)

        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;

            // 模拟社区脚本在初始化前发送异步请求并触发 updateAlert
            request('https://mock.local/version', (err, resp, body) => {
              if (!err && body.latest) {
                send(EVENT_NAMES.updateAlert, { log: '发现版本 ' + body.latest });
              }
              send(EVENT_NAMES.inited, {
                sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['320k'] } }
              });
            });

            on(EVENT_NAMES.request, ({ info }) => new Promise((resolve, reject) => {
              if (
                info.type !== '320k' ||
                info.quality !== '320k' ||
                info.musicInfo.hash !== 'abc123' ||
                !info.musicInfo.meta ||
                info.musicInfo.meta.songId !== '99'
              ) {
                return reject(new Error('请求参数字段不匹配'));
              }
              request('https://mock.local/resolve', {
                method: 'POST',
                form: { mid: info.musicInfo.songmid, q: info.quality }
              }, (err, resp, body) => {
                if (err) return reject(err);
                resolve(body.url);
              });
            }));
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.HIGH_320K)
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals("https://mock.local/stream.mp3", res.data.url)

        val postReq = http.requests.last()
        assertEquals("POST", postReq.method)
        assertEquals("application/x-www-form-urlencoded", postReq.headers["Content-Type"])
        assertEquals("mid=99&q=320k", postReq.body)
        assertTrue(logger.logs.any { it.second.contains("updateAlert") })
    }

    @Test
    fun `clearTimeout 立即取消宿主定时器不阻塞脚本解析返回`() = runTest {
        val http = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/fast.mp3"}"""))
        }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
            on(EVENT_NAMES.request, () => new Promise((resolve, reject) => {
              const timer = setTimeout(() => reject(new Error('timeout')), 10000);
              request('https://mock.local/fast', (err, resp, body) => {
                clearTimeout(timer);
                if (err) return reject(err);
                resolve(body.url);
              });
            }));
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val mark = TimeSource.Monotonic.markNow()
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K)
        val elapsedMs = mark.elapsedNow().inWholeMilliseconds
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals("https://mock.local/fast.mp3", res.data.url)
        assertTrue(elapsedMs < 2_000L, "clearTimeout 后仍耗时 ${elapsedMs}ms，疑似未取消宿主定时器")
    }

    @Test
    fun `脚本初始化后启动常驻 setTimeout 心跳与后台请求不阻塞初始化和解析`() = runTest {
        val http = FakeNetworkHttpClient { req ->
            if (req.url.contains("config")) {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"ok":true}"""))
            } else {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/heartbeat.mp3"}"""))
            }
        }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            function startHeartbeat() {
              setTimeout(function() {
                startHeartbeat();
              }, 60000);
            }
            on(EVENT_NAMES.request, () => new Promise((resolve, reject) => {
              request('https://mock.local/resolve', (err, resp, body) => {
                if (err) return reject(err);
                resolve(body.url);
              });
            }));
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
            request('https://mock.local/config', () => {
              startHeartbeat();
            });
        """.trimIndent()

        val mark = TimeSource.Monotonic.markNow()
        val initResult = engine.loadScript(script, initTimeoutMs = 3_000L)
        val initElapsedMs = mark.elapsedNow().inWholeMilliseconds
        assertIs<AppResult.Success<ScriptInitResult>>(initResult)
        assertTrue(initElapsedMs < 2_000L, "初始化耗时过长: ${initElapsedMs}ms")

        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K, timeoutMs = 3_000L)
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals("https://mock.local/heartbeat.mp3", res.data.url)
    }
}
