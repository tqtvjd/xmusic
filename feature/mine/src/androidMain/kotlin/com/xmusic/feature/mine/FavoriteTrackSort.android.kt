package com.xmusic.feature.mine

import android.icu.text.CollationKey as IcuCollationKey
import android.icu.text.Collator as IcuCollator
import android.icu.text.RuleBasedCollator as IcuRuleBasedCollator
import java.math.BigInteger
import java.text.CollationKey as JavaCollationKey
import java.text.Collator as JavaCollator
import java.util.Locale

private class AndroidFavoriteTextSortKey private constructor(
    private val icuKey: IcuCollationKey?,
    private val fallbackTokens: List<NaturalSortToken>?
) : FavoriteTextSortKey {

    override fun compareTo(other: FavoriteTextSortKey): Int {
        val otherAndroid = other as AndroidFavoriteTextSortKey
        val leftIcu = icuKey
        val rightIcu = otherAndroid.icuKey
        if (leftIcu != null && rightIcu != null) {
            return leftIcu.compareTo(rightIcu)
        }
        val leftTokens = fallbackTokens.orEmpty()
        val rightTokens = otherAndroid.fallbackTokens.orEmpty()
        val minSize = minOf(leftTokens.size, rightTokens.size)
        for (i in 0 until minSize) {
            val cmp = leftTokens[i].compareTo(rightTokens[i])
            if (cmp != 0) return cmp
        }
        return leftTokens.size.compareTo(rightTokens.size)
    }

    companion object {
        fun fromIcu(key: IcuCollationKey): FavoriteTextSortKey =
            AndroidFavoriteTextSortKey(icuKey = key, fallbackTokens = null)

        fun fromFallback(tokens: List<NaturalSortToken>): FavoriteTextSortKey =
            AndroidFavoriteTextSortKey(icuKey = null, fallbackTokens = tokens)
    }
}

internal sealed class NaturalSortToken : Comparable<NaturalSortToken> {
    data class Number(val value: BigInteger, val rawLength: Int) : NaturalSortToken()
    data class Text(val key: JavaCollationKey) : NaturalSortToken()

    override fun compareTo(other: NaturalSortToken): Int = when {
        this is Number && other is Number -> {
            val cmp = value.compareTo(other.value)
            if (cmp != 0) cmp else rawLength.compareTo(other.rawLength)
        }
        this is Text && other is Text -> key.compareTo(other.key)
        this is Number -> -1
        else -> 1
    }
}

private fun tokenizeForNaturalSort(text: String, collator: JavaCollator): List<NaturalSortToken> {
    if (text.isEmpty()) return emptyList()
    val tokens = mutableListOf<NaturalSortToken>()
    var i = 0
    val len = text.length
    while (i < len) {
        val isDigit = text[i] in '0'..'9'
        val start = i
        i++
        while (i < len && (text[i] in '0'..'9') == isDigit) {
            i++
        }
        val part = text.substring(start, i)
        if (isDigit) {
            tokens.add(NaturalSortToken.Number(BigInteger(part), part.length))
        } else {
            tokens.add(NaturalSortToken.Text(collator.getCollationKey(part)))
        }
    }
    return tokens
}

internal actual fun createFavoriteTextSortKeyFactory(): (String) -> FavoriteTextSortKey {
    val icuCollator = runCatching {
        val collator = IcuCollator.getInstance(Locale.forLanguageTag("zh-Hans-CN"))
        collator.strength = IcuCollator.PRIMARY
        if (collator is IcuRuleBasedCollator) {
            collator.setNumericCollation(true)
        }
        // 在纯 JVM 单测中触发一次真实调用，若为未 mock 的 Android stub 则立即回退至 JVM Collator。
        collator.getCollationKey("a")
        collator
    }.getOrNull()

    if (icuCollator != null) {
        return { text -> AndroidFavoriteTextSortKey.fromIcu(icuCollator.getCollationKey(text)) }
    }

    val javaCollator = JavaCollator.getInstance(Locale.CHINA).apply {
        strength = JavaCollator.PRIMARY
    }
    return { text ->
        AndroidFavoriteTextSortKey.fromFallback(tokenizeForNaturalSort(text, javaCollator))
    }
}
