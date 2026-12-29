package com.xmusic.core.source.comment

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 评论模块纯 Kotlin 跨平台工具集：RFC 1321 MD5、时间戳格式化与各平台表情/艾特清洗。
 * 严禁引入 java.* / android.* 依赖以保持 commonMain 跨平台洁癖。
 */
@OptIn(ExperimentalTime::class)
internal object CommentFormatUtils {

    private val TX_EMOJI_REGEX = Regex("""\[em](e\d+)\[/em]""")
    private val WY_EMOJI_REGEX = Regex("""\[([^\[\]]{1,8})]""")
    private val KG_AT_REGEX = Regex("""\[at=(\d+)]""")
    private val NUMERIC_ID_REGEX = Regex("""^\d+$""")

    private val WY_EMOJI_MAP = mapOf(
        "大笑" to "😃", "可爱" to "😊", "憨笑" to "☺️", "色" to "😍", "亲亲" to "😙",
        "惊恐" to "😱", "流泪" to "😭", "亲" to "😚", "呆" to "😳", "哀伤" to "😔",
        "呲牙" to "😁", "吐舌" to "😝", "撇嘴" to "😒", "怒" to "😡", "奸笑" to "😏",
        "汗" to "😓", "痛苦" to "😖", "惶恐" to "😰", "生病" to "😨", "口罩" to "😷",
        "大哭" to "😂", "晕" to "😵", "发怒" to "👿", "开心" to "😄", "鬼脸" to "😜",
        "皱眉" to "😞", "流感" to "😢", "爱心" to "❤️", "心碎" to "💔", "钟情" to "💘",
        "星星" to "⭐️", "生气" to "💢", "便便" to "💩", "强" to "👍", "弱" to "👎",
        "拜" to "🙏", "牵手" to "👫", "跳舞" to "👯‍♀️", "禁止" to "🙅‍♀️", "这边" to "💁‍♀️",
        "爱意" to "💏", "示爱" to "👩‍❤️‍👨", "嘴唇" to "👄", "狗" to "🐶", "猫" to "🐱",
        "猪" to "🐷", "兔子" to "🐰", "小鸡" to "🐤", "公鸡" to "🐔", "幽灵" to "👻",
        "圣诞" to "🎅", "外星" to "👽", "钻石" to "💎", "礼物" to "🎁", "男孩" to "👦",
        "女孩" to "👧", "蛋糕" to "🎂", "18" to "🔞", "圈" to "⭕", "叉" to "❌"
    )

    private val TX_EMOJI_MAP = mapOf(
        "e400846" to "😘", "e400874" to "😴", "e400825" to "😃", "e400847" to "😙",
        "e400835" to "😍", "e400873" to "😳", "e400836" to "😎", "e400867" to "😭",
        "e400832" to "😊", "e400837" to "😏", "e400875" to "😫", "e400831" to "😉",
        "e400855" to "😡", "e400823" to "😄", "e400862" to "😨", "e400844" to "😖",
        "e400841" to "😓", "e400830" to "😈", "e400828" to "😆", "e400833" to "😋",
        "e400822" to "😀", "e400843" to "😕", "e400829" to "😇", "e400824" to "😂",
        "e400834" to "😌", "e400877" to "😷", "e400132" to "🍉", "e400181" to "🍺",
        "e401067" to "☕️", "e400186" to "🥧", "e400343" to "🐷", "e400116" to "🌹",
        "e400126" to "🍃", "e400613" to "💋", "e401236" to "❤️", "e400622" to "💔",
        "e400637" to "💣", "e400643" to "💩", "e400773" to "🔪", "e400102" to "🌛",
        "e401328" to "🌞", "e400420" to "👏", "e400914" to "🙌", "e400408" to "👍",
        "e400414" to "👎", "e401121" to "✋", "e400396" to "👋", "e400384" to "👉",
        "e401115" to "✊", "e400402" to "👌", "e400905" to "🙈", "e400906" to "🙉",
        "e400907" to "🙊", "e400562" to "👻", "e400932" to "🙏", "e400644" to "💪",
        "e400611" to "💉", "e400185" to "🎁", "e400655" to "💰", "e400325" to "🐥",
        "e400612" to "💊", "e400198" to "🎉", "e401685" to "⚡️", "e400631" to "💝",
        "e400768" to "🔥", "e400432" to "👑"
    )

    private val MD5_SHIFTS = intArrayOf(
        7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22, 7, 12, 17, 22,
        5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20, 5, 9, 14, 20,
        4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23, 4, 11, 16, 23,
        6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21, 6, 10, 15, 21
    )

    private val MD5_K = IntArray(64) { i ->
        ((kotlin.math.abs(kotlin.math.sin((i + 1).toDouble())) * 4294967296.0).toLong() and 0xFFFFFFFFL).toInt()
    }

    fun isDigits(value: String?): Boolean =
        !value.isNullOrBlank() && NUMERIC_ID_REGEX.matches(value.trim())

    fun normalizeImageUrl(url: String?): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalized = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
            trimmed.startsWith("https://", ignoreCase = true) -> "https://${trimmed.substring(8)}"
            else -> return null
        }
        return normalized.takeIf { it.length > "https://".length }
    }

    /**
     * 纯 Kotlin URL 百分号解码（兼容酷我 `mpic` 图片 URL），动态扩容缓冲防多字节 UTF-8 越界。
     */
    fun decodeUrlComponent(raw: String): String {
        if (!raw.contains('%')) return raw
        var buf = ByteArray((raw.length * 2).coerceAtLeast(16))
        var outIdx = 0

        fun appendBytes(src: ByteArray) {
            val needed = outIdx + src.size
            if (needed > buf.size) {
                var newSize = buf.size
                while (newSize < needed) newSize *= 2
                buf = buf.copyOf(newSize)
            }
            src.copyInto(buf, destinationOffset = outIdx)
            outIdx += src.size
        }

        var i = 0
        var plainStart = 0
        while (i < raw.length) {
            if (raw[i] == '%' && i + 2 < raw.length) {
                val hi = raw[i + 1].digitToIntOrNull(16)
                val lo = raw[i + 2].digitToIntOrNull(16)
                if (hi != null && lo != null) {
                    if (plainStart < i) {
                        appendBytes(raw.substring(plainStart, i).encodeToByteArray())
                    }
                    if (outIdx + 1 > buf.size) {
                        buf = buf.copyOf(buf.size * 2)
                    }
                    buf[outIdx++] = ((hi shl 4) or lo).toByte()
                    i += 3
                    plainStart = i
                    continue
                }
            }
            i++
        }
        if (plainStart < raw.length) {
            appendBytes(raw.substring(plainStart).encodeToByteArray())
        }
        return buf.decodeToString(0, outIdx)
    }

    fun replaceWyEmojis(text: String): String {
        if (!text.contains('[')) return text
        return WY_EMOJI_REGEX.replace(text) { match ->
            WY_EMOJI_MAP[match.groupValues[1]] ?: match.value
        }
    }

    fun replaceTxEmojis(text: String): String {
        val normalized = text.replace("\\n", "\n")
        if (!normalized.contains("[em]")) return normalized
        return TX_EMOJI_REGEX.replace(normalized) { match ->
            TX_EMOJI_MAP[match.groupValues[1]].orEmpty()
        }
    }

    fun replaceKgAtMentions(text: String, atMap: Map<String, String>): String {
        if (atMap.isEmpty() || !text.contains("[at=")) return text
        return KG_AT_REGEX.replace(text) { match ->
            val name = atMap[match.groupValues[1]]
            if (name != null) "@$name " else match.value
        }
    }

    /**
     * 按 UTC+8（北京时间）格式化毫秒时间戳：
     * - 1 分钟内 -> 「刚刚」
     * - 1 小时内 -> 「N分钟前」
     * - 当天 1 小时以上 -> 「N小时前」
     * - 昨天 -> 「昨天」
     * - 当年其他日期 -> 「MM-dd」
     * - 跨年 -> 「yyyy-MM-dd」
     */
    fun formatCommentEpochMs(
        epochMs: Long,
        nowEpochMs: Long = Clock.System.now().toEpochMilliseconds()
    ): String {
        if (epochMs <= 0L) return ""
        val diffMs = nowEpochMs - epochMs
        if (diffMs in -60_000L until 60_000L) return "刚刚"
        if (diffMs in 60_000L until 3_600_000L) return "${diffMs / 60_000L}分钟前"

        val targetDay = ((epochMs / 1000L) + 8L * 3600L).floorDiv(86_400L)
        val nowDay = ((nowEpochMs / 1000L) + 8L * 3600L).floorDiv(86_400L)
        if (targetDay == nowDay && diffMs >= 3_600_000L) {
            return "${diffMs / 3_600_000L}小时前"
        }
        if (nowDay - targetDay == 1L) return "昨天"

        val (year, month, day) = daysToCivilYmd(targetDay)
        val (nowYear, _, _) = daysToCivilYmd(nowDay)
        val mStr = if (month < 10) "0$month" else month.toString()
        val dStr = if (day < 10) "0$day" else day.toString()
        return if (year == nowYear) "$mStr-$dStr" else "$year-$mStr-$dStr"
    }

    /**
     * 解析 `yyyy-MM-dd HH:mm:ss` 或 `yyyy-MM-dd`（UTC+8）并应用相对时间/当年月日格式化。
     */
    fun formatCommentDateString(
        raw: String?,
        nowEpochMs: Long = Clock.System.now().toEpochMilliseconds()
    ): String {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        if (text.length < 10 || text[4] != '-' || text[7] != '-') return text.take(10)
        val year = text.substring(0, 4).toIntOrNull() ?: return text.take(10)
        val month = text.substring(5, 7).toIntOrNull()?.takeIf { it in 1..12 } ?: return text.take(10)
        val day = text.substring(8, 10).toIntOrNull()?.takeIf { it in 1..31 } ?: return text.take(10)
        val targetDay = civilYmdToDays(year, month, day)
        if (daysToCivilYmd(targetDay) != Triple(year, month, day)) return text.take(10)

        if (text.length >= 19 && (text[10] == ' ' || text[10] == 'T') && text[13] == ':' && text[16] == ':') {
            val hh = text.substring(11, 13).toIntOrNull()?.takeIf { it in 0..23 }
            val mm = text.substring(14, 16).toIntOrNull()?.takeIf { it in 0..59 }
            val ss = text.substring(17, 19).toIntOrNull()?.takeIf { it in 0..59 }
            if (hh != null && mm != null && ss != null) {
                val epochMs = (targetDay * 86_400L + hh * 3600L + mm * 60L + ss - 8L * 3600L) * 1000L
                return formatCommentEpochMs(epochMs, nowEpochMs)
            }
        }

        val nowDay = ((nowEpochMs / 1000L) + 8L * 3600L).floorDiv(86_400L)
        if (nowDay - targetDay == 1L) return "昨天"
        val (nowYear, _, _) = daysToCivilYmd(nowDay)
        val mStr = if (month < 10) "0$month" else month.toString()
        val dStr = if (day < 10) "0$day" else day.toString()
        return if (year == nowYear) "$mStr-$dStr" else "$year-$mStr-$dStr"
    }

    private fun daysToCivilYmd(daysSinceEpoch: Long): Triple<Int, Int, Int> {
        val z = daysSinceEpoch + 719_468L
        val era = (if (z >= 0) z else z - 146_096L) / 146_097L
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146_096L) / 365L
        val y = yoe + era * 400L
        val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
        val mp = (5L * doy + 2L) / 153L
        val day = (doy - (153L * mp + 2L) / 5L + 1L).toInt()
        val month = (mp + (if (mp < 10L) 3L else -9L)).toInt()
        val year = (y + (if (month <= 2) 1L else 0L)).toInt()
        return Triple(year, month, day)
    }

    private fun civilYmdToDays(year: Int, month: Int, day: Int): Long {
        val y = if (month <= 2) year - 1L else year.toLong()
        val era = (if (y >= 0L) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val doy = (153L * (month + (if (month > 2) -3L else 9L)) + 2L) / 5L + day - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146_097L + doe - 719_468L
    }

    /**
     * 纯 Kotlin RFC 1321 MD5 摘要（返回 32 位小写十六进制字符串）。
     */
    fun md5Hex(input: String): String {
        val message = input.encodeToByteArray()
        val msgLenBytes = message.size
        val numBlocks = ((msgLenBytes + 8) ushr 6) + 1
        val totalLen = numBlocks shl 6
        val padded = ByteArray(totalLen)
        message.copyInto(padded)
        padded[msgLenBytes] = 0x80.toByte()
        val bitLen = msgLenBytes.toLong() shl 3
        for (i in 0 until 8) {
            padded[totalLen - 8 + i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }

        var a0 = 0x67452301
        var b0 = 0xEFCDAB89.toInt()
        var c0 = 0x98BADCFE.toInt()
        var d0 = 0x10325476

        val m = IntArray(16)
        for (block in 0 until numBlocks) {
            val base = block shl 6
            for (j in 0 until 16) {
                val idx = base + (j shl 2)
                m[j] = (padded[idx].toInt() and 0xFF) or
                    ((padded[idx + 1].toInt() and 0xFF) shl 8) or
                    ((padded[idx + 2].toInt() and 0xFF) shl 16) or
                    ((padded[idx + 3].toInt() and 0xFF) shl 24)
            }
            var a = a0
            var b = b0
            var c = c0
            var d = d0
            for (i in 0 until 64) {
                val f: Int
                val g: Int
                when (i) {
                    in 0..15 -> {
                        f = (b and c) or (b.inv() and d)
                        g = i
                    }
                    in 16..31 -> {
                        f = (d and b) or (d.inv() and c)
                        g = (5 * i + 1) and 15
                    }
                    in 32..47 -> {
                        f = b xor c xor d
                        g = (3 * i + 5) and 15
                    }
                    else -> {
                        f = c xor (b or d.inv())
                        g = (7 * i) and 15
                    }
                }
                val temp = d
                d = c
                c = b
                val sum = a + f + MD5_K[i] + m[g]
                val s = MD5_SHIFTS[i]
                b += (sum shl s) or (sum ushr (32 - s))
                a = temp
            }
            a0 += a
            b0 += b
            c0 += c
            d0 += d
        }

        return buildString(32) {
            appendLittleEndianHex(a0)
            appendLittleEndianHex(b0)
            appendLittleEndianHex(c0)
            appendLittleEndianHex(d0)
        }
    }

    private fun StringBuilder.appendLittleEndianHex(value: Int) {
        val hexChars = "0123456789abcdef"
        for (i in 0 until 4) {
            val b = (value ushr (i * 8)) and 0xFF
            append(hexChars[b ushr 4])
            append(hexChars[b and 0x0F])
        }
    }
}
