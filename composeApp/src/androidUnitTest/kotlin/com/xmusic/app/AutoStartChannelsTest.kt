package com.xmusic.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 自启动渠道解析与回退逻辑。用 lambda 充当假 PackageManager：
 * 返回 true 表示该渠道存在且可跳转，返回 false 或抛异常表示不可用。
 */
class AutoStartChannelsTest {
    private val miui = "com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity"

    @Test
    fun `小米设备优先尝试MIUI自启动页`() {
        assertEquals(miui, AutoStartChannels.candidates("Xiaomi", "Redmi").first().component)
    }

    @Test
    fun `ColorOS设备优先尝试OPPO启动管理页`() {
        val first = AutoStartChannels.candidates("OPPO", "OPPO").first().component
        assertTrue(first != null && first.startsWith("com.oplus.battery/"), first)
    }

    @Test
    fun `不同大小写的品牌仍归入同一渠道组`() {
        val expected = AutoStartChannels.candidates("oppo", "oppo").first()
        assertEquals(expected, AutoStartChannels.candidates("Realme", "REALME").first())
    }

    @Test
    fun `华为与荣耀设备优先尝试厂商管家页`() {
        val huawei = AutoStartChannels.candidates("HUAWEI", "HUAWEI").first().component
        val honor = AutoStartChannels.candidates("HONOR", "HONOR").first().component
        assertTrue(huawei != null && huawei.startsWith("com.huawei.systemmanager/"), huawei)
        assertTrue(honor != null && honor.startsWith("com.hihonor.systemmanager/"), honor)
    }

    @Test
    fun `首个可跳转渠道命中后不再尝试后续`() {
        val candidates = AutoStartChannels.candidates("xiaomi", "xiaomi")
        val attempts = mutableListOf<AutoStartTarget>()
        val hit = AutoStartChannels.firstLaunchable(candidates) { target ->
            attempts += target
            attempts.size == 2
        }
        assertEquals(candidates.take(2), attempts)
        assertEquals(candidates[1], hit)
    }

    @Test
    fun `渠道抛异常时继续尝试下一个且不向上抛出`() {
        val candidates = AutoStartChannels.candidates("vivo", "iQOO")
        var attempts = 0
        val hit = AutoStartChannels.firstLaunchable(candidates) {
            attempts++
            if (attempts == 1) throw SecurityException("ROM 要求签名权限")
            true
        }
        assertEquals(candidates[1], hit)
        assertEquals(2, attempts)
    }

    @Test
    fun `全部渠道缺失时返回null交给调用方回退`() {
        val candidates = AutoStartChannels.candidates("unknown", "unknown")
        assertNull(AutoStartChannels.firstLaunchable(candidates) { false })
    }

    @Test
    fun `全部渠道抛异常时仍返回null而不是崩溃`() {
        val candidates = AutoStartChannels.candidates("unknown", "unknown")
        assertNull(AutoStartChannels.firstLaunchable(candidates) { throw IllegalStateException("无法解析") })
    }

    @Test
    fun `未知品牌仍覆盖全部已知渠道且不重复`() {
        val unknown = AutoStartChannels.candidates("unknown", "unknown")
        val allKnown = listOf("xiaomi", "huawei", "oppo", "vivo", "meizu", "samsung")
            .flatMap { AutoStartChannels.candidates(it, it) }
            .toSet()
        assertEquals(allKnown, unknown.toSet())
        assertEquals(unknown.size, unknown.distinct().size)
        assertTrue(unknown.any { it.component == miui })
    }

    @Test
    fun `每个候选只声明组件或action且组件格式合法`() {
        val candidates = AutoStartChannels.candidates("unknown", "unknown")
        assertTrue(candidates.isNotEmpty())
        for (target in candidates) {
            assertEquals(1, listOfNotNull(target.component, target.action).size, target.toString())
            target.component?.let { name ->
                val packageName = name.substringBefore('/')
                val className = name.substringAfter('/', "")
                assertTrue(packageName.contains('.') && className.isNotBlank(), name)
            }
        }
    }
}
