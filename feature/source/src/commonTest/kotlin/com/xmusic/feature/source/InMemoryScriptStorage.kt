package com.xmusic.feature.source

import com.xmusic.core.model.ScriptMeta

/**
 * 内存脚本存储测试桩，仅用于单元测试。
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
