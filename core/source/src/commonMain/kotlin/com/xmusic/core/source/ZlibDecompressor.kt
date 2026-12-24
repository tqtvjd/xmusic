package com.xmusic.core.source

/**
 * 跨平台 Zlib 解压契约（供 KRC 等压缩歌词格式使用，内置最大输出上限防 Zip Bomb OOM）。
 * 解压失败或超出 [maxOutputBytes] 时返回 `null`。
 */
internal expect fun inflateZlib(
    compressed: ByteArray,
    maxOutputBytes: Int = 2 * 1024 * 1024
): ByteArray?
