package com.xmusic.feature.source

import com.xmusic.core.model.ScriptMeta
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptStorageRestoreTest {
    @Test
    fun `合并脚本保留同标识本地版本与本地启用项`() = runTest {
        val storage = InMemoryScriptStorage()
        val local = ScriptMeta("local", "本地", rawScript = "// 本地脚本")
        val remote = ScriptMeta("remote", "云端", rawScript = "// 云端脚本")
        storage.save(local)
        storage.setActiveScriptId(local.id)
        val backup = listOf(local.copy(rawScript = "// 同标识旧版本"), remote)

        assertTrue(storage.applyRestoredScripts(backup, activeScriptId = remote.id, overwrite = false))
        assertTrue(storage.applyRestoredScripts(backup, activeScriptId = remote.id, overwrite = false))
        assertEquals(listOf(local, remote), storage.loadAll())
        assertEquals(local.id, storage.getActiveScriptId())
    }

    @Test
    fun `空脚本段覆盖时保留本地脚本与启用项`() = runTest {
        val storage = InMemoryScriptStorage()
        val local = ScriptMeta("local", "本地", rawScript = "// 本地脚本")
        storage.save(local)
        storage.setActiveScriptId(local.id)

        assertTrue(storage.applyRestoredScripts(emptyList(), activeScriptId = null, overwrite = true))
        assertEquals(listOf(local), storage.loadAll())
        assertEquals(local.id, storage.getActiveScriptId())
    }
}
