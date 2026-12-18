package com.xmusic.core.player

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
}
