package com.xmusic.app

import androidx.compose.ui.graphics.toArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BundledSkinTest {
    @Test
    fun CSS透明度从末尾转换到安卓颜色高位() {
        assertEquals(0xFFA91022.toInt(), cssColor("#A91022").toArgb())
        assertEquals(0x99FFA750.toInt(), cssColor("#FFA75099").toArgb())
        assertEquals(0x1FFFFFFF, cssColor("#FFFFFF1F").toArgb())
        assertEquals(0x77FFDEAC, cssColor("#FFDEAC77").toArgb())
        assertFailsWith<IllegalArgumentException> { cssColor("#123") }
    }
}
