package com.xmusic.core.source

import com.xmusic.core.model.MusicPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalPlaylistLinkParserTest {

    @Test
    fun `应正确解析网易云与QQ音乐分享文案`() {
        val wy = ExternalPlaylistLinkParser.parse(
            "分享歌单「通勤循环」https://music.163.com/playlist?id=24381616&userid=123"
        )
        assertNotNull(wy)
        assertEquals(MusicPlatform.WY, wy.platform)
        assertEquals("24381616", wy.listId)

        val tx = ExternalPlaylistLinkParser.parse(
            "https://y.qq.com/n/ryqq/playlist/7812345678"
        )
        assertNotNull(tx)
        assertEquals(MusicPlatform.TX, tx.platform)
        assertEquals("7812345678", tx.listId)
    }

    @Test
    fun `应正确解析酷我酷狗咪咕汽水链接及纯ID`() {
        val kw = ExternalPlaylistLinkParser.parse("https://www.kuwo.cn/playlist_detail/3509123456")
        assertEquals(MusicPlatform.KW, kw?.platform)
        assertEquals("3509123456", kw?.listId)

        val kg = ExternalPlaylistLinkParser.parse("https://www.kugou.com/yy/special/single/1234567.html")
        assertEquals(MusicPlatform.KG, kg?.platform)
        assertEquals("1234567", kg?.listId)

        val mg = ExternalPlaylistLinkParser.parse("https://music.migu.cn/v3/music/playlist/987654321")
        assertEquals(MusicPlatform.MG, mg?.platform)
        assertEquals("987654321", mg?.listId)

        val rawId = ExternalPlaylistLinkParser.parse("24381616", manualPlatform = MusicPlatform.WY)
        assertNotNull(rawId)
        assertTrue(rawId.isRawId)
        assertEquals(MusicPlatform.WY, rawId.platform)
        assertEquals("24381616", rawId.listId)
    }

    @Test
    fun `非法协议与环回私网地址必须被安全拦截`() {
        assertNull(ExternalPlaylistLinkParser.parse("file:///etc/passwd"))
        assertNull(ExternalPlaylistLinkParser.parse("content://com.xmusic.provider/secret"))
        assertNull(ExternalPlaylistLinkParser.parse("intent://music.163.com/playlist?id=12345#Intent;end"))
        assertNull(ExternalPlaylistLinkParser.parse("javascript:alert(1)"))
        assertNull(ExternalPlaylistLinkParser.parse("http://127.0.0.1:8080/playlist?id=12345"))
        assertNull(ExternalPlaylistLinkParser.parse("http://localhost/playlist?id=12345"))
        assertNull(ExternalPlaylistLinkParser.parse("http://192.168.1.1/playlist?id=12345"))
        assertNull(ExternalPlaylistLinkParser.parse("http://10.0.0.1/playlist?id=12345"))
        assertFalse(ExternalPlaylistLinkParser.isSafePublicHttpUrl("http://[::1]/playlist?id=12345"))
    }
}
