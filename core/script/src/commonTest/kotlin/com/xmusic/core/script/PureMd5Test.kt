package com.xmusic.core.script

import kotlin.test.Test
import kotlin.test.assertEquals

class PureMd5Test {

    @Test
    fun `验证 RFC 1321 标准 MD5 向量`() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", PureMd5.digestHex(""))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", PureMd5.digestHex("abc"))
        assertEquals("c3fcd3d76192e4007dfb496cca67e13b", PureMd5.digestHex("abcdefghijklmnopqrstuvwxyz"))
    }

    @Test
    fun `验证 UTF-8 中文字符串 MD5`() {
        assertEquals("7eca689f0d3389d9dea66ae112e5cfd7", PureMd5.digestHex("你好"))
    }
}
