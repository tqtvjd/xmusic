package com.xmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CompositeCrashReporterTest {

    private class FakeReporter(
        override val id: String,
        override val isEnabled: Boolean = true,
        private val throwOnCall: Boolean = false
    ) : CrashReporter {
        var initCount = 0
        val breadcrumbs = mutableListOf<Pair<String, String>>()
        val contexts = mutableMapOf<String, String>()
        val nonFatals = mutableListOf<String>()

        override fun initialize() {
            if (throwOnCall) error("init failed")
            initCount++
        }

        override fun recordBreadcrumb(tag: String, message: String) {
            if (throwOnCall) error("breadcrumb failed")
            breadcrumbs += tag to message
        }

        override fun setContext(key: String, value: String) {
            if (throwOnCall) error("context failed")
            contexts[key] = value
        }

        override fun recordNonFatal(throwable: Throwable, tag: String, message: String?) {
            if (throwOnCall) error("non-fatal failed")
            nonFatals += "$tag:${throwable.message}:${message.orEmpty()}"
        }
    }

    @Test
    fun `未初始化前不派发任何上报且初始化保持幂等`() {
        val plugin = FakeReporter("bugly")
        val hub = CompositeCrashReporter(listOf(plugin))

        hub.recordBreadcrumb("Player", "before-init")
        hub.setContext("status", "PLAYING")
        hub.recordNonFatal(IllegalStateException("early"))
        assertTrue(plugin.breadcrumbs.isEmpty())
        assertTrue(plugin.contexts.isEmpty())
        assertTrue(plugin.nonFatals.isEmpty())

        hub.initialize()
        hub.initialize()
        assertEquals(1, plugin.initCount)

        hub.recordBreadcrumb("Player", "after-init")
        hub.setContext("status", "PAUSED")
        hub.recordNonFatal(IllegalStateException("late"), "Svc", "fgs")
        assertEquals(listOf("Player" to "after-init"), plugin.breadcrumbs)
        assertEquals("PAUSED", plugin.contexts["status"])
        assertEquals(listOf("Svc:late:fgs"), plugin.nonFatals)
    }

    @Test
    fun `未启用插件被忽略且单个插件异常不影响其他插件`() {
        val disabled = FakeReporter("disabled", isEnabled = false)
        val broken = FakeReporter("broken", isEnabled = true, throwOnCall = true)
        val healthy = FakeReporter("sentry", isEnabled = true)
        val hub = CompositeCrashReporter(listOf(disabled, broken, healthy))

        assertTrue(hub.isEnabled)
        assertEquals("broken+sentry", hub.id)

        hub.initialize()
        hub.recordBreadcrumb("Tag", "msg")
        hub.setContext("k", "v")
        hub.recordNonFatal(RuntimeException("boom"))

        assertEquals(0, disabled.initCount)
        assertEquals(1, healthy.initCount)
        assertEquals(1, healthy.breadcrumbs.size)
        assertEquals("v", healthy.contexts["k"])
        assertEquals(1, healthy.nonFatals.size)
    }

    @Test
    fun `全部插件未启用时组合器处于禁用态`() {
        val hub = CompositeCrashReporter(listOf(NoOpCrashReporter))
        assertFalse(hub.isEnabled)
        assertEquals("composite(empty)", hub.id)
    }

    @Test
    fun `空反馈上报器默认处于禁用态且冷却为零`() {
        assertFalse(NoOpUserFeedbackReporter.isEnabled)
        assertEquals(0, NoOpUserFeedbackReporter.remainingCooldownSeconds())
    }
}
