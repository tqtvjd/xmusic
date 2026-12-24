package com.xmusic.core.network

import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkTransport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidNetworkCapabilitiesMappingTest {

    @Test
    fun `已验证非计费Wi-Fi映射为ONLINE与WIFI`() {
        val status = mapNetworkCapabilities(
            hasInternet = true,
            isValidated = true,
            isCaptivePortal = false,
            isWifi = true,
            isCellular = false,
            isNotMetered = true
        )

        assertEquals(NetworkAvailability.ONLINE, status.availability)
        assertEquals(NetworkTransport.WIFI, status.transport)
        assertFalse(status.isMetered)
        assertFalse(status.hasConnectivityIssue)
    }

    @Test
    fun `已验证计费蜂窝网络映射为ONLINE与CELLULAR`() {
        val status = mapNetworkCapabilities(
            hasInternet = true,
            isValidated = true,
            isCaptivePortal = false,
            isWifi = false,
            isCellular = true,
            isNotMetered = false
        )

        assertEquals(NetworkAvailability.ONLINE, status.availability)
        assertEquals(NetworkTransport.CELLULAR, status.transport)
        assertTrue(status.isMetered)
    }

    @Test
    fun `需要网页认证的公共Wi-Fi优先映射为CAPTIVE_PORTAL`() {
        val status = mapNetworkCapabilities(
            hasInternet = true,
            isValidated = false,
            isCaptivePortal = true,
            isWifi = true,
            isCellular = false,
            isNotMetered = true
        )

        assertEquals(NetworkAvailability.CAPTIVE_PORTAL, status.availability)
        assertEquals(NetworkTransport.WIFI, status.transport)
        assertTrue(status.hasConnectivityIssue)
        assertFalse(status.isOffline)
    }

    @Test
    fun `已连接但未通过连通性验证映射为NO_INTERNET`() {
        val status = mapNetworkCapabilities(
            hasInternet = true,
            isValidated = false,
            isCaptivePortal = false,
            isWifi = true,
            isCellular = false,
            isNotMetered = true
        )

        assertEquals(NetworkAvailability.NO_INTERNET, status.availability)
        assertEquals(NetworkTransport.WIFI, status.transport)
        assertTrue(status.hasConnectivityIssue)
        assertFalse(status.isOffline)
    }

    @Test
    fun `无互联网能力时映射为OFFLINE且传输类型为NONE`() {
        val status = mapNetworkCapabilities(
            hasInternet = false,
            isValidated = false,
            isCaptivePortal = false,
            isWifi = true,
            isCellular = false,
            isNotMetered = false
        )

        assertEquals(NetworkAvailability.OFFLINE, status.availability)
        assertEquals(NetworkTransport.NONE, status.transport)
        assertTrue(status.isOffline)
        assertFalse(status.isMetered)
    }
}
