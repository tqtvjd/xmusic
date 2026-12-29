package com.xmusic.app.skin

import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * 皮肤远程下载与本地存储安全守卫（SSRF 保留段拦截 + SHA-256 校验）。
 */
internal object SkinSecurityGuards {

    /**
     * 校验 URL 是否为合法 HTTPS 协议：拒绝 `userInfo`、拒绝非 443 端口、校验 URI/URL host 一致。
     */
    fun isSafeHttpsUrl(url: String): Boolean {
        val trimmed = url.trim()
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.rawUserInfo != null || uri.userInfo != null) return false
        if (uri.port != -1 && uri.port != 443) return false
        val uriHost = uri.host?.takeIf { it.isNotBlank() } ?: return false
        val parsedUrl = runCatching { URL(trimmed) }.getOrNull() ?: return false
        return uriHost.equals(parsedUrl.host, ignoreCase = true)
    }

    /**
     * 单次解析主机并校验所有返回 IP 均为公网地址，返回首个可用公网 [InetAddress]；任一不合法返回 `null`。
     */
    fun resolveAndValidatePublicAddress(host: String): InetAddress? {
        if (host.isBlank()) return null
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrNull() ?: return null
        if (addresses.isEmpty()) return null
        if (addresses.any { !isPublicAddress(it) }) return null
        return addresses.first()
    }

    /**
     * 兼容调用方：校验主机所有解析 IP 是否均为公网地址。
     */
    fun isPublicHost(host: String): Boolean = resolveAndValidatePublicAddress(host) != null

    /**
     * 严格按字节数组校验 IPv4/IPv6 是否为公网单播地址（拦截 CGNAT、ULA、链路本地、保留段及 IPv4-mapped）。
     */
    fun isPublicAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress || addr.isMulticastAddress
        ) {
            return false
        }
        return when (addr) {
            is Inet4Address -> isPublicIpv4Bytes(addr.address)
            is Inet6Address -> isPublicIpv6Bytes(addr.address)
            else -> false
        }
    }

    private fun isPublicIpv4Bytes(b: ByteArray): Boolean {
        if (b.size != 4) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        val b2 = b[2].toInt() and 0xFF
        return when {
            b0 == 0 -> false                                    // 0.0.0.0/8 ("this" network)
            b0 == 10 -> false                                   // 10.0.0.0/8 (RFC1918)
            b0 == 100 && (b1 in 64..127) -> false               // 100.64.0.0/10 (CGNAT)
            b0 == 127 -> false                                  // 127.0.0.0/8 (Loopback)
            b0 == 169 && b1 == 254 -> false                     // 169.254.0.0/16 (Link-Local / 云元数据)
            b0 == 172 && (b1 in 16..31) -> false                // 172.16.0.0/12 (RFC1918)
            b0 == 192 && b1 == 0 && b2 == 0 -> false            // 192.0.0.0/24 (IETF Protocol)
            b0 == 192 && b1 == 0 && b2 == 2 -> false            // 192.0.2.0/24 (TEST-NET-1)
            b0 == 192 && b1 == 168 -> false                     // 192.168.0.0/16 (RFC1918)
            b0 == 198 && (b1 == 18 || b1 == 19) -> false        // 198.18.0.0/15 (Benchmarking)
            b0 == 198 && b1 == 51 && b2 == 100 -> false         // 198.51.100.0/24 (TEST-NET-2)
            b0 == 203 && b1 == 0 && b2 == 113 -> false          // 203.0.113.0/24 (TEST-NET-3)
            b0 >= 224 -> false                                  // 224.0.0.0/4 Multicast + 240.0.0.0/4 Reserved
            else -> true
        }
    }

    private fun isPublicIpv6Bytes(b: ByteArray): Boolean {
        if (b.size != 16) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        // ::/128 (unspecified) 或 ::1/128 (loopback)
        if (b.sliceArray(0..14).all { it == 0.toByte() } && (b[15] == 0.toByte() || b[15] == 1.toByte())) {
            return false
        }
        // fc00::/7 (Unique Local Address)
        if ((b0 and 0xFE) == 0xFC) return false
        // fe80::/10 (Link-Local)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
        // ff00::/8 (Multicast)
        if (b0 == 0xFF) return false
        // ::ffff:0:0/96 (IPv4-mapped IPv6) -> 剥出末 4 字节校验 IPv4
        val isV4Mapped = (0..9).all { b[it] == 0.toByte() } &&
            b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
        if (isV4Mapped) return isPublicIpv4Bytes(b.sliceArray(12..15))
        // 64:ff9b::/96 (NAT64) -> 剥出末 4 字节校验 IPv4
        val isNat64 = b[0] == 0x00.toByte() && b[1] == 0x64.toByte() &&
            b[2] == 0xFF.toByte() && b[3] == 0x9B.toByte() &&
            (4..11).all { b[it] == 0.toByte() }
        if (isNat64) return isPublicIpv4Bytes(b.sliceArray(12..15))
        // 2001:db8::/32 (Documentation)
        if (b0 == 0x20 && b1 == 0x01 && (b[2].toInt() and 0xFF) == 0x0D && (b[3].toInt() and 0xFF) == 0xB8) {
            return false
        }
        return true
    }

    /**
     * 流式计算文件 SHA-256（64 位小写十六进制）。
     */
    fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
