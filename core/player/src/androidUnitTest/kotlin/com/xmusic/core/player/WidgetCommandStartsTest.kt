package com.xmusic.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WidgetCommandStartsTest {
    @Test
    fun `挂起期间的重复命令只处理一次并用最后一次启动编号清理`() {
        val starts = WidgetCommandStarts()

        assertTrue(starts.receive(41))
        assertFalse(starts.receive(42))
        assertEquals(42, starts.finish())

        assertTrue(starts.receive(43))
        assertEquals(43, starts.finish())
    }

    @Test
    fun `有系统启动请求插入时合并的小组件命令不会停止服务`() {
        val starts = WidgetCommandStarts()

        assertTrue(starts.receive(41))
        starts.receiveOtherStart()
        assertFalse(starts.receive(43))
        assertNull(starts.finish())

        assertTrue(starts.receive(44))
        assertEquals(44, starts.finish())
    }
}
