package com.xmusic.core.script

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

internal actual object PlatformScriptPrimitives {

    private val secureRandom = SecureRandom()

    private val PKCS1_RSA_OID_PREFIX = byteArrayOf(
        0x30, 0x0d,
        0x06, 0x09, 0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x01,
        0x05, 0x00
    )

    actual fun randomBytes(size: Int): ByteArray {
        val len = size.coerceIn(0, SCRIPT_MAX_RANDOM_BYTES)
        if (len == 0) return ByteArray(0)
        return ByteArray(len).also { secureRandom.nextBytes(it) }
    }

    actual fun aesEncrypt(
        data: ByteArray,
        mode: String,
        key: ByteArray,
        iv: ByteArray
    ): ByteArray {
        require(data.size <= SCRIPT_MAX_CRYPTO_INPUT_BYTES) {
            "AES 输入数据超过上限 ($SCRIPT_MAX_CRYPTO_INPUT_BYTES 字节)"
        }
        val normalized = mode.trim().lowercase()
        val (transformation, expectedKeySizes, needsIv) = when (normalized) {
            "aes-128-cbc" -> Triple("AES/CBC/PKCS5Padding", setOf(16), true)
            "aes-192-cbc" -> Triple("AES/CBC/PKCS5Padding", setOf(24), true)
            "aes-256-cbc" -> Triple("AES/CBC/PKCS5Padding", setOf(32), true)
            "cbc" -> Triple("AES/CBC/PKCS5Padding", setOf(16, 24, 32), true)
            "aes-128-ecb" -> Triple("AES/ECB/PKCS5Padding", setOf(16), false)
            "aes-192-ecb" -> Triple("AES/ECB/PKCS5Padding", setOf(24), false)
            "aes-256-ecb" -> Triple("AES/ECB/PKCS5Padding", setOf(32), false)
            "ecb" -> Triple("AES/ECB/PKCS5Padding", setOf(16, 24, 32), false)
            else -> throw UnsupportedAesModeException(mode)
        }
        require(key.size in expectedKeySizes) {
            "AES 密钥长度无效: ${key.size} 字节，期望 ${expectedKeySizes.joinToString("/")} 字节"
        }
        val keySpec = SecretKeySpec(key, "AES")
        val cipher = Cipher.getInstance(transformation)
        if (needsIv) {
            require(iv.size == 16) { "AES CBC 向量 IV 长度必须为 16 字节，实际为 ${iv.size} 字节" }
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, IvParameterSpec(iv))
        } else {
            cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        }
        return cipher.doFinal(data)
    }

    actual fun rsaEncrypt(data: ByteArray, publicKeyPem: String): ByteArray {
        require(data.size <= SCRIPT_MAX_CRYPTO_INPUT_BYTES) {
            "RSA 输入数据超过上限 ($SCRIPT_MAX_CRYPTO_INPUT_BYTES 字节)"
        }
        val publicKey = parseRsaPublicKey(publicKeyPem)
        val modulusBytes = (publicKey.modulus.bitLength() + 7) / 8
        require(modulusBytes > 0) { "无效的 RSA 公钥模长" }
        require(data.size <= modulusBytes) {
            "RSA 明文长度(${data.size})超过密钥模长($modulusBytes)"
        }
        val padded = ByteArray(modulusBytes)
        data.copyInto(padded, destinationOffset = modulusBytes - data.size)
        val cipher = Cipher.getInstance("RSA/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(padded)
        return when {
            encrypted.size == modulusBytes -> encrypted
            encrypted.size < modulusBytes -> {
                val out = ByteArray(modulusBytes)
                encrypted.copyInto(out, destinationOffset = modulusBytes - encrypted.size)
                out
            }
            encrypted.size == modulusBytes + 1 && encrypted[0] == 0.toByte() -> {
                encrypted.copyOfRange(1, encrypted.size)
            }
            else -> encrypted.copyOfRange(encrypted.size - modulusBytes, encrypted.size)
        }
    }

    actual fun zlibDeflate(data: ByteArray): ByteArray {
        require(data.size <= SCRIPT_MAX_ZLIB_INPUT_BYTES) {
            "zlib 压缩输入超过上限 ($SCRIPT_MAX_ZLIB_INPUT_BYTES 字节)"
        }
        val deflater = Deflater()
        return try {
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream(data.size.coerceAtLeast(64))
            val buffer = ByteArray(8192)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else if (deflater.needsInput()) {
                    break
                }
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    actual fun zlibInflate(data: ByteArray, maxOutputBytes: Int): ByteArray {
        require(data.size <= SCRIPT_MAX_ZLIB_INPUT_BYTES) {
            "zlib 解压输入超过上限 ($SCRIPT_MAX_ZLIB_INPUT_BYTES 字节)"
        }
        val limit = maxOutputBytes.coerceAtLeast(1)
        val inflater = Inflater()
        return try {
            inflater.setInput(data)
            val out = ByteArrayOutputStream(minOf(limit, (data.size * 2).coerceAtLeast(64)))
            val buffer = ByteArray(8192)
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    total += count
                    require(total <= limit) {
                        "zlib 解压结果超过允许上限 ($limit 字节)"
                    }
                    out.write(buffer, 0, count)
                } else {
                    if (inflater.finished()) break
                    if (inflater.needsDictionary() || inflater.needsInput()) {
                        throw IllegalArgumentException("无效或截断的 zlib 压缩数据")
                    }
                }
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun parseRsaPublicKey(pem: String): RSAPublicKey {
        val trimmed = pem.trim()
        require(trimmed.isNotEmpty()) { "RSA 公钥不能为空" }
        val isPkcs1 = trimmed.contains("BEGIN RSA PUBLIC KEY")
        val base64Body = trimmed
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("-----BEGIN RSA PUBLIC KEY-----", "")
            .replace("-----END RSA PUBLIC KEY-----", "")
            .replace(Regex("\\s+"), "")
        require(base64Body.isNotEmpty()) { "RSA 公钥格式无效" }
        @OptIn(ExperimentalEncodingApi::class)
        val rawDer = Base64.decode(base64Body)
        val x509Der = if (isPkcs1) wrapPkcs1ToX509(rawDer) else rawDer
        val keySpec = X509EncodedKeySpec(x509Der)
        val key = KeyFactory.getInstance("RSA").generatePublic(keySpec)
        return key as? RSAPublicKey
            ?: throw IllegalArgumentException("提供的密钥不是有效的 RSA 公钥")
    }

    private fun wrapPkcs1ToX509(pkcs1Der: ByteArray): ByteArray {
        val bitStringContent = ByteArray(1 + pkcs1Der.size)
        bitStringContent[0] = 0x00
        pkcs1Der.copyInto(bitStringContent, destinationOffset = 1)
        val bitString = encodeDerTlv(0x03, bitStringContent)
        val seqBody = ByteArray(PKCS1_RSA_OID_PREFIX.size + bitString.size)
        PKCS1_RSA_OID_PREFIX.copyInto(seqBody, destinationOffset = 0)
        bitString.copyInto(seqBody, destinationOffset = PKCS1_RSA_OID_PREFIX.size)
        return encodeDerTlv(0x30, seqBody)
    }

    private fun encodeDerTlv(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = encodeDerLength(content.size)
        val out = ByteArray(1 + lenBytes.size + content.size)
        out[0] = tag.toByte()
        lenBytes.copyInto(out, destinationOffset = 1)
        content.copyInto(out, destinationOffset = 1 + lenBytes.size)
        return out
    }

    private fun encodeDerLength(length: Int): ByteArray {
        if (length < 0x80) return byteArrayOf(length.toByte())
        val tmp = ByteArray(4)
        var n = length
        var idx = 4
        while (n > 0) {
            idx--
            tmp[idx] = (n and 0xff).toByte()
            n = n ushr 8
        }
        val numBytes = 4 - idx
        val out = ByteArray(1 + numBytes)
        out[0] = (0x80 or numBytes).toByte()
        tmp.copyInto(out, destinationOffset = 1, startIndex = idx, endIndex = 4)
        return out
    }
}
