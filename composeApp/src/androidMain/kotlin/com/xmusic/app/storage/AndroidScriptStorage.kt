package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ScriptMeta
import com.xmusic.feature.source.ScriptStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private const val TAG = "AndroidScriptStorage"
private const val PREFS_NAME = "xmusic_prefs"
private const val KEY_ACTIVE_SCRIPT_ID = "active_script_id"

/**
 * Android 端基于应用私有目录与 SharedPreferences 的自定义音源脚本持久化实现。
 */
class AndroidScriptStorage(
    context: Context,
    private val logger: AppLogger = NoOpAppLogger
) : ScriptStorage {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scriptsFile = File(File(appContext.filesDir, "xmusic_scripts"), "scripts.json")
    private val mutex = Mutex()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun loadAll(): List<ScriptMeta> = mutex.withLock {
        withContext(Dispatchers.IO) {
            readScriptsLocked()
        }
    }

    override suspend fun save(meta: ScriptMeta) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val list = readScriptsLocked().toMutableList()
                val existingIndex = list.indexOfFirst { it.id == meta.id }
                if (existingIndex >= 0) {
                    list[existingIndex] = meta
                } else {
                    list.add(meta)
                }
                writeScriptsLocked(list)
            }
        }
    }

    override suspend fun delete(scriptId: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val filtered = readScriptsLocked().filterNot { it.id == scriptId }
                writeScriptsLocked(filtered)
                if (prefs.getString(KEY_ACTIVE_SCRIPT_ID, null) == scriptId) {
                    prefs.edit().remove(KEY_ACTIVE_SCRIPT_ID).apply()
                }
            }
        }
    }

    override suspend fun getActiveScriptId(): String? = withContext(Dispatchers.IO) {
        prefs.getString(KEY_ACTIVE_SCRIPT_ID, null)
    }

    override suspend fun setActiveScriptId(scriptId: String?) {
        withContext(Dispatchers.IO) {
            prefs.edit().apply {
                if (scriptId == null) remove(KEY_ACTIVE_SCRIPT_ID)
                else putString(KEY_ACTIVE_SCRIPT_ID, scriptId)
            }.apply()
        }
    }

    private fun readScriptsLocked(): List<ScriptMeta> {
        return try {
            if (!scriptsFile.exists()) return emptyList()
            val text = scriptsFile.readText(Charsets.UTF_8)
            if (text.isBlank()) return emptyList()
            json.decodeFromString<List<ScriptMeta>>(text)
        } catch (e: Exception) {
            logger.e(TAG, "读取已保存脚本失败", e)
            emptyList()
        }
    }

    private fun writeScriptsLocked(scripts: List<ScriptMeta>) {
        try {
            scriptsFile.parentFile?.mkdirs()
            scriptsFile.writeText(json.encodeToString(scripts), Charsets.UTF_8)
        } catch (e: Exception) {
            logger.e(TAG, "写入脚本缓存失败", e)
        }
    }
}
