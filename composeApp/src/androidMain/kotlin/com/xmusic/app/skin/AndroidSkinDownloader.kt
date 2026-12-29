package com.xmusic.app.skin

import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

/**
 * 皮肤远程索引与 ZIP 包 HTTPS 下载器（禁用自动重定向，固定已校验 IP 防 DNS Rebinding）。
 */
internal object AndroidSkinDownloader {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_REDIRECTS = 3

    suspend fun fetchText(url: String, maxBytes: Long = 512L * 1024): String = withContext(Dispatchers.IO) {
        val conn = openSafeConnection(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw SkinInstallException("索引请求失败 (HTTP $code)")
            val len = conn.contentLengthLong
            if (len > maxBytes) throw SkinInstallException("索引响应体过大")
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw SkinInstallException("索引响应体超出上限")
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadZip(
        url: String,
        expectedSizeBytes: Long?,
        partFile: File,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        partFile.parentFile?.mkdirs()
        if (partFile.exists()) partFile.delete()

        val conn = openSafeConnection(url)
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw SkinInstallException("下载失败 (HTTP $code)")
            val contentLength = conn.contentLengthLong
            if (contentLength > SkinSchemaConstants.MAX_ZIP_BYTES) {
                throw SkinInstallException("皮肤包体超过 8 MB 安全上限")
            }
            if (contentLength > 0L && expectedSizeBytes != null && expectedSizeBytes > 0L &&
                contentLength != expectedSizeBytes
            ) {
                throw SkinInstallException("皮肤包体大小与索引声明不符")
            }
            val totalExpected = when {
                contentLength > 0L -> contentLength
                expectedSizeBytes != null && expectedSizeBytes > 0L -> expectedSizeBytes
                else -> -1L
            }
            var written = 0L
            var lastReported = -1
            val buffer = ByteArray(8192)
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        written += read
                        if (written > SkinSchemaConstants.MAX_ZIP_BYTES) {
                            throw SkinInstallException("下载流超过 8 MB 安全上限")
                        }
                        output.write(buffer, 0, read)
                        if (totalExpected > 0L) {
                            val pct = ((written * 100L) / totalExpected).toInt().coerceIn(0, 100)
                            if (pct != lastReported) {
                                lastReported = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (written <= 0L) throw SkinInstallException("下载的皮肤包为空")
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Throwable) {
            partFile.delete()
            if (e is SkinInstallException) throw e
            throw SkinInstallException(e.message ?: "网络下载失败", e)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun openSafeConnection(initialUrl: String): HttpsURLConnection {
        var currentUrl = initialUrl.trim()
        var redirects = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            if (!SkinSecurityGuards.isSafeHttpsUrl(currentUrl)) {
                throw SkinInstallException("仅允许安全的 HTTPS 地址")
            }
            val host = URI(currentUrl).host
            val pinnedAddress = SkinSecurityGuards.resolveAndValidatePublicAddress(host)
                ?: throw SkinInstallException("禁止访问本地或内网地址")

            val conn = (URL(currentUrl).openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                sslSocketFactory = PinnedIpSslSocketFactory(sslSocketFactory, host, pinnedAddress)
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank() || redirects >= MAX_REDIRECTS) {
                        throw SkinInstallException("重定向次数过多或目标无效")
                    }
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    redirects++
                    continue
                }
                return conn
            } catch (e: Throwable) {
                conn.disconnect()
                throw e
            }
        }
    }

    /**
     * 绑定单次 DNS 解析并校验后的公网 [pinnedAddress] 建立底层 TCP 连接，同时保持 [sniHost] 的 TLS SNI 与证书校验。
     */
    private class PinnedIpSslSocketFactory(
        private val delegate: SSLSocketFactory,
        private val sniHost: String,
        private val pinnedAddress: InetAddress
    ) : SSLSocketFactory() {
        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
            val remoteAddress = s.inetAddress
            if (remoteAddress == null || remoteAddress != pinnedAddress || !SkinSecurityGuards.isPublicAddress(remoteAddress)) {
                runCatching { s.close() }
                throw java.io.IOException("检测到非法重定向或 DNS 绑定异常")
            }
            return delegate.createSocket(s, sniHost, port, autoClose)
        }

        override fun createSocket(host: String, port: Int): Socket =
            connectPinned(port)

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            connectPinned(port)

        override fun createSocket(host: InetAddress, port: Int): Socket =
            connectPinned(port)

        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            connectPinned(port)

        private fun connectPinned(port: Int): Socket {
            val raw = Socket()
            raw.connect(InetSocketAddress(pinnedAddress, if (port > 0) port else 443), CONNECT_TIMEOUT_MS)
            return delegate.createSocket(raw, sniHost, if (port > 0) port else 443, true)
        }
    }
}
