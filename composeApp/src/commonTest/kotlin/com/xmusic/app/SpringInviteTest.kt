package com.xmusic.app

import com.xmusic.core.model.SkinIndexEntry
import com.xmusic.core.model.SkinInstallState
import com.xmusic.core.model.SkinPublishStatus
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpringInviteTest {
    private val spring = SkinIndexEntry(
        id = SPRING_INVITE_ID, name = "新春版", downloadUrl = "https://example.invalid/spring.zip"
    )

    private fun eligible(
        entry: SkinIndexEntry? = spring,
        state: SkinInstallState? = SkinInstallState.RemoteAvailable,
        active: String = "default",
        seen: Boolean = false,
        now: Long = 0L
    ) = canInviteSpring(entry, state, active, seen, now)

    @Test
    fun 仅对使用默认主题且未提醒过的用户展示() {
        assertTrue(eligible())
        assertFalse(eligible(active = "other"))
        assertFalse(eligible(seen = true))
        assertFalse(eligible(spring.copy(version = 8), seen = true))
    }

    @Test
    fun 无目录或尚未正式上架时不展示() {
        assertFalse(eligible(null))
        assertFalse(eligible(spring.copy(id = "other")))
        assertFalse(eligible(spring.copy(downloadUrl = null)))
        assertFalse(eligible(spring.copy(status = SkinPublishStatus.COMING_SOON)))
        assertFalse(eligible(spring.copy(status = SkinPublishStatus.DEPRECATED)))
        assertFalse(eligible(spring.copy(releaseAt = "无效时间")))
        val scheduled = spring.copy(releaseAt = "2027-01-01T00:00:00Z")
        assertFalse(eligible(scheduled, now = 1798761599999L))
        assertTrue(eligible(scheduled, now = 1798761600000L))
    }

    @Test
    fun 已安装或不支持下载时不展示() {
        listOf(
            null, SkinInstallState.Installed(1, true), SkinInstallState.Active(1, false),
            SkinInstallState.Downloading(20), SkinInstallState.Installing, SkinInstallState.Failed("失败"),
            SkinInstallState.RequiresAppUpgrade("2.0"), SkinInstallState.ComingSoon("即将上线")
        ).forEach { assertFalse(eligible(state = it)) }
    }
}
