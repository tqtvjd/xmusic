package com.xmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SkinReleaseScheduleTest {

    @Test
    fun `parseIso8601EpochMs parses UTC, offset, leap day and rejects invalid strings`() {
        val utcEpoch = SkinReleaseSchedule.parseIso8601EpochMs("1970-01-01T00:00:00Z")
        assertEquals(0L, utcEpoch)

        val plus8Epoch = SkinReleaseSchedule.parseIso8601EpochMs("1970-01-01T08:00:00+08:00")
        assertEquals(0L, plus8Epoch)

        val leapDay = SkinReleaseSchedule.parseIso8601EpochMs("2024-02-29T12:00:00Z")
        assertEquals(1709208000000L, leapDay)

        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("2025-02-29T12:00:00Z"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("1969-12-31T23:59:59Z"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("2101-01-01T00:00:00Z"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("2027-02-05T10:00:00+14:30"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("2027-02-05T10:00:00-13:00"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("2027-02-05"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs("invalid"))
        assertNull(SkinReleaseSchedule.parseIso8601EpochMs(null))
    }

    @Test
    fun `formatCountdownLabel formats tiered countdown and falls back when expired`() {
        val now = 1_700_000_000_000L

        assertEquals(
            "还有 3 天上线",
            SkinReleaseSchedule.formatCountdownLabel(now + 3L * 86_400_000L + 10_000L, "待发布", now)
        )
        assertEquals(
            "5 小时 30 分钟后上线",
            SkinReleaseSchedule.formatCountdownLabel(now + (5 * 60L + 30L) * 60_000L, "待发布", now)
        )
        assertEquals(
            "45 分钟后上线",
            SkinReleaseSchedule.formatCountdownLabel(now + 45L * 60_000L, "待发布", now)
        )
        assertEquals(
            "除夕前一天开放",
            SkinReleaseSchedule.formatCountdownLabel(now - 1_000L, "除夕前一天开放", now)
        )
        assertEquals(
            "待发布",
            SkinReleaseSchedule.formatCountdownLabel(null, "", now)
        )
        assertEquals(
            "除夕前一天开放",
            SkinReleaseSchedule.formatCountdownLabel(now + 86_400_000L, "除夕前一天开放", 0L)
        )
    }
}
