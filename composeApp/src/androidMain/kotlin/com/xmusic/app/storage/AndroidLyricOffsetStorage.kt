package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.feature.player.LyricOffsetStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端歌词偏移本地持久化实现（SharedPreferences + JSON）。
 *
 * 键为「平台标识:曲目标识」，值为用户偏移毫秒数；数据损坏时回退空表。
 */
class AndroidLyricOffsetStorage(
    context: Context,
    private val logger: AppLogger
) : LyricOffsetStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    override fun load(): Map<String, Long> {
        val raw = prefs.getString(KEY_LYRIC_OFFSETS, null) ?: return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, Long>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取歌词偏移失败，回退空表: ${error.message}")
            emptyMap()
        }
    }

    override fun save(offsets: Map<String, Long>) {
        runCatching {
            prefs.edit()
                .putString(KEY_LYRIC_OFFSETS, json.encodeToString(offsets))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存歌词偏移失败", error)
        }
    }

    private companion object {
        const val TAG = "AndroidLyricOffset"
        const val PREFS_NAME = "xmusic_lyric_offsets"
        const val KEY_LYRIC_OFFSETS = "offsets"
    }
}
