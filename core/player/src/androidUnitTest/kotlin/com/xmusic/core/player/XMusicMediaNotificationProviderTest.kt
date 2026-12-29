package com.xmusic.core.player

import androidx.media3.common.Player
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class XMusicMediaNotificationProviderTest {

    @Test
    fun `默认媒体通知配置使用独立渠道、固定通知 ID 与 XMusic 专属小图标`() {
        val config = defaultMediaNotificationConfig()
        assertEquals(MEDIA_NOTIFICATION_CHANNEL_ID, config.channelId)
        assertEquals(R.string.xmusic_media_notification_channel_name, config.channelNameResId)
        assertEquals(MEDIA_NOTIFICATION_ID, config.notificationId)
        assertEquals(R.drawable.ic_xmusic_notification, config.smallIconResId)
        assertTrue(config.notificationId != 7801, "正式媒体通知 ID 不应与恢复播放临时通知冲突")
    }

    @Test
    fun `仅对正数曲目时长输出元数据 durationMs`() {
        assertEquals(215_000L, resolveMetadataDurationMs(215_000L))
        assertNull(resolveMetadataDurationMs(0L))
        assertNull(resolveMetadataDurationMs(-1_000L))
    }

    @Test
    fun `通知封面默认不预烘焙圆角以便厂商岛原生裁切`() {
        assertEquals(0f, ARTWORK_CORNER_RATIO)
    }

    @Test
    fun `通知栏状态副标题优先显示加载文案并在缓冲期回退为正在缓冲`() {
        assertEquals(
            "正在加载音源...",
            resolveNotificationStatusSubText("正在加载音源...", Player.STATE_IDLE, isLoading = false)
        )
        assertEquals(
            "正在加载歌曲...",
            resolveNotificationStatusSubText("  正在加载歌曲...  ", Player.STATE_BUFFERING, isLoading = true)
        )
        assertEquals(
            "正在缓冲...",
            resolveNotificationStatusSubText(null, Player.STATE_BUFFERING, isLoading = true)
        )
        assertNull(resolveNotificationStatusSubText("   ", Player.STATE_READY, isLoading = false))
        assertNull(resolveNotificationStatusSubText(null, Player.STATE_BUFFERING, isLoading = false))
    }

    @Test
    fun `控制中心待播放投影卡片歌手栏在加载期拼接状态提示并在失败或空提示时还原`() {
        assertEquals(
            "正在加载音源... · 周杰伦",
            formatPendingArtistWithStatus("周杰伦", "正在加载音源...", failed = false)
        )
        assertEquals(
            "正在加载歌曲...",
            formatPendingArtistWithStatus("", "正在加载歌曲...", failed = false)
        )
        assertEquals(
            "周杰伦",
            formatPendingArtistWithStatus("周杰伦", "正在加载歌曲...", failed = true)
        )
        assertEquals(
            "周杰伦",
            formatPendingArtistWithStatus("周杰伦", null, failed = false)
        )
    }
}
