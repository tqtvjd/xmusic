package com.xmusic.core.script

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LxCryptoZlibCompatTest {

    private class DummyHttpClient : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> =
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
    }

    private fun sampleTrack() = Track(
        id = "wy_100",
        songMid = "100",
        name = "加密压缩测试",
        artist = "测试",
        platform = MusicPlatform.WY
    )

    @Test
    fun `PlatformScriptPrimitives Zlib 压缩与解压往返及 Zip Bomb 防护`() {
        val original = "XMusic 逐字歌词测试内容 abcdefg 1234567890 ".repeat(40).encodeToByteArray()
        val compressed = PlatformScriptPrimitives.zlibDeflate(original)
        assertTrue(compressed.isNotEmpty() && compressed.size < original.size)

        val restored = PlatformScriptPrimitives.zlibInflate(compressed)
        assertContentEquals(original, restored)

        // 超过解压上限立即拦截，防止 Zip Bomb OOM
        assertFailsWith<IllegalArgumentException> {
            PlatformScriptPrimitives.zlibInflate(compressed, maxOutputBytes = 32)
        }

        // 非法或截断数据抛受控异常，不死循环
        assertFailsWith<Exception> {
            PlatformScriptPrimitives.zlibInflate(byteArrayOf(0x78, 0x9c.toByte(), 0x01, 0x02))
        }
        assertFailsWith<Exception> {
            PlatformScriptPrimitives.zlibInflate(byteArrayOf())
        }
    }

    @Test
    fun `PlatformScriptPrimitives randomBytes 长度与边界钳位`() {
        assertEquals(0, PlatformScriptPrimitives.randomBytes(-5).size)
        assertEquals(0, PlatformScriptPrimitives.randomBytes(0).size)
        val b1 = PlatformScriptPrimitives.randomBytes(16)
        val b2 = PlatformScriptPrimitives.randomBytes(16)
        assertEquals(16, b1.size)
        assertTrue(b1.any { it != 0.toByte() } || b2.any { it != 0.toByte() })
        assertEquals(SCRIPT_MAX_RANDOM_BYTES, PlatformScriptPrimitives.randomBytes(SCRIPT_MAX_RANDOM_BYTES + 100).size)
    }

    @Test
    fun `JS 端支持 rsaEncrypt X509 与 PKCS1 公钥无填充加密`() = runTest {
        // 标准测试用 512-bit RSA 公钥（仅用于单元测试加密，无私钥）
        val x509Pem = """
            -----BEGIN PUBLIC KEY-----
            MFwwDQYJKoZIhvcNAQEBBQADSwAwSAJBALeB8uN4+b+V4x6u1O6y4rV1eH1i9wA5
            h/o6w+jK4W9uG4hB4rG1V9X6mF8pB8h8w4X3d7kQ5pG1q6wQ8x8N0cMCAwEAAQ==
            -----END PUBLIC KEY-----
        """.trimIndent()
        val pkcs1Pem = """
            -----BEGIN RSA PUBLIC KEY-----
            MEgCQQC3gfLjePm/leMertTusuK1dXh9YvcAOYf6OsPoyuFvbhuIQeKxtVfV+phf
            KQfIfMOF93e5EOaRtausEPMfDdHDAgMBAAE=
            -----END RSA PUBLIC KEY-----
        """.trimIndent()

        val engine = QuickJsLxScriptEngine(DummyHttpClient())
        val script = """
            const { EVENT_NAMES, on, send, utils } = globalThis.lx;
            on(EVENT_NAMES.request, ({ info }) => {
              if (info.musicInfo.name === 'rsa_ok') {
                const c1 = utils.crypto.rsaEncrypt(utils.buffer.from('hello-rsa', 'utf8'), `$x509Pem`);
                const c2 = utils.crypto.rsaEncrypt('hello-rsa', `$pkcs1Pem`);
                const h1 = utils.buffer.bufToString(c1, 'hex');
                const h2 = utils.buffer.bufToString(c2, 'hex');
                if (c1.length !== 64 || h1 !== h2) {
                  throw new Error('RSA X509 与 PKCS1 无填充加密结果不一致: ' + c1.length);
                }
                return Promise.resolve('https://mock.local/' + h1);
              }
              // 超过 64 字节模长应抛出受控错误
              utils.crypto.rsaEncrypt('x'.repeat(65), `$x509Pem`);
              return Promise.resolve('https://mock.local/never');
            });
            send(EVENT_NAMES.inited, {
              sources: { wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val okRes = engine.resolveMusicUrl(sampleTrack().copy(name = "rsa_ok"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(okRes)
        assertEquals(128, okRes.data.url.substringAfterLast('/').length)

        val failRes = engine.resolveMusicUrl(sampleTrack().copy(name = "rsa_too_long"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Failure>(failRes)
        engine.close()
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `JS 端支持 buffer latin1 binary 往返及 zlib 异步压缩解压与 randomBytes`() = runTest {
        val engine = QuickJsLxScriptEngine(DummyHttpClient())
        val script = """
            const { EVENT_NAMES, on, send, utils } = globalThis.lx;
            on(EVENT_NAMES.request, async ({ info }) => {
              if (info.musicInfo.name === 'bad_zlib') {
                await utils.zlib.inflate(utils.buffer.from('not-a-zlib-stream', 'utf8'));
                return 'https://mock.local/never';
              }
              const rawBytes = new Uint8Array([0x00, 0x41, 0x80, 0xff, 0x7f]);
              const latin = utils.buffer.bufToString(rawBytes, 'latin1');
              const roundTrip = utils.buffer.from(latin, 'binary');
              if (roundTrip.length !== 5 || roundTrip[2] !== 0x80 || roundTrip[3] !== 0xff) {
                throw new Error('latin1/binary 字节往返不一致');
              }

              const rand = utils.crypto.randomBytes(16);
              if (!(rand instanceof Uint8Array) || rand.length !== 16) {
                throw new Error('randomBytes 返回类型或长度错误');
              }

              const text = 'lx-zlib-roundtrip-' + 'x'.repeat(50);
              const deflated = await utils.zlib.deflate(utils.buffer.from(text, 'utf8'));
              const inflated = await utils.zlib.inflate(deflated);
              const restored = utils.buffer.bufToString(inflated, 'utf8');
              if (restored !== text) {
                throw new Error('zlib 往返内容不匹配');
              }
              return 'https://mock.local/zlib-ok/' + deflated.length;
            });
            send(EVENT_NAMES.inited, {
              sources: { wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))
        val okRes = engine.resolveMusicUrl(sampleTrack(), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(okRes)
        assertTrue(okRes.data.url.startsWith("https://mock.local/zlib-ok/"))

        val failRes = engine.resolveMusicUrl(sampleTrack().copy(name = "bad_zlib"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Failure>(failRes)
        engine.close()
    }

    @Test
    fun `PlatformScriptPrimitives aesEncrypt 多密钥长度、模式别名与非法参数拦截`() {
        val plain = "0123456789abcdef".encodeToByteArray()
        val key16 = "0123456789abcdef".encodeToByteArray()
        val key24 = "0123456789abcdef01234567".encodeToByteArray()
        val key32 = "0123456789abcdef0123456789abcdef".encodeToByteArray()
        val iv16 = "fedcba9876543210".encodeToByteArray()

        val ecb128 = PlatformScriptPrimitives.aesEncrypt(plain, "aes-128-ecb", key16, ByteArray(0))
        val ecbAlias = PlatformScriptPrimitives.aesEncrypt(plain, "ECB", key16, ByteArray(0))
        assertContentEquals(ecb128, ecbAlias)
        assertEquals(32, ecb128.size)

        val cbc192 = PlatformScriptPrimitives.aesEncrypt(plain, "aes-192-cbc", key24, iv16)
        val cbc256 = PlatformScriptPrimitives.aesEncrypt(plain, "aes-256-cbc", key32, iv16)
        val cbcAlias = PlatformScriptPrimitives.aesEncrypt(plain, "cbc", key32, iv16)
        assertEquals(32, cbc192.size)
        assertContentEquals(cbc256, cbcAlias)

        // 密钥长度不匹配、IV 长度错误、不支持模式均抛 IllegalArgumentException
        assertFailsWith<IllegalArgumentException> {
            PlatformScriptPrimitives.aesEncrypt(plain, "aes-128-cbc", ByteArray(15), iv16)
        }
        assertFailsWith<IllegalArgumentException> {
            PlatformScriptPrimitives.aesEncrypt(plain, "aes-256-cbc", key16, iv16)
        }
        assertFailsWith<IllegalArgumentException> {
            PlatformScriptPrimitives.aesEncrypt(plain, "aes-128-cbc", key16, ByteArray(8))
        }
        assertFailsWith<IllegalArgumentException> {
            PlatformScriptPrimitives.aesEncrypt(plain, "aes-128-gcm", key16, iv16)
        }
    }

    @Test
    fun `zlib 并发超过上限返回受控错误且派发取消回收后后续请求正常`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        val blockingHttp = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                started.complete(Unit)
                gate.await()
                return AppResult.Success(HttpResponseData(200, emptyMap(), """{"url":"https://mock.local/late.mp3"}"""))
            }
        }
        val engine = QuickJsLxScriptEngine(blockingHttp)
        val script = """
            const { EVENT_NAMES, on, send, request, utils } = globalThis.lx;
            on(EVENT_NAMES.request, async ({ info }) => {
              if (info.musicInfo.name === 'burst_zlib') {
                const payload = utils.buffer.from('burst-data-'.repeat(20), 'utf8');
                const tasks = [];
                for (let i = 0; i < 24; i++) {
                  tasks.push(utils.zlib.deflate(payload));
                }
                const results = await Promise.allSettled(tasks);
                const okCount = results.filter(r => r.status === 'fulfilled').length;
                const errCount = results.filter(r => r.status === 'rejected').length;
                if (okCount === 0 || okCount + errCount !== 24) {
                  throw new Error('zlib 并发统计异常: ' + okCount + '/' + errCount);
                }
                return 'https://mock.local/burst/' + okCount + '/' + errCount;
              }
              if (info.musicInfo.name === 'cancel_me') {
                await utils.zlib.deflate(utils.buffer.from('pre', 'utf8'));
                return await new Promise((resolve, reject) => {
                  request('https://mock.local/wait', (err, resp, body) => {
                    if (err) return reject(err);
                    resolve(body.url);
                  });
                });
              }
              const restored = await utils.zlib.inflate(await utils.zlib.deflate(utils.buffer.from('ok', 'utf8')));
              return 'https://mock.local/' + utils.buffer.bufToString(restored, 'utf8');
            });
            send(EVENT_NAMES.inited, {
              sources: { wy: { name: '网易云', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent()

        assertIs<AppResult.Success<*>>(engine.loadScript(script))

        // 1. 并发超过上限（24 > 16）全部受控 settle，不挂死或崩溃
        val burstRes = engine.resolveMusicUrl(sampleTrack().copy(name = "burst_zlib"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(burstRes)
        assertTrue(burstRes.data.url.startsWith("https://mock.local/burst/"))

        // 2. 在途派发取消回收后，后续正常 zlib 请求继续成功
        val cancelJob = launch {
            engine.resolveMusicUrl(sampleTrack().copy(name = "cancel_me"), AudioQuality.STANDARD_128K)
        }
        started.await()
        cancelJob.cancelAndJoin()
        gate.complete(Unit)

        val nextRes = engine.resolveMusicUrl(sampleTrack().copy(name = "normal"), AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(nextRes)
        assertEquals("https://mock.local/ok", nextRes.data.url)
        engine.close()
    }
}
