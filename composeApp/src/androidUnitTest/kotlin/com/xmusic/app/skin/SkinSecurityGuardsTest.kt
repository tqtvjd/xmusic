package com.xmusic.app.skin

import java.net.InetAddress
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkinSecurityGuardsTest {

    @Test
    fun 仅允许标准HTTPS且拒绝userInfo和非443端口() {
        assertTrue(SkinSecurityGuards.isSafeHttpsUrl("https://cdn.example.com/skins/spring.zip"))
        assertTrue(SkinSecurityGuards.isSafeHttpsUrl("https://cdn.example.com:443/skins/spring.zip"))

        assertFalse(SkinSecurityGuards.isSafeHttpsUrl("http://cdn.example.com/skins/spring.zip"))
        assertFalse(SkinSecurityGuards.isSafeHttpsUrl("file:///etc/passwd"))
        assertFalse(SkinSecurityGuards.isSafeHttpsUrl("https://trusted.com@evil.com/spring.zip"))
        assertFalse(SkinSecurityGuards.isSafeHttpsUrl("https://cdn.example.com:8443/skins/spring.zip"))
    }

    @Test
    fun 拦截IPv4与IPv6全部保留及内网网段放行公网IP() {
        val blocked = listOf(
            "127.0.0.1",
            "0.1.2.3",
            "10.0.0.1",
            "100.64.0.1",       // CGNAT
            "169.254.169.254",  // 云元数据
            "172.16.0.1",
            "192.168.1.1",
            "198.18.0.1",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "fc00::1",          // IPv6 ULA
            "fd12:3456:789a::1",// IPv6 ULA
            "fe80::1",          // Link-local
            "::ffff:127.0.0.1", // IPv4-mapped loopback
            "64:ff9b::10.0.0.1" // NAT64 private
        )
        for (ip in blocked) {
            val addr = InetAddress.getByName(ip)
            assertFalse(SkinSecurityGuards.isPublicAddress(addr), "应拦截内网/保留地址: $ip")
        }

        val allowed = listOf("8.8.8.8", "1.1.1.1", "2606:4700:4700::1111")
        for (ip in allowed) {
            val addr = InetAddress.getByName(ip)
            assertTrue(SkinSecurityGuards.isPublicAddress(addr), "应放行公网地址: $ip")
        }
    }
}
