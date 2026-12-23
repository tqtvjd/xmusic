package com.xmusic.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackgroundProtectionStatusTest {

    @Test
    fun bothEnabledMarksReady() {
        val status = BackgroundProtectionStatus(
            batteryOptimizationIgnored = true,
            notificationsEnabled = true
        )
        assertTrue(status.isReady)
        assertEquals(0, status.missingCount)
        assertEquals("电池优化与播放通知已就绪", status.summaryText)
    }

    @Test
    fun batteryMissingReportsOneMissingAndBatterySummary() {
        val status = BackgroundProtectionStatus(
            batteryOptimizationIgnored = false,
            notificationsEnabled = true
        )
        assertFalse(status.isReady)
        assertEquals(1, status.missingCount)
        assertEquals("建议忽略电池优化，减少息屏断播", status.summaryText)
    }

    @Test
    fun notificationMissingReportsOneMissingAndNotificationSummary() {
        val status = BackgroundProtectionStatus(
            batteryOptimizationIgnored = true,
            notificationsEnabled = false
        )
        assertFalse(status.isReady)
        assertEquals(1, status.missingCount)
        assertEquals("建议开启播放通知，防止后台被回收", status.summaryText)
    }

    @Test
    fun bothMissingReportsTwoMissingAndGenericSummary() {
        val status = BackgroundProtectionStatus(
            batteryOptimizationIgnored = false,
            notificationsEnabled = false
        )
        assertFalse(status.isReady)
        assertEquals(2, status.missingCount)
        assertEquals("息屏断播或切歌卡顿时可在此配置", status.summaryText)
    }
}
