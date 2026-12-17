package com.xmusic.core.source

import com.xmusic.core.model.ExternalPlaylistLink
import com.xmusic.core.model.MusicPlatform

/**
 * 外部平台公开歌单链接 / 分享文案 / 纯 ID 解析器（纯 KMP，含协议与私网地址安全校验）。
 */
object ExternalPlaylistLinkParser {

    private val URL_REGEX = Regex("""https?://[^\s"'<>）)】】]+""", RegexOption.IGNORE_CASE)
    private val PURE_NUMERIC_ID_REGEX = Regex("""^\d{5,20}$""")
    private val PURE_KG_GCID_REGEX = Regex("""^gcid_[A-Za-z0-9_-]{6,64}$""", RegexOption.IGNORE_CASE)

    private val WY_QUERY_ID = Regex("""[?&#]id=(\d{4,20})""", RegexOption.IGNORE_CASE)
    private val WY_PATH_ID = Regex("""/playlist/(\d{4,20})""", RegexOption.IGNORE_CASE)

    private val TX_PATH_ID = Regex("""/(?:playlist|playsquare|details)/(\d{4,20})""", RegexOption.IGNORE_CASE)
    private val TX_QUERY_ID = Regex("""[?&#](?:id|tid|disstid)=(\d{4,20})""", RegexOption.IGNORE_CASE)

    private val KW_PATH_ID = Regex("""/playlist_detail/(\d{4,20})""", RegexOption.IGNORE_CASE)
    private val KW_QUERY_ID = Regex("""[?&#](?:pid|id)=(\d{4,20})""", RegexOption.IGNORE_CASE)

    private val KG_SPECIAL_ID = Regex("""/(?:special/single|collection)/([A-Za-z0-9_-]{4,64})""", RegexOption.IGNORE_CASE)
    private val KG_QUERY_ID = Regex("""[?&#](?:gcid|specialid|id)=([A-Za-z0-9_-]{4,64})""", RegexOption.IGNORE_CASE)

    private val MG_PATH_ID = Regex("""/playlist/(\d{4,20})""", RegexOption.IGNORE_CASE)
    private val MG_QUERY_ID = Regex("""[?&#](?:id|playlistId)=(\d{4,20})""", RegexOption.IGNORE_CASE)

    private val QS_PATH_ID = Regex("""/playlist[^0-9]*(\d{5,24})""", RegexOption.IGNORE_CASE)
    private val QS_QUERY_ID = Regex("""[?&#](?:playlist_id|id)=(\d{5,24})""", RegexOption.IGNORE_CASE)

    private val SCHEME_PREFIX_REGEX = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")

    /**
     * 解析用户粘贴的分享文案、歌单 URL 或纯歌单 ID。
     * 若包含非法协议（如 file://、intent://）或环回/私网地址，返回 null。
     */
    fun parse(rawInput: String, manualPlatform: MusicPlatform? = null): ExternalPlaylistLink? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null

        // 若整段文本包含非 http/https 危险协议（如 file://, content://, intent://, javascript:），直接拒绝
        val lowered = text.lowercase()
        if (lowered.startsWith("javascript:") || lowered.startsWith("data:")) return null
        val schemeMatch = SCHEME_PREFIX_REGEX.find(text)
        if (schemeMatch != null && !lowered.startsWith("http://") && !lowered.startsWith("https://")) {
            return null
        }

        val urlMatch = URL_REGEX.find(text)
        if (urlMatch != null) {
            val url = urlMatch.value.trimEnd('.', ',', ';', '!', '?', ')', ']', '}', '。', '，', '！', '？')
            if (!isSafePublicHttpUrl(url)) return null
            return parseUrl(url, manualPlatform)
        }

        // 纯 ID 处理
        if (PURE_KG_GCID_REGEX.matches(text)) {
            return ExternalPlaylistLink(
                platform = manualPlatform ?: MusicPlatform.KG,
                listId = text,
                isRawId = true
            )
        }
        if (PURE_NUMERIC_ID_REGEX.matches(text)) {
            return ExternalPlaylistLink(
                platform = manualPlatform,
                listId = text,
                isRawId = true
            )
        }

        return null
    }

    /**
     * 校验 URL 必须为公网 http/https，禁止环回地址、IPv6 本地地址与私网 IPv4 地址。
     */
    fun isSafePublicHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        val lower = trimmed.lowercase()
        val afterScheme = when {
            lower.startsWith("https://") -> trimmed.substring(8)
            lower.startsWith("http://") -> trimmed.substring(7)
            else -> return false
        }
        if (afterScheme.isEmpty()) return false
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty() || '@' in authority) return false
        val host = extractHost(authority).lowercase()
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return false
        if (host == "::1" || host == "0:0:0:0:0:0:0:1" || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
            return false
        }
        val ipv4 = parseIpv4(host)
        if (ipv4 != null) {
            val (a, b, _, _) = ipv4
            if (a == 0 || a == 10 || a == 127) return false
            if (a == 169 && b == 254) return false
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
            if (a == 100 && b in 64..127) return false
        }
        return '.' in host
    }

    private fun parseUrl(url: String, manualPlatform: MusicPlatform?): ExternalPlaylistLink? {
        val host = extractHost(
            url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        ).lowercase()

        return when {
            host == "163cn.tv" || host.endsWith(".163cn.tv") -> ExternalPlaylistLink(
                platform = MusicPlatform.WY,
                listId = WY_QUERY_ID.find(url)?.groupValues?.get(1),
                extractedUrl = url,
                needsRedirectResolve = WY_QUERY_ID.find(url) == null
            )
            host == "music.163.com" || host.endsWith(".music.163.com") -> {
                val id = WY_QUERY_ID.find(url)?.groupValues?.get(1)
                    ?: WY_PATH_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.WY,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            host == "y.qq.com" || host.endsWith(".y.qq.com") -> {
                val id = TX_PATH_ID.find(url)?.groupValues?.get(1)
                    ?: TX_QUERY_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.TX,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            host == "kuwo.cn" || host.endsWith(".kuwo.cn") -> {
                val id = KW_PATH_ID.find(url)?.groupValues?.get(1)
                    ?: KW_QUERY_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.KW,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            host == "kugou.com" || host.endsWith(".kugou.com") -> {
                val id = KG_SPECIAL_ID.find(url)?.groupValues?.get(1)
                    ?: KG_QUERY_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.KG,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            host == "music.migu.cn" || host.endsWith(".migu.cn") -> {
                val id = MG_PATH_ID.find(url)?.groupValues?.get(1)
                    ?: MG_QUERY_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.MG,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            host.endsWith("qishui.com") || host.endsWith("douyin.com") -> {
                val id = QS_QUERY_ID.find(url)?.groupValues?.get(1)
                    ?: QS_PATH_ID.find(url)?.groupValues?.get(1)
                ExternalPlaylistLink(
                    platform = MusicPlatform.QS,
                    listId = id,
                    extractedUrl = url,
                    needsRedirectResolve = id == null
                )
            }
            else -> {
                if (manualPlatform != null) {
                    val genericId = WY_QUERY_ID.find(url)?.groupValues?.get(1)
                    ExternalPlaylistLink(
                        platform = manualPlatform,
                        listId = genericId,
                        extractedUrl = url,
                        needsRedirectResolve = genericId == null
                    )
                } else {
                    null
                }
            }
        }
    }

    private fun extractHost(authority: String): String {
        if (authority.startsWith("[")) {
            return authority.substringAfter("[").substringBefore("]")
        }
        return authority.substringBefore(':')
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val nums = IntArray(4)
        for (i in 0 until 4) {
            val v = parts[i].toIntOrNull() ?: return null
            if (v !in 0..255) return null
            nums[i] = v
        }
        return nums
    }
}
