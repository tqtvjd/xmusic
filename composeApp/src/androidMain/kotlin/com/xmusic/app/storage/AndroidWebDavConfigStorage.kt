package com.xmusic.app.storage

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.WebDavConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 原子加密文件保存能独立读取的配置。系统备份只带走去除凭据后的连接信息，
 * 在新设备上可保留服务器地址、目录及时间，再重新输入凭据。
 */
internal class AndroidWebDavConfigStorage(
    context: Context,
    private val prefs: SharedPreferences,
    private val logger: AppLogger
) {
    private val protectedFile = AtomicFile(File(context.noBackupFilesDir, "xmusic-webdav-config"))
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(): StoredWebDavConfig = withContext(Dispatchers.IO) {
        mutex.withLock {
            val legacy = readFallback()
            val protectedExpected = prefs.getBoolean(KEY_PROTECTED_CREDENTIALS, false)
            if (protectedFile.baseFile.exists() || protectedExpected) {
                val protected = runCatching { readProtected() }.getOrNull()
                if (protected != null) {
                    if (legacy != protected.withoutCredentials() || protectedExpected != protected.hasCredentials()) {
                        if (!writeFallback(protected)) logger.w(TAG, "WebDAV 旧配置清理失败，下次打开时重试")
                    }
                    return@withLock StoredWebDavConfig(protected)
                }
            }
            if (!protectedExpected && legacy.hasCredentials() && persist(legacy, recoverCredentials = false)) {
                return@withLock StoredWebDavConfig(legacy)
            }
            StoredWebDavConfig(legacy.withoutCredentials(), credentialsUnavailable = protectedExpected || legacy.hasCredentials())
        }
    }

    suspend fun save(config: WebDavConfig, recoverCredentials: Boolean): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            ensureActive()
            persist(config, recoverCredentials)
        }
    }

    private fun persist(config: WebDavConfig, recoverCredentials: Boolean): Boolean {
        return runCatching {
            if (config.hasCredentials() || protectedFile.baseFile.exists()) {
                val keyStore = openKeyStore()
                val key = keyStore.getKey(KEY_ALIAS, null) as? SecretKey ?: createKey()
                val encrypted = try {
                    encrypt(config, key)
                } catch (error: KeyPermanentlyInvalidatedException) {
                    if (!recoverCredentials) throw error
                    keyStore.deleteEntry(KEY_ALIAS)
                    encrypt(config, createKey())
                }
                writeProtected(encrypted)
                check(readProtected() == config)
            }
            writeFallback(config)
        }.getOrElse {
            logger.w(TAG, "WebDAV 加密配置无法保存")
            false
        }
    }

    private fun readFallback(): WebDavConfig = runCatching {
        prefs.getString(KEY_CONFIG, null)?.let { json.decodeFromString<WebDavConfig>(it) }
    }.getOrNull() ?: WebDavConfig()

    private fun writeFallback(config: WebDavConfig): Boolean =
        prefs.edit()
            .putString(KEY_CONFIG, json.encodeToString(config.withoutCredentials()))
            .putBoolean(KEY_PROTECTED_CREDENTIALS, config.hasCredentials())
            .commit()

    private fun encrypt(config: WebDavConfig, key: SecretKey): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES)
        val ciphertext = cipher.doFinal(json.encodeToString(config).encodeToByteArray())
        return byteArrayOf(FORMAT_VERSION) + cipher.iv + ciphertext
    }

    private fun readProtected(): WebDavConfig {
        val raw = protectedFile.readFully()
        check(raw.size > 1 + IV_BYTES && raw[0] == FORMAT_VERSION)
        val key = openKeyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: error("WebDAV 密钥不可用")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 1, IV_BYTES))
        return json.decodeFromString(cipher.doFinal(raw, 1 + IV_BYTES, raw.size - 1 - IV_BYTES).decodeToString())
    }

    private fun writeProtected(payload: ByteArray) {
        val output = protectedFile.startWrite()
        try {
            output.write(payload)
            protectedFile.finishWrite(output)
        } catch (error: Exception) {
            protectedFile.failWrite(output)
            throw error
        }
    }

    private fun openKeyStore() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun createKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
        init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        generateKey()
    }

    private fun WebDavConfig.hasCredentials() = username.isNotEmpty() || password.isNotEmpty()

    private fun WebDavConfig.withoutCredentials() = copy(username = "", password = "")

    private companion object {
        const val TAG = "AndroidWebDavConfig"
        const val KEY_CONFIG = "webdav_config"
        const val KEY_PROTECTED_CREDENTIALS = "webdav_protected_credentials"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "xmusic.webdav.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val FORMAT_VERSION: Byte = 1
    }
}
