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

/**
 * 默认内存实现，供纯单元测试与无持久化平台使用。
 */
class InMemoryScriptStorage : ScriptStorage {
    private val scripts = linkedMapOf<String, ScriptMeta>()
    private var activeId: String? = null

    override suspend fun loadAll(): List<ScriptMeta> = scripts.values.toList()

    override suspend fun save(meta: ScriptMeta) {
        scripts[meta.id] = meta
    }

    override suspend fun delete(scriptId: String) {
        scripts.remove(scriptId)
        if (activeId == scriptId) {
            activeId = null
        }
    }

    override suspend fun getActiveScriptId(): String? = activeId

    override suspend fun setActiveScriptId(scriptId: String?) {
        activeId = scriptId
    }

    override suspend fun applyRestoredScripts(
        scripts: List<ScriptMeta>,
        activeScriptId: String?,
        overwrite: Boolean
    ): Boolean {
        if (scripts.isEmpty()) return true
        val restored = restoredScripts(this.scripts.values.toList(), scripts, overwrite)
        val active = restoredActiveId(restored, activeId, activeScriptId, overwrite)
        this.scripts.clear()
        restored.associateByTo(this.scripts) { it.id }
        activeId = active
        return true
    }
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
