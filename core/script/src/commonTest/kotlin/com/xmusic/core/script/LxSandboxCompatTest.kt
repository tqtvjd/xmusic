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
import kotlinx.coroutines.launch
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
        private val responder: suspend (HttpRequestSpec) -> AppResult<HttpResponseData>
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

    @Test
    fun `仅解构未支持的 API 不会误报，实际调用时触发脱敏回调与日志`() = runTest {
        val logger = RecordingLogger()
        val http = FakeNetworkHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/formdata.mp3"}"""))
        }
        val invocations = mutableListOf<LxUnsupportedApiInvocation>()
        val engine = QuickJsLxScriptEngine(
            networkClient = http,
            logger = logger,
            onUnsupportedApiUsed = { invocations.add(it) }
        )

        val script = """
            /*!
             * @name 探测测试源
             * @version 2.1.0
             */
            const { EVENT_NAMES, on, send, request, utils } = globalThis.lx;
            // 仅解构不调用，不应误触发上报
            const { aesEncrypt, rsaEncrypt } = utils.crypto;
            const { inflate, deflate } = utils.zlib;

            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });

            on(EVENT_NAMES.request, ({ info }) => {
              const name = info.musicInfo.name;
              if (name === 'noop_destructure') {
                return Promise.resolve('https://mock.local/ok.mp3');
              }
              if (name === 'aes') {
                aesEncrypt(utils.buffer.from('secret-plain'), 'aes-128-gcm', 'secret-key-12345', 'secret-iv');
              }
              if (name === 'updateAlert') {
                send(EVENT_NAMES.updateAlert, { log: '发现新版本', updateUrl: 'https://mock.local/u.js' });
                return Promise.resolve('https://mock.local/ok.mp3');
              }
              return Promise.reject(new Error('unknown'));
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))

        // 仅解构不调用
        assertIs<AppResult.Success<ResolvedMusicUrl>>(
            engine.resolveMusicUrl(sampleTrack().copy(name = "noop_destructure"), AudioQuality.STANDARD_128K)
        )
        assertTrue(invocations.isEmpty())

        // 不支持的 AES 模式与 updateAlert 仍触发脱敏回调
        assertIs<AppResult.Failure>(
            engine.resolveMusicUrl(sampleTrack().copy(name = "aes"), AudioQuality.STANDARD_128K)
        )
        assertIs<AppResult.Success<ResolvedMusicUrl>>(
            engine.resolveMusicUrl(sampleTrack().copy(name = "updateAlert"), AudioQuality.STANDARD_128K)
        )
        engine.close()

        assertEquals(
            listOf(
                "utils.crypto.aesEncrypt"
            ),
            invocations.map { it.api }
        )
        val aesInvocation = invocations.first()
        assertEquals("探测测试源", aesInvocation.scriptName)
        assertEquals("2.1.0", aesInvocation.scriptVersion)
        assertEquals("mode=aes-128-gcm", aesInvocation.detail)
        assertTrue(invocations.none { it.detail.contains("secret") || it.detail.contains("public-key") || it.detail.contains("发现新版本") })
        assertTrue(logger.logs.any { it.first == "W" && it.second.contains("utils.crypto.aesEncrypt") })
    }

    @Test
    fun `支持 globalThis URL 绝对与相对路径解析以及 searchParams`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              const base = new URL('https://api.example.com:443/v1/song/list?a=1#top');
              const rel = new URL('../play?id=42&tag=hi', base);
              const emptyRel = new URL('', base);
              const downgrade = new URL('http://cdn.example.com/audio.mp3', base);
              let threwTypeError = false;
              let threwBadPort = false;
              try {
                new URL('/relative-without-base');
              } catch (e) {
                threwTypeError = e instanceof TypeError;
              }
              try {
                new URL('https://api.example.com:65536/test');
              } catch (e) {
                threwBadPort = e instanceof TypeError;
              }
              if (base.origin !== 'https://api.example.com' || base.port !== '') {
                throw new Error('默认端口归一化失败: ' + base.origin);
              }
              if (rel.href !== 'https://api.example.com/v1/play?id=42&tag=hi' || rel.searchParams.get('id') !== '42') {
                throw new Error('相对路径解析失败: ' + rel.href);
              }
              if (emptyRel.href !== 'https://api.example.com/v1/song/list?a=1') {
                throw new Error('空相对 URL 未保留查询参数: ' + emptyRel.href);
              }
              if (!threwTypeError || !threwBadPort) {
                throw new Error('非法 URL 或超限端口未抛出 TypeError');
              }
              return Promise.resolve(downgrade.href);
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K)
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals("http://cdn.example.com/audio.mp3", res.data.url)
    }

    @Test
    fun `支持 lx utils crypto aesEncrypt ECB 与 CBC 模式端到端调用`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send, utils } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              const ecbBuf = utils.crypto.aesEncrypt('0123456789abcdef', 'aes-128-ecb', '0123456789abcdef', '');
              const ecbHex = utils.buffer.bufToString(ecbBuf, 'hex');
              const cbcBuf = utils.crypto.aesEncrypt(
                utils.buffer.from('hello xmusic aes!', 'utf8'),
                'aes-128-cbc',
                '0123456789abcdef',
                'fedcba9876543210'
              );
              const cbcHex = utils.buffer.bufToString(cbcBuf, 'hex');
              const rawBytes = utils.buffer.from('0123456789abcdef', 'utf8');
              const arrayBufferHex = utils.buffer.bufToString(
                utils.crypto.aesEncrypt(rawBytes.buffer, 'aes-128-ecb', '0123456789abcdef', ''),
                'hex'
              );
              const int8ViewHex = utils.buffer.bufToString(
                utils.crypto.aesEncrypt(new Int8Array(rawBytes.buffer), 'aes-128-ecb', '0123456789abcdef', ''),
                'hex'
              );
              if (arrayBufferHex !== ecbHex || int8ViewHex !== ecbHex) {
                throw new Error('ArrayBuffer/TypedArray 视图加密结果不一致');
              }
              return Promise.resolve('https://mock.local/' + ecbHex + '/' + cbcHex);
            });
            send(EVENT_NAMES.inited, {
              sources: { wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack().copy(platform = MusicPlatform.WY), AudioQuality.STANDARD_128K)
        engine.close()

        assertIs<AppResult.Success<ResolvedMusicUrl>>(res)
        assertEquals(
            "https://mock.local/72727e881edcfd0100a718687909b565377222e061a924c591cd9c27ea163ed4/55ef85355e9e5f92ae50540766233563bebb45c07e9d8ebd5ae19907a9ab2046",
            res.data.url
        )
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    @Test
    fun `支持 send 返回 Promise、on 覆盖注册、formData、小写响应头、statusMessage 与 binary 响应`() = runTest {
        val compressedPayload = PlatformScriptPrimitives.zlibDeflate("https://mock.local/binary-ok.flac".encodeToByteArray())
        val compressedB64 = kotlin.io.encoding.Base64.encode(compressedPayload)
        val http = FakeNetworkHttpClient { req ->
            if (req.binaryResponse) {
                AppResult.Success(
                    HttpResponseData(
                        statusCode = 200,
                        headers = mapOf("X-Custom-Header" to "v1", "Content-Type" to "application/octet-stream"),
                        body = "",
                        statusMessage = "OK",
                        bodyBytesBase64 = compressedB64
                    )
                )
            } else {
                AppResult.Success(
                    HttpResponseData(
                        statusCode = 201,
                        headers = mapOf("X-Server-Tag" to "multipart"),
                        body = """{"url":"https://mock.local/formdata-ok.mp3"}""",
                        statusMessage = "Created"
                    )
                )
            }
        }
        val invocations = mutableListOf<LxUnsupportedApiInvocation>()
        val engine = QuickJsLxScriptEngine(http, onUnsupportedApiUsed = { invocations.add(it) })

        val script = """
            const { EVENT_NAMES, on, send, request, utils } = globalThis.lx;
            // 首次注册，随后应被第二次注册覆盖
            on(EVENT_NAMES.request, () => Promise.resolve('https://mock.local/old-handler.mp3'));
            on(EVENT_NAMES.request, ({ info }) => new Promise((resolve, reject) => {
              if (info.musicInfo.name === 'binary_zlib') {
                request('https://mock.local/bin', { binary: true }, async (err, resp, body) => {
                  if (err) return reject(err);
                  try {
                    if (resp.statusMessage !== 'OK' || resp.headers['x-custom-header'] !== 'v1') {
                      return reject(new Error('响应头小写或 statusMessage 不匹配'));
                    }
                    if (!(body instanceof Uint8Array)) {
                      return reject(new Error('binary 响应体不是 Uint8Array'));
                    }
                    const plain = await utils.zlib.inflate(body);
                    resolve(utils.buffer.bufToString(plain, 'utf8'));
                  } catch (e) {
                    reject(e);
                  }
                });
                return;
              }
              request('https://mock.local/upload', {
                method: 'POST',
                formData: {
                  token: 'abc',
                  file: { value: new Uint8Array([0x00, 0x80, 0xff]), options: { filename: 'a.bin', contentType: 'application/octet-stream' } }
                }
              }, (err, resp, body) => {
                if (err) return reject(err);
                if (resp.statusMessage !== 'Created' || resp.headers['x-server-tag'] !== 'multipart') {
                  return reject(new Error('formData 响应元数据不匹配'));
                }
                resolve(body.url);
              });
            }));

            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            }).then(() => {
              console.log('send Promise 链式调用完成');
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val mpRes = engine.resolveMusicUrl(sampleTrack().copy(name = "formdata"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(mpRes)
        assertEquals("https://mock.local/formdata-ok.mp3", mpRes.data.url)

        val mpReq = http.requests.first()
        val ct = mpReq.headers["Content-Type"].orEmpty()
        assertTrue(ct.startsWith("multipart/form-data; boundary="))
        val rawBodyBytes = kotlin.io.encoding.Base64.decode(mpReq.bodyBytesBase64.orEmpty())
        val bodyText = rawBodyBytes.decodeToString(throwOnInvalidSequence = false)
        assertTrue(bodyText.contains("name=\"token\""))
        assertTrue(bodyText.contains("filename=\"a.bin\""))
        // 验证 0x00, 0x80, 0xff 原始二进制字节未被 UTF-8 二次编码损坏
        val marker = byteArrayOf(0x00, 0x80.toByte(), 0xff.toByte())
        val hasRawBinary = rawBodyBytes.indices.any { idx ->
            idx + 2 < rawBodyBytes.size &&
                rawBodyBytes[idx] == marker[0] &&
                rawBodyBytes[idx + 1] == marker[1] &&
                rawBodyBytes[idx + 2] == marker[2]
        }
        assertTrue(hasRawBinary, "multipart 二进制分片字节未保持原样")

        val binRes = engine.resolveMusicUrl(sampleTrack().copy(name = "binary_zlib"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(binRes)
        assertEquals("https://mock.local/binary-ok.flac", binRes.data.url)
        assertTrue(invocations.isEmpty())
        engine.close()
    }

    @Test
    fun `支持 updateAlert 事件发射、单次会话限 1 次、长度截断与 URL 安全过滤且健康检查不触发全局弹窗`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)
        val emitted = mutableListOf<com.xmusic.core.model.ScriptUpdateAlert>()
        val collectJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            engine.updateAlerts.collect { emitted.add(it) }
        }
        try {
            val longLog = "更新内容".repeat(300)
            val script = """
                /*!
                 * @name 更新提示源
                 * @version 1.0.0
                 */
                const { EVENT_NAMES, send } = globalThis.lx;
                // 首次触发，包含过长日志与不安全 URL（应被剥离）
                send(EVENT_NAMES.updateAlert, { log: '$longLog', updateUrl: 'http://127.0.0.1/bad.js' });
                // 同一会话第二次触发应被忽略
                send(EVENT_NAMES.updateAlert, { log: '第二次提醒', updateUrl: 'https://example.com/v2.js' });
                send(EVENT_NAMES.inited, {
                  sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
                });
            """.trimIndent()

            assertIs<AppResult.Success<*>>(engine.loadScript(script, scriptId = "u1"))
            assertEquals(1, emitted.size)
            assertEquals("u1", emitted[0].scriptId)
            assertEquals("更新提示源", emitted[0].scriptName)
            assertEquals(1024, emitted[0].log.length)
            assertEquals(null, emitted[0].updateUrl)

            // 健康检查运行独立探针，不应向主引擎 updateAlerts 发射事件
            val healthScript = """
                /*!
                 * @name 探针源
                 */
                const { EVENT_NAMES, send } = globalThis.lx;
                send(EVENT_NAMES.updateAlert, { log: '探针更新', updateUrl: 'https://example.com/probe.js' });
                send(EVENT_NAMES.inited, {
                  sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
                });
            """.trimIndent()
            assertIs<AppResult.Success<*>>(engine.healthCheck(healthScript, scriptId = "probe"))
            assertEquals(1, emitted.size)
        } finally {
            collectJob.cancel()
            engine.close()
        }
    }

    @Test
    fun `支持 script lyric 与 pic 动作派发及协议安全校验`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)

        val script = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, ({ action, info }) => {
              if (action === 'lyric') {
                if (info.musicInfo.name === 'plain_str') {
                  return Promise.resolve('[00:01.00]纯文本歌词');
                }
                return Promise.resolve({
                  lyric: '[00:01.00]Line 1',
                  tlyric: '[00:01.00]第一行',
                  rlyric: '[00:01.00]di yi hang',
                  lxlyric: ''
                });
              }
              if (action === 'pic') {
                if (info.musicInfo.name === 'bad_pic') {
                  return Promise.resolve('file:///etc/passwd');
                }
                return Promise.resolve('https://img.example.com/cover.jpg');
              }
              return Promise.resolve('https://mock.local/a.mp3');
            });
            send(EVENT_NAMES.inited, {
              sources: {
                kw: { name: '酷我', type: 'music', actions: ['musicUrl', 'lyric', 'pic'], qualitys: ['128k'] },
                wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
              }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))

        val objLyric = engine.resolveLyric(sampleTrack())
        assertIs<AppResult.Success<com.xmusic.core.model.ResolvedScriptLyric>>(objLyric)
        assertEquals("[00:01.00]Line 1", objLyric.data.lyric)
        assertEquals("[00:01.00]第一行", objLyric.data.tlyric)
        assertEquals("[00:01.00]di yi hang", objLyric.data.rlyric)

        val strLyric = engine.resolveLyric(sampleTrack().copy(name = "plain_str"))
        assertIs<AppResult.Success<com.xmusic.core.model.ResolvedScriptLyric>>(strLyric)
        assertEquals("[00:01.00]纯文本歌词", strLyric.data.lyric)

        val okPic = engine.resolvePic(sampleTrack())
        assertIs<AppResult.Success<String>>(okPic)
        assertEquals("https://img.example.com/cover.jpg", okPic.data)

        val badPic = engine.resolvePic(sampleTrack().copy(name = "bad_pic"))
        assertIs<AppResult.Failure>(badPic)

        // 未声明 lyric / pic 能力的平台直接返回 UnsupportedAction
        val wyUnsupported = engine.resolveLyric(sampleTrack().copy(platform = MusicPlatform.WY))
        assertIs<AppResult.Failure>(wyUnsupported)
        assertIs<com.xmusic.core.model.AppError.UnsupportedAction>(wyUnsupported.error)
        engine.close()
    }

    @Test
    fun `HTTP 回调内自取消自身请求不会中断微任务与返回结果`() = runTest {
        val http = FakeNetworkHttpClient { req ->
            if (req.method == "HEAD") {
                AppResult.Success(HttpResponseData(200, mapOf("Content-Type" to "audio/mpeg"), ""))
            } else {
                AppResult.Success(HttpResponseData(200, mapOf("Content-Type" to "application/json"), """{"url":"https://cdn.test/ok.mp3"}"""))
            }
        }
        val engine = QuickJsLxScriptEngine(http)
        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            function reqPromise(url, opts) {
              return new Promise((resolve, reject) => {
                const abort = request(url, opts, (err, resp) => {
                  if (err) reject(err); else resolve(resp);
                });
                abortHandles.push(abort);
              });
            }
            const abortHandles = [];
            on(EVENT_NAMES.request, async () => {
              try {
                const r1 = await reqPromise('https://api.test/song', { method: 'GET' });
                const url = r1.body.url;
                await reqPromise(url, { method: 'HEAD' });
                return url;
              } finally {
                while (abortHandles.length) {
                  abortHandles.pop()();
                }
              }
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K, timeoutMs = 2_000L)
        engine.close()
        val ok = assertIs<AppResult.Success<com.xmusic.core.model.ResolvedMusicUrl>>(res)
        assertEquals("https://cdn.test/ok.mp3", ok.data.url)
    }

    @Test
    fun `定时器回调内自取消自身定时器不会中断 Promise 结算`() = runTest {
        val http = FakeNetworkHttpClient { AppResult.Success(HttpResponseData(200, emptyMap(), "{}")) }
        val engine = QuickJsLxScriptEngine(http)
        val script = """
            const { EVENT_NAMES, on, send } = globalThis.lx;
            on(EVENT_NAMES.request, () => {
              return new Promise((resolve) => {
                let timerId = 0;
                timerId = setTimeout(() => {
                  clearTimeout(timerId);
                  resolve('https://cdn.test/timer-ok.mp3');
                }, 20);
              });
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val res = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K, timeoutMs = 2_000L)
        engine.close()
        val ok = assertIs<AppResult.Success<com.xmusic.core.model.ResolvedMusicUrl>>(res)
        assertEquals("https://cdn.test/timer-ok.mp3", ok.data.url)
    }

    @Test
    fun `宿主超时取消派发后脚本 pending 缓存可正常回收且不产生孤儿请求`() = runTest {
        var attemptCount = 0
        val http = FakeNetworkHttpClient { req ->
            attemptCount++
            if (req.url.contains("slow=1")) {
                kotlinx.coroutines.delay(1_500L)
            }
            AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://cdn.test/recovered.mp3"}"""))
        }
        val engine = QuickJsLxScriptEngine(http)
        val script = """
            const { EVENT_NAMES, on, send, request } = globalThis.lx;
            const pending = new Map();
            let round = 0;
            on(EVENT_NAMES.request, ({ info }) => {
              const key = info.musicInfo.id;
              if (pending.has(key)) return pending.get(key);
              round++;
              const slowFlag = round === 1 ? '1' : '0';
              const work = (async () => {
                try {
                  return await new Promise((resolve, reject) => {
                    request('https://api.test/url?slow=' + slowFlag, { method: 'GET' }, (err, resp) => {
                      if (err) reject(err); else resolve(resp.body.url);
                    });
                  });
                } catch (e) {
                  // 模拟脚本在 catch 中尝试重试（如果处于宿主 abort 清理态，不应发出孤儿请求）
                  request('https://api.test/orphan', { method: 'GET' }, () => {});
                  throw e;
                } finally {
                  pending.delete(key);
                }
              })();
              pending.set(key, work);
              return work;
            });
            send(EVENT_NAMES.inited, {
              sources: { kw: { name: '酷我', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val first = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K, timeoutMs = 150L)
        assertIs<AppResult.Failure>(first)
        assertIs<com.xmusic.core.model.AppError.ScriptTimeout>(first.error)
        // 验证 catch 里的孤儿请求未打到真实网络客户端
        assertTrue(http.requests.none { it.url.contains("orphan") })

        // 第二次同曲请求应拿到新结果，而不是卡在第一次的僵尸 Promise
        val second = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K, timeoutMs = 2_000L)
        engine.close()
        val ok = assertIs<AppResult.Success<com.xmusic.core.model.ResolvedMusicUrl>>(second)
        assertEquals("https://cdn.test/recovered.mp3", ok.data.url)
    }
}
