package com.xmusic.app.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebDavRestoreTransactionTest {
    private val old = mapOf("display" to "原偏好", "snapshot" to "原队列", "restoreTime" to null)
    private val next = mapOf("display" to "云端偏好", "snapshot" to "云端队列", "restoreTime" to "2000")
    private val scripts = RestoreScriptFile("原脚本")
    private val newScripts = RestoreScriptFile("云端脚本")
    private val entry = RestoreJournalEntry("restore-id", old, scripts)

    @Test
    fun `建立恢复记录失败前不修改任何数据`() {
        val disk = TestFiles(old, scripts).apply { failJournal = true }

        assertEquals(RestoreOutcome.ROLLED_BACK, commit(disk))
        assertOriginal(disk)
        assertNull(disk.journal)
    }

    @Test
    fun `脚本写入失败后旧偏好和旧脚本保持一致`() {
        val disk = TestFiles(old, scripts).apply { failScripts = true }

        assertEquals(RestoreOutcome.ROLLED_BACK, commit(disk))
        assertOriginal(disk)
        assertNull(disk.journal)
    }

    @Test
    fun `偏好提交失败同时回滚内存值 脚本与播放快照`() {
        val disk = TestFiles(old, scripts).apply { failPreferences = true }

        assertEquals(RestoreOutcome.ROLLED_BACK, commit(disk))
        assertOriginal(disk)
        assertEquals(old, disk.visiblePreferences)
        assertNull(disk.journal)
    }

    @Test
    fun `写入失败且回滚暂不可用时重启继续回滚`() {
        val disk = TestFiles(old, scripts).apply {
            failPreferences = true
            failRollback = true
        }

        assertEquals(RestoreOutcome.RECOVERY_REQUIRED, commit(disk))
        assertEquals(newScripts, disk.scriptFile)
        assertNotNull(disk.journal)

        val restarted = disk.reopen()
        assertTrue(WebDavRestoreTransaction(restarted).recover())
        assertOriginal(restarted)
        assertNull(restarted.journal)
    }

    @Test
    fun `脚本写入后进程中断会回滚到旧版本`() {
        val disk = TestFiles(old, scripts).apply { interruption = Step.SCRIPTS }

        assertFailsWith<ProcessInterrupted> { commit(disk) }
        assertEquals(newScripts, disk.scriptFile)
        assertEquals(old, disk.durablePreferences)
        assertNotNull(disk.journal)

        val restarted = disk.reopen()
        assertTrue(WebDavRestoreTransaction(restarted).recover())
        assertOriginal(restarted)
        assertNull(restarted.journal)
    }

    @Test
    fun `偏好和快照已提交但清理前中断 重启保留所有新数据`() {
        val disk = TestFiles(old, scripts).apply { interruption = Step.PREFERENCES }

        assertFailsWith<ProcessInterrupted> { commit(disk) }
        assertNotNull(disk.journal)

        val restarted = disk.reopen()
        val recovery = WebDavRestoreTransaction(restarted)
        assertTrue(recovery.recover())
        assertTrue(recovery.recover())
        assertEquals(newScripts, restarted.scriptFile)
        assertEquals(next, restarted.durablePreferences)
        assertNull(restarted.journal)
    }

    @Test
    fun `原来无脚本文件时中断 重启恢复文件缺省状态`() {
        val disk = TestFiles(old, RestoreScriptFile(null)).apply { interruption = Step.SCRIPTS }
        val journal = entry.copy(previousScriptFile = RestoreScriptFile(null))

        assertFailsWith<ProcessInterrupted> {
            WebDavRestoreTransaction(disk).commit(journal, newScripts, next)
        }

        val restarted = disk.reopen()
        assertTrue(WebDavRestoreTransaction(restarted).recover())
        assertEquals(RestoreScriptFile(null), restarted.scriptFile)
        assertEquals(old, restarted.durablePreferences)
    }

    @Test
    fun `提交完成后日志暂不能清理也不会覆盖已经成功的数据`() {
        val disk = TestFiles(old, scripts).apply { failCleanup = true }
        assertEquals(RestoreOutcome.COMMITTED, commit(disk))
        assertNotNull(disk.journal)
        assertTrue(WebDavRestoreTransaction(disk).recover())
        assertEquals(RestoreOutcome.RECOVERY_REQUIRED, commit(disk))
        assertEquals(newScripts, disk.scriptFile)
        assertEquals(next, disk.durablePreferences)
    }

    private fun commit(files: TestFiles) = WebDavRestoreTransaction(files).commit(entry, newScripts, next)

    private fun assertOriginal(disk: TestFiles) {
        assertEquals(old, disk.durablePreferences)
        assertEquals(scripts, disk.scriptFile)
        assertNull(disk.durableId)
    }

    private enum class Step { SCRIPTS, PREFERENCES }
    private class ProcessInterrupted : Error()

    private class TestFiles(
        var durablePreferences: Map<String, String?>,
        var scriptFile: RestoreScriptFile,
        var durableId: String? = null,
        var journal: RestoreJournalEntry? = null
    ) : RestoreFiles {
        var visiblePreferences = durablePreferences
        var failJournal = false
        var failScripts = false
        var failPreferences = false
        var failRollback = false
        var failCleanup = false
        var interruption: Step? = null

        fun reopen() = TestFiles(durablePreferences, scriptFile, durableId, journal)

        override fun readJournal() = journal
        override fun writeJournal(entry: RestoreJournalEntry) {
            check(!failJournal)
            journal = entry
        }
        override fun removeJournal(): Boolean {
            if (failCleanup) return false
            journal = null
            return true
        }
        override fun committedId() = durableId
        override fun writeScripts(file: RestoreScriptFile) {
            if (failScripts && file != scriptFile) error("脚本无法写入")
            scriptFile = file
            if (interruption == Step.SCRIPTS) throw ProcessInterrupted()
        }
        override fun commitPreferences(values: Map<String, String?>, id: String): Boolean {
            visiblePreferences = values
            if (failPreferences) return false
            durablePreferences = values
            durableId = id
            if (interruption == Step.PREFERENCES) throw ProcessInterrupted()
            return true
        }
        override fun rollbackPreferences(values: Map<String, String?>): Boolean {
            visiblePreferences = values
            if (failRollback) return false
            durablePreferences = values
            durableId = null
            return true
        }
    }
}
