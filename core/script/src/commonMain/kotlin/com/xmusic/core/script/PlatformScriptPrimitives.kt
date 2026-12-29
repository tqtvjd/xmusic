package com.xmusic.core.script

/**
 * 平台相关的脚本加解密与 Zlib 压缩原语（KMP expect/actual 隔离）。
 */
internal expect object PlatformScriptPrimitives {
    fun randomBytes(size: Int): ByteArray
    fun aesEncrypt(data: ByteArray, mode: String, key: ByteArray, iv: ByteArray): ByteArray
    fun rsaEncrypt(data: ByteArray, publicKeyPem: String): ByteArray
    fun zlibDeflate(data: ByteArray): ByteArray
    fun zlibInflate(data: ByteArray, maxOutputBytes: Int = SCRIPT_MAX_ZLIB_OUTPUT_BYTES): ByteArray
}

internal const val SCRIPT_MAX_RANDOM_BYTES = 65_536
internal const val SCRIPT_MAX_CRYPTO_INPUT_BYTES = 2 * 1024 * 1024
internal const val SCRIPT_MAX_ZLIB_INPUT_BYTES = 2 * 1024 * 1024
internal const val SCRIPT_MAX_ZLIB_OUTPUT_BYTES = 8 * 1024 * 1024

internal class UnsupportedAesModeException(mode: String) : IllegalArgumentException("不支持的 AES 模式: $mode")
