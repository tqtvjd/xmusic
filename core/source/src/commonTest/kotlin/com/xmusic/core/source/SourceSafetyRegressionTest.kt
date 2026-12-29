package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kg.KgResponseParser
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SourceSafetyRegressionTest {

    @Test
    fun `酷狗歌词候选解析区分畸形响应失败与合法空候选`() {
        val malformed = KgResponseParser.parseLyricCandidateResult("<html>502 Bad Gateway</html>")
        assertIs<AppResult.Failure>(malformed)
        assertIs<AppError.ParseError>(malformed.error)

        val empty = KgResponseParser.parseLyricCandidateResult("""{"candidates": []}""")
        val success = assertIs<AppResult.Success<Pair<String, String>?>>(empty)
        assertNull(success.data)
    }

    @Test
    fun `QQ音乐搜索关键词含换行符与双引号时生成合法 JSON 请求体`() = runTest {
        var capturedBody: String? = null
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                // 空结果会继续走旧版 GET 兜底（body 为空），仅记录移动搜索的 POST 请求体。
                request.body?.let { capturedBody = it }
                return AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":0,"req_0":{"data":{"body":{"song":{"list":[]}},"meta":{"sum":0}}}}"""))
            }
        }
        val provider = TxMetadataProvider(client)
        provider.search("周杰伦\n\"晴天\"\t\\test", page = 1, limit = 10)

        val parsed = Json.parseToJsonElement(capturedBody!!).jsonObject
        assertEquals("11", parsed["comm"]!!.jsonObject["ct"].toString().trim('"'))
        assertEquals(36, parsed["comm"]!!.jsonObject["QIMEI36"].toString().trim('"').length)
    }

    @Test
    fun `网易云封面请求拒绝非数字 songMid 防止 JSON 注入`() = runTest {
        var called = false
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                called = true
                return AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
            }
        }
        val provider = WyMetadataProvider(client)
        val result = provider.getCover(
            Track("wy_bad", "123},{\"id\":456", "恶意歌名", "歌手", platform = MusicPlatform.WY)
        )
        assertIs<AppResult.Failure>(result)
        assertEquals(false, called)
    }

    @Test
    fun `酷狗歌词搜索携带歌手前缀与毫秒时长并跳过异歌手第一条候选`() = runTest {
        var searchUrl = ""
        var downloadUrl = ""
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                if (request.url.startsWith("https://lyrics.kugou.com/search")) {
                    searchUrl = request.url
                    return AppResult.Success(
                        HttpResponseData(
                            200,
                            emptyMap(),
                            """
                            {
                              "candidates": [
                                {"id":"wrong_1","accesskey":"k1","song":"月亮照山川","singer":"王铮亮","duration":243000,"score":60},
                                {"id":"right_2","accesskey":"k2","song":"月亮照山川 (DJ默涵版)","singer":"窝窝","duration":228075,"score":50}
                              ]
                            }
                            """.trimIndent()
                        )
                    )
                }
                downloadUrl = request.url
                return AppResult.Success(HttpResponseData(200, emptyMap(), """{"content":""}"""))
            }
        }
        val provider = KgMetadataProvider(client)
        val track = Track(
            id = "kg_dj",
            songMid = "HASH123",
            name = "月亮照山川 (DJ版)",
            artist = "窝窝 / 特邀嘉宾",
            durationMs = 228_046L,
            platform = MusicPlatform.KG
        )

        provider.getLyric(track)

        assertEquals(true, searchUrl.contains("keyword=%E7%AA%9D%E7%AA%9D%20-%20"))
        assertEquals(true, searchUrl.contains("timelength=228046"))
        assertEquals(true, downloadUrl.contains("id=right_2"))
    }

    @Test
    fun `酷狗歌词候选全部为异歌手且无高分精确匹配时返回空避免误配`() {
        val target = Track(
            id = "kg_1",
            songMid = "HASH123",
            name = "月亮照山川",
            artist = "窝窝",
            durationMs = 197_000L,
            platform = MusicPlatform.KG
        )
        val raw = """
            {
              "candidates": [
                {"id":"wrong_1","accesskey":"k1","song":"月亮照山川","singer":"王铮亮","duration":243000,"score":60},
                {"id":"wrong_2","accesskey":"k2","song":"月亮照山川","singer":"唐音僧","duration":199205,"score":50}
              ]
            }
        """.trimIndent()

        val parsed = KgResponseParser.parseLyricCandidateResult(raw, targetTrack = target)
        val success = assertIs<AppResult.Success<Pair<String, String>?>>(parsed)
        assertNull(success.data)
    }
}
