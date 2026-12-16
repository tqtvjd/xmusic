package com.xmusic.app.sync

/** 导入原始文件最大字节数（16 MB）。 */
internal const val MAX_IMPORT_RAW_BYTES: Int = 16 * 1024 * 1024

/** Gzip 解压后最大字节数（32 MB，防止压缩炸弹）。 */
internal const val MAX_IMPORT_DECOMPRESSED_BYTES: Int = 32 * 1024 * 1024

/** 按 Gzip 魔数（1F 8B）判断字节数组是否为 Gzip 压缩数据。 */
internal fun isGzipBytes(data: ByteArray): Boolean {
    return data.size >= 2 && data[0] == 0x1F.toByte() && data[1] == 0x8B.toByte()
}

/** 将字节数组压缩为 Gzip 格式（用于生成 .lxmc 文件）。 */
internal expect fun gzipCompress(data: ByteArray): ByteArray

/** 将 Gzip 字节数组安全解压，超过 [maxBytes] 或格式损坏时返回 null。 */
internal expect fun gzipDecompress(data: ByteArray, maxBytes: Int = MAX_IMPORT_DECOMPRESSED_BYTES): ByteArray?
