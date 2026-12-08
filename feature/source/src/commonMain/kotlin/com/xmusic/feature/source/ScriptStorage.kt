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
}
