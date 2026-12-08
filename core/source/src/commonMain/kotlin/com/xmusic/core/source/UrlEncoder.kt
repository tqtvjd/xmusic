package com.xmusic.core.source

/**
 * 纯 Kotlin 实现的 UTF-8 URL 编码与常见 HTML 实体解码工具（避免引入 java.net）。
 */
internal object UrlEncoder {

    private const val HEX_CHARS = "0123456789ABCDEF"

    fun encodeUrlComponent(value: String): String {
        val bytes = value.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val code = byte.toInt() and 0xFF
            if (isUnreserved(code)) {
                sb.append(code.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[code ushr 4])
                sb.append(HEX_CHARS[code and 0x0F])
            }
        }
        return sb.toString()
    }

    fun decodeHtmlEntities(text: String): String {
        if (!text.contains('&')) return text
        return text
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
    }

    private fun isUnreserved(code: Int): Boolean {
        return (code in 'A'.code..'Z'.code) ||
            (code in 'a'.code..'z'.code) ||
            (code in '0'.code..'9'.code) ||
            code == '-'.code ||
            code == '_'.code ||
            code == '.'.code ||
            code == '~'.code
    }
}
