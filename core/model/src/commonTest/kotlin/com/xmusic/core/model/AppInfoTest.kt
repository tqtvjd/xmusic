package com.xmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class AppInfoTest {
    @Test
    fun `验证应用名称常量`() {
        assertEquals("XMusic", AppInfo.NAME)
    }
}
