package com.xmusic.feature.source

import com.xmusic.core.model.ScriptMeta

/**
 * 跨平台自定义音源脚本持久化接口。
 */
interface ScriptStorage {
    suspend fun loadAll(): List<ScriptMeta>
    suspend fun save(meta: ScriptMeta)
    suspend fun delete(scriptId: String)
    suspend fun getActiveScriptId(): String?
    suspend fun setActiveScriptId(scriptId: String?)

    /** 一次更新恢复后的脚本集合及启用项，失败时保留此前版本。 */
    suspend fun applyRestoredScripts(scripts: List<ScriptMeta>, activeScriptId: String?, overwrite: Boolean): Boolean
}

fun restoredScripts(local: List<ScriptMeta>, remote: List<ScriptMeta>, overwrite: Boolean): List<ScriptMeta> =
    if (overwrite) remote else (local + remote).distinctBy { it.id }

fun restoredActiveId(
    scripts: List<ScriptMeta>,
    localId: String?,
    remoteId: String?,
    overwrite: Boolean
): String? =
    (if (overwrite) listOf(remoteId, localId) else listOf(localId, remoteId))
        .firstOrNull { id -> scripts.any { it.id == id } }
