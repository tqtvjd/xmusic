package com.xmusic.core.network

import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NetworkTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkStatusDebouncerTest {

    private val wifiOnline = NetworkStatus(
        availability = NetworkAvailability.ONLINE,
        transport = NetworkTransport.WIFI,
        isMetered = false
    )
    private val cellularOnline = NetworkStatus(
        availability = NetworkAvailability.ONLINE,
        transport = NetworkTransport.CELLULAR,
        isMetered = true
    )
    private val captivePortal = NetworkStatus(
        availability = NetworkAvailability.CAPTIVE_PORTAL,
        transport = NetworkTransport.WIFI,
        isMetered = false
    )

    @Test
    fun `初始离线快照应立即生效不走防抖`() = runTest {
        val debouncer = NetworkStatusDebouncer(scope = backgroundScope, offlineDebounceMs = 800L)
        debouncer.resetInitial(NetworkStatus.OFFLINE)

        assertTrue(debouncer.status.value.isOffline)
        assertEquals(NetworkTransport.NONE, debouncer.status.value.transport)
    }

    @Test
    fun `运行时断网需越过防抖窗口才对外发射`() = runTest {
        val debouncer = NetworkStatusDebouncer(
            scope = backgroundScope,
            offlineDebounceMs = 800L,
            initialStatus = wifiOnline
        )

        debouncer.onRawStatus(NetworkStatus.OFFLINE)
        advanceTimeBy(700L)
        runCurrent()
        assertFalse(debouncer.status.value.isOffline, "防抖期内不应误报离线")

        advanceTimeBy(150L)
        runCurrent()
        assertTrue(debouncer.status.value.isOffline, "超过防抖期后应切换为离线")
    }

    @Test
    fun `切网瞬断在防抖期内恢复蜂窝网应取消假离线`() = runTest {
        val debouncer = NetworkStatusDebouncer(
            scope = backgroundScope,
            offlineDebounceMs = 800L,
            initialStatus = wifiOnline
        )

        debouncer.onRawStatus(NetworkStatus.OFFLINE)
        advanceTimeBy(400L)
        runCurrent()
        debouncer.onRawStatus(cellularOnline)
        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(cellularOnline, debouncer.status.value)
        assertFalse(debouncer.status.value.isOffline)
    }

    @Test
    fun `离线恢复为在线或需认证应立即生效`() = runTest {
        val debouncer = NetworkStatusDebouncer(
            scope = backgroundScope,
            offlineDebounceMs = 800L,
            initialStatus = NetworkStatus.OFFLINE
        )

        debouncer.onRawStatus(captivePortal)
        assertEquals(NetworkAvailability.CAPTIVE_PORTAL, debouncer.status.value.availability)

        debouncer.onRawStatus(wifiOnline)
        assertEquals(wifiOnline, debouncer.status.value)
    }
}
