package com.xmusic.core.network

import com.sun.net.httpserver.HttpServer
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalEncodingApi::class)
class KtorNetworkHttpClientBinaryTest {

    @Test
    fun `支持 bodyBytesBase64 原始字节上传与 binaryResponse 原始字节无损下载及 statusMessage`(): Unit = runBlocking {
        val uploadedBytes = byteArrayOf(0x00, 0x01, 0x80.toByte(), 0xfe.toByte(), 0xff.toByte())
        val responseBytes = byteArrayOf(0x00, 0x7f, 0x80.toByte(), 0xff.toByte(), 0x10)
        val receivedBody = AtomicReference<ByteArray?>(null)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/bin") { exchange ->
            receivedBody.set(exchange.requestBody.readBytes())
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            exchange.sendResponseHeaders(201, responseBytes.size.toLong())
            exchange.responseBody.use { it.write(responseBytes) }
        }
        server.start()
        val httpClient = createPlatformHttpClient()
        try {
            val client = KtorNetworkHttpClient(httpClient = httpClient)
            val result = client.execute(
                HttpRequestSpec(
                    url = "http://127.0.0.1:${server.address.port}/bin",
                    method = "POST",
                    bodyBytesBase64 = Base64.encode(uploadedBytes),
                    binaryResponse = true
                )
            )
            assertIs<AppResult.Success<HttpResponseData>>(result)
            val data = result.data
            assertEquals(201, data.statusCode)
            assertTrue(data.statusMessage.isNotBlank())
            assertEquals("", data.body)
            val actualReceived = assertNotNull(receivedBody.get())
            assertContentEquals(uploadedBytes, actualReceived)
            val downloaded = Base64.decode(assertNotNull(data.bodyBytesBase64))
            assertContentEquals(responseBytes, downloaded)
        } finally {
            httpClient.close()
            server.stop(0)
        }
    }

    @Test
    fun `binaryResponse 超过 maxResponseBytes 时拦截并返回受控错误`(): Unit = runBlocking {
        val largeBytes = ByteArray(64) { it.toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/large") { exchange ->
            exchange.sendResponseHeaders(200, largeBytes.size.toLong())
            exchange.responseBody.use { it.write(largeBytes) }
        }
        server.start()
        val httpClient = createPlatformHttpClient()
        try {
            val client = KtorNetworkHttpClient(httpClient = httpClient, maxResponseBytes = 16)
            val result = client.execute(
                HttpRequestSpec(
                    url = "http://127.0.0.1:${server.address.port}/large",
                    binaryResponse = true
                )
            )
            assertIs<AppResult.Failure>(result)
            assertIs<AppError.Network>(result.error)
        } finally {
            httpClient.close()
            server.stop(0)
        }
    }
}
