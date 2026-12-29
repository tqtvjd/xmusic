package com.xmusic.core.designsystem.theme

internal data class SceneBounds(val left: Int, val top: Int, val width: Int, val height: Int)

/** 解码线程逐行查找非零 Alpha，保留双线性过滤边缘。面积节约不足一成时不复制。 */
internal inline fun opaqueBounds(width: Int, height: Int, read: (Int, IntArray) -> Unit): SceneBounds? {
    val row = IntArray(width)
    var left = width
    var right = -1
    var top = height
    var bottom = -1
    for (y in 0 until height) {
        read(y, row)
        val first = row.indexOfFirst { it ushr 24 != 0 }
        if (first < 0) continue
        left = minOf(left, first)
        right = maxOf(right, row.indexOfLast { it ushr 24 != 0 })
        top = minOf(top, y)
        bottom = y
        if (left == 0 && right == width - 1 && (bottom - top + 1) * 10 >= height * 9) return null
    }
    if (bottom < 0) return SceneBounds(0, 0, 1, 1)
    left = maxOf(left - 1, 0)
    top = maxOf(top - 1, 0)
    val w = minOf(right + 2, width) - left
    val h = minOf(bottom + 2, height) - top
    return if (w * h * 10 < width * height * 9) SceneBounds(left, top, w, h) else null
}
