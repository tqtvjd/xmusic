package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.WebDavConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WebDavClientTest {

    private class FakeHttpClient(
        private val handler: (HttpRequestSpec) -> AppResult<HttpResponseData>
    ) : NetworkHttpClient {
        val requests = mutableListOf<HttpRequestSpec>()
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            requests.add(request)
            return handler(request)
        }
    }

    private val sampleConfig = WebDavConfig(
        serverUrl = "https://dav.example.com/dav",
        username = "alice",
        password = "secret",
        remoteDir = "/XMusic/Backup"
    )

    @Test
    fun `测试连接发送 PROPFIND 且携带 Basic 鉴权头`() = runTest {
        val client = FakeHttpClient {
            AppResult.Success(HttpResponseData(statusCode = 207, headers = emptyMap(), body = ""))
        }
        val webDav = WebDavClient(client)
        val res = webDav.testConnection(sampleConfig)

        assertIs<AppResult.Success<Unit>>(res)
        val req = client.requests.single()
        assertEquals("PROPFIND", req.method)
        assertEquals("https://dav.example.com/dav/", req.url)
        assertEquals("0", req.headers["Depth"])
        assertTrue(req.headers["Authorization"]?.startsWith("Basic ") == true)
    }

    @Test
    fun `鉴权失败 401 返回明确中文错误`() = runTest {
        val client = FakeHttpClient {
            AppResult.Success(HttpResponseData(statusCode = 401, headers = emptyMap(), body = ""))
        }
        val webDav = WebDavClient(client)
        val res = webDav.testConnection(sampleConfig)

        assertIs<AppResult.Failure>(res)
        assertIs<AppError.Network>(res.error)
        assertTrue(res.error.message.contains("鉴权失败"))
    }

    @Test
    fun `上传文件自动逐级创建目录并 PUT`() = runTest {
        val client = FakeHttpClient { req ->
            when (req.method) {
                "MKCOL" -> {
                    val code = if (req.url.endsWith("/XMusic/")) 405 else 201
                    AppResult.Success(HttpResponseData(statusCode = code, headers = emptyMap(), body = ""))
                }
                "PUT" -> AppResult.Success(HttpResponseData(statusCode = 201, headers = emptyMap(), body = ""))
                else -> AppResult.Failure(AppError.Unknown("unexpected"))
            }
        }
        val webDav = WebDavClient(client)
        val res = webDav.uploadFile(sampleConfig, "xmusic-backup.json", "{}")

        assertIs<AppResult.Success<Unit>>(res)
        assertEquals(listOf("MKCOL", "MKCOL", "PUT"), client.requests.map { it.method })
        assertEquals("https://dav.example.com/dav/XMusic/Backup/xmusic-backup.json", client.requests.last().url)
    }

    @Test
    fun `下载文件支持成功与 404 提示`() = runTest {
        val successClient = FakeHttpClient {
            AppResult.Success(HttpResponseData(statusCode = 200, headers = emptyMap(), body = """{"ok":true}"""))
        }
        val resOk = WebDavClient(successClient).downloadFile(sampleConfig, "xmusic-backup.json")
        assertIs<AppResult.Success<String>>(resOk)
        assertEquals("""{"ok":true}""", resOk.data)

        val notFoundClient = FakeHttpClient {
            AppResult.Success(HttpResponseData(statusCode = 404, headers = emptyMap(), body = ""))
        }
        val res404 = WebDavClient(notFoundClient).downloadFile(sampleConfig, "xmusic-backup.json")
        assertIs<AppResult.Failure>(res404)
        assertTrue(res404.error.message.contains("暂无备份文件"))
    }

    @Test
    fun `未确认的 HTTP 操作不会发送任何请求`() = runTest {
        val http = FakeHttpClient { error("未确认时不可发送请求") }
        val webDav = WebDavClient(http)
        val config = sampleConfig.copy(serverUrl = " HTTP://dav.example.com/dav ")

        assertIs<AppResult.Failure>(webDav.testConnection(config))
        assertIs<AppResult.Failure>(webDav.ensureDirectory(config))
        assertIs<AppResult.Failure>(webDav.uploadFile(config, "backup.json", "{}"))
        assertIs<AppResult.Failure>(webDav.downloadFile(config, "backup.json"))
        assertTrue(http.requests.isEmpty())
    }

    @Test
    fun `确认仅放行本次 HTTP 操作`() = runTest {
        val http = FakeHttpClient {
            AppResult.Success(HttpResponseData(statusCode = 207, headers = emptyMap(), body = ""))
        }
        val webDav = WebDavClient(http)
        val config = sampleConfig.copy(serverUrl = "http://dav.example.com/dav")

        assertIs<AppResult.Success<Unit>>(webDav.testConnection(config, allowInsecureHttp = true))
        assertIs<AppResult.Failure>(webDav.testConnection(config))
        assertEquals(1, http.requests.size)
    }

    @Test
    fun `创建目录遇到重定向时停止上传且错误不包含重定向地址`() = runTest {
        val http = FakeHttpClient {
            AppResult.Success(
                HttpResponseData(statusCode = 301, headers = mapOf("Location" to "https://redirect.example.com"), body = "")
            )
        }
        val result = assertIs<AppResult.Failure>(WebDavClient(http).uploadFile(sampleConfig, "backup.json", "{}"))

        assertEquals("MKCOL", http.requests.single().method)
        assertEquals(301, assertIs<AppError.Network>(result.error).statusCode)
        assertTrue("redirect.example.com" !in result.error.message)
    }
}
