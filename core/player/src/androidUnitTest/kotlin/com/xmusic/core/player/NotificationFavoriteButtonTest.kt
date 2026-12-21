package com.xmusic.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationFavoriteButtonTest {
    @OptIn(UnstableApi::class)
    @Test
    fun `未收藏与已收藏分别生成空心与实心爱心通知按钮`() {
        val unfilled = notificationFavoriteButtonSpec(isFavorite = false)
        assertEquals(CommandButton.ICON_HEART_UNFILLED, unfilled.icon)
        assertEquals("收藏", unfilled.displayName)
        assertEquals("com.xmusic.app.action.TOGGLE_FAVORITE", unfilled.customAction)
        assertEquals(listOf(CommandButton.SLOT_BACK_SECONDARY, CommandButton.SLOT_OVERFLOW), unfilled.slots)

        val filled = notificationFavoriteButtonSpec(isFavorite = true)
        assertEquals(CommandButton.ICON_HEART_FILLED, filled.icon)
        assertEquals("取消收藏", filled.displayName)
        assertEquals("com.xmusic.app.action.TOGGLE_FAVORITE", filled.customAction)
        assertEquals(unfilled.slots, filled.slots)
    }
}
