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
    private const val PROBE_TIMEOUT_MS = 3_000
    private const val MAX_REDIRECTS = 3

    /**
     * 轻量 `HEAD` 探活（3s 超时，校验 HTTPS 与公网 IP），仅 2xx 视为可用。
     */
    suspend fun probeUrl(url: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val headConn = openSafeConnection(
                initialUrl = url,
                method = "HEAD",
                connectTimeoutMs = PROBE_TIMEOUT_MS,
                readTimeoutMs = PROBE_TIMEOUT_MS
            )
            val headCode = try {
                headConn.responseCode
            } finally {
                headConn.disconnect()
            }
            if (headCode in 200..299) return@withContext true
            // 部分加速反代对 HEAD 返回 405，降级为带 Range 的轻量 GET 探活
            if (headCode != 405 && headCode != 501) return@withContext false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // 继续尝试轻量 GET Range 探活
        }
        try {
            val getConn = openSafeConnection(
                initialUrl = url,
                method = "GET",
                connectTimeoutMs = PROBE_TIMEOUT_MS,
                readTimeoutMs = PROBE_TIMEOUT_MS,
                extraHeaders = mapOf("Range" to "bytes=0-0")
            )
            try {
                getConn.responseCode in 200..299
            } finally {
                getConn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun fetchText(url: String, maxBytes: Long = 512L * 1024): String = withContext(Dispatchers.IO) {
        val candidates = SkinMirrorRouter.resolveCandidates(url, probeOfficialUrl = url)
        var lastError: Throwable? = null
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            try {
                val text = fetchTextSingle(candidate, maxBytes)
                SkinMirrorRouter.markRouteSucceeded(candidate, officialUrl = url)
                return@withContext text
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                SkinMirrorRouter.markRouteFailed(candidate)
                lastError = e
            }
        }
        throw (lastError as? SkinInstallException)
            ?: SkinInstallException(lastError?.message ?: "索引请求失败", lastError)
    }

    private suspend fun fetchTextSingle(url: String, maxBytes: Long): String {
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
                return out.toString(Charsets.UTF_8.name())
            }
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadZip(
        url: String,
        expectedSizeBytes: Long?,
        partFile: File,
        expectedSha256: String? = null,
        onProgress: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val candidates = SkinMirrorRouter.resolveCandidates(url, probeOfficialUrl = url)
        var lastError: Throwable? = null
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            onProgress(0)
            try {
                downloadZipSingle(candidate, expectedSizeBytes, partFile, onProgress)
                if (!expectedSha256.isNullOrBlank()) {
                    val actualSha256 = SkinSecurityGuards.computeSha256Hex(partFile)
                    if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                        throw SkinInstallException("皮肤包 SHA-256 校验失败")
                    }
                }
                SkinMirrorRouter.markRouteSucceeded(candidate, officialUrl = url)
                return@withContext
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Throwable) {
                partFile.delete()
                SkinMirrorRouter.markRouteFailed(candidate)
                lastError = e
            }
        }
        throw (lastError as? SkinInstallException)
            ?: SkinInstallException(lastError?.message ?: "网络下载失败", lastError)
    }

    private suspend fun downloadZipSingle(
        url: String,
        expectedSizeBytes: Long?,
        partFile: File,
        onProgress: (Int) -> Unit
    ) {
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

    private suspend fun openSafeConnection(
        initialUrl: String,
        method: String = "GET",
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        extraHeaders: Map<String, String> = emptyMap()
    ): HttpsURLConnection {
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
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                requestMethod = method
                setRequestProperty("User-Agent", "XMusic/1.3")
                setRequestProperty("Accept-Encoding", "identity")
                extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                sslSocketFactory = PinnedIpSslSocketFactory(
                    delegate = sslSocketFactory,
                    sniHost = host,
                    pinnedAddress = pinnedAddress,
                    connectTimeoutMs = connectTimeoutMs
                )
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
        private val pinnedAddress: InetAddress,
        private val connectTimeoutMs: Int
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
            raw.connect(InetSocketAddress(pinnedAddress, if (port > 0) port else 443), connectTimeoutMs)
            return delegate.createSocket(raw, sniHost, if (port > 0) port else 443, true)
        }
    }
}
