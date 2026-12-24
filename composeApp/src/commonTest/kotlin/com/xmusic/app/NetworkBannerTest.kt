package com.xmusic.app

import com.xmusic.core.model.NetworkAvailability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NetworkBannerTest {
    @Test
    fun `离线和需认证横幅在主页面和设置等子页可见并避让沉浸详情`() {
        for (status in listOf(NetworkAvailability.OFFLINE, NetworkAvailability.CAPTIVE_PORTAL)) {
            assertEquals(status, homeNetworkBanner(status, detailActive = false, hasSubPage = false))
            assertEquals(status, homeNetworkBanner(status, detailActive = false, hasSubPage = true))
            assertEquals(status, homeNetworkBanner(status, detailActive = true, hasSubPage = true))
            assertNull(homeNetworkBanner(status, detailActive = true, hasSubPage = false))
        }
    }

    @Test
    fun `在线和待验证状态不占用子页横幅空间`() {
        for (status in listOf(NetworkAvailability.ONLINE, NetworkAvailability.NO_INTERNET)) {
            assertNull(homeNetworkBanner(status, detailActive = false, hasSubPage = true))
        }
    }
}
