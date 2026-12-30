package com.xmusic.app.local

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalTrackEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端本地音乐扫描配置与扫描索引持久化实现（SharedPreferences + JSON）。
 */
class AndroidLocalMusicStorage(
    context: Context,
    private val logger: AppLogger
) : LocalMusicStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun loadSettings(): LocalScanSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return LocalScanSettings()
        return runCatching {
            json.decodeFromString<LocalScanSettings>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取本地扫描配置失败，回退默认配置: ${error.message}")
            LocalScanSettings()
        }
    }

    override fun saveSettings(settings: LocalScanSettings) {
        runCatching {
            prefs.edit().putString(KEY_SETTINGS, json.encodeToString(settings)).apply()
        }.onFailure { error ->
            logger.e(TAG, "保存本地扫描配置失败", error)
        }
    }

    override fun loadCachedEntries(): List<LocalTrackEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<LocalTrackEntry>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取本地音乐缓存索引失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveCachedEntries(entries: List<LocalTrackEntry>) {
        runCatching {
            prefs.edit().putString(KEY_ENTRIES, json.encodeToString(entries)).apply()
        }.onFailure { error ->
            logger.e(TAG, "保存本地音乐缓存索引失败", error)
        }
    }

    override fun loadLastScanEpochMs(): Long = prefs.getLong(KEY_LAST_SCAN_MS, 0L)

    override fun saveLastScanEpochMs(epochMs: Long) {
        runCatching {
            prefs.edit().putLong(KEY_LAST_SCAN_MS, epochMs).apply()
        }.onFailure { error ->
            logger.e(TAG, "保存上次扫描时间失败", error)
        }
    }

    override fun loadPermissionAskedBefore(): Boolean =
        prefs.getBoolean(KEY_PERMISSION_ASKED, false)

    override fun savePermissionAskedBefore(asked: Boolean) {
        runCatching {
            prefs.edit().putBoolean(KEY_PERMISSION_ASKED, asked).apply()
        }.onFailure { error ->
            logger.e(TAG, "保存权限请求标记失败", error)
        }
    }

    private companion object {
        const val TAG = "AndroidLocalMusicStore"
        const val PREFS_NAME = "xmusic_local_music"
        const val KEY_SETTINGS = "scan_settings"
        const val KEY_ENTRIES = "cached_entries"
        const val KEY_LAST_SCAN_MS = "last_scan_epoch_ms"
        const val KEY_PERMISSION_ASKED = "permission_asked_before"
    }
}
