package com.xmusic.core.script

/**
 * 音源 JS 沙箱的网络与音频直链安全校验策略（纯 Kotlin，跨平台可用）。
 */
internal object ScriptSandboxPolicy {

    private val ALLOWED_METHODS = setOf("GET", "POST", "HEAD", "PUT")

    /**
     * 校验脚本发起的 HTTP 请求是否合法。
     * @return 合法返回 null，不合法返回拒绝原因。
     */
    fun validateHttpRequest(rawUrl: String, rawMethod: String): String? {
        val method = rawMethod.trim().uppercase()
        if (method !in ALLOWED_METHODS) {
            return "不允许的 HTTP 请求方法：$method"
        }
        val url = rawUrl.trim()
        if (!hasHttpScheme(url)) {
            return "仅允许 http/https 网络请求"
        }
        val host = extractHost(url)?.lowercase()?.trimEnd('.')
            ?: return "无效的请求地址"
        if (host.isEmpty() || isBlockedHost(host)) {
            return "禁止访问本地或内网地址"
        }
        return null
    }

    /** 校验脚本返回的音频直链协议，禁止 file://、content:// 等本地 URI。 */
    fun isAllowedAudioUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (!hasHttpScheme(url)) return false
        val host = extractHost(url)
        return !host.isNullOrBlank()
    }

    private fun hasHttpScheme(url: String): Boolean {
        return url.startsWith("https://", ignoreCase = true) ||
            url.startsWith("http://", ignoreCase = true)
    }

    private fun extractHost(url: String): String? {
        val schemeEnd = url.indexOf("://")
        if (schemeEnd < 0) return null
        val afterScheme = url.substring(schemeEnd + 3)
        val authorityEnd = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd >= 0) afterScheme.substring(0, authorityEnd) else afterScheme
        if (authority.isEmpty()) return null
        // 去除 userinfo@
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return null
        return if (hostPort.startsWith('[')) {
            // IPv6 字面量：[::1]:8080
            val closeBracket = hostPort.indexOf(']')
            if (closeBracket <= 1) null else hostPort.substring(1, closeBracket)
        } else {
            hostPort.substringBefore(':')
        }
    }

    private fun isBlockedHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".localhost")) {
            return true
        }
        // IPv6 环回、未指定、唯一本地地址（fc00::/7）、链路本地（fe80::/10）及 IPv4 映射地址
        if (host.contains(':')) {
            val normalized = host.lowercase()
            if (normalized == "::1" || normalized == "::" || normalized == "0:0:0:0:0:0:0:1") {
                return true
            }
            if (normalized.startsWith("fc") || normalized.startsWith("fd") ||
                normalized.startsWith("fe8") || normalized.startsWith("fe9") ||
                normalized.startsWith("fea") || normalized.startsWith("feb")
            ) {
                return true
            }
            if (normalized.startsWith("::ffff:")) {
                val mapped = normalized.removePrefix("::ffff:")
                return isBlockedIpv4(mapped)
            }
            return false
        }
        return isBlockedIpv4(host)
    }

    private fun isBlockedIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b, _, _) = octets
        return when {
            a == 0 -> true                                // 0.0.0.0/8
            a == 10 -> true                               // 10.0.0.0/8
            a == 127 -> true                              // 127.0.0.0/8 环回
            a == 169 && b == 254 -> true                  // 169.254.0.0/16 链路本地/云元数据
            a == 172 && b in 16..31 -> true               // 172.16.0.0/12
            a == 192 && b == 168 -> true                  // 192.168.0.0/16
            a == 100 && b in 64..127 -> true              // 100.64.0.0/10 CGNAT
            else -> false
        }
    }
}
