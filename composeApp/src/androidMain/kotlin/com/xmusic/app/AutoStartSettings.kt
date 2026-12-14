package com.xmusic.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

/**
 * 一个系统自启动或应用管理页的候选入口。
 * 只保存字符串、不依赖 Android 类型，便于用假 PackageManager 做单测。
 */
internal data class AutoStartTarget(
    val component: String? = null,
    val action: String? = null,
)

/**
 * 已知 ROM 的自启动页：
 * 品牌匹配的渠道排在最前，其余渠道按顺序兜底。组件不存在时只会抛
 * ActivityNotFoundException，代价很低，因此不做逐包查询。
 */
internal object AutoStartChannels {
    /** 按优先级排列的全部候选；品牌命中者提前，其余保持原有顺序。 */
    fun candidates(manufacturer: String, brand: String): List<AutoStartTarget> {
        val keys = setOf(manufacturer, brand).map { it.trim().lowercase() }
        val matched = roms.filter { rom -> rom.brands.any(keys::contains) }
        val rest = roms.filterNot { it in matched }
        return (matched + rest).flatMap { it.targets }.distinct()
    }

    /**
     * 依次尝试候选，返回命中项；全部失败返回 null，由调用方回退到应用详情页。
     * 单个渠道抛异常只视为未命中，不会中断后续尝试。
     */
    fun firstLaunchable(
        candidates: List<AutoStartTarget>,
        open: (AutoStartTarget) -> Boolean,
    ): AutoStartTarget? = candidates.firstOrNull { candidate ->
        try {
            open(candidate)
        } catch (_: Exception) {
            false
        }
    }

    private class Rom(val brands: Set<String>, val targets: List<AutoStartTarget>)

    private fun component(name: String) = AutoStartTarget(component = name)

    private val roms: List<Rom> = listOf(
        Rom(
            brands = setOf("oppo", "realme", "oneplus", "oplus"),
            targets = listOf(
                // ColorOS 12+ / OxygenOS 12+；部分机型受 oplus.permission.OPLUS_COMPONENT_SAFE 保护
                component("com.oplus.battery/com.oplus.startupapp.view.StartupAppListActivity"),
                component("com.coloros.safecenter/com.coloros.safecenter.startupapp.StartupAppListActivity"),
                component("com.oplus.safecenter/com.oplus.safecenter.startupapp.StartupAppListActivity"),
                component("com.coloros.safecenter/com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                component("com.oneplus.security/com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            ),
        ),
        Rom(
            brands = setOf("xiaomi", "redmi", "poco"),
            targets = listOf(
                component("com.miui.securitycenter/com.miui.permcenter.autostart.AutoStartManagementActivity"),
                // HyperOS 少量版本只暴露隐式 action
                AutoStartTarget(action = "miui.intent.action.OP_AUTO_START"),
            ),
        ),
        Rom(
            brands = setOf("honor", "hihonor"),
            targets = listOf(
                component("com.hihonor.systemmanager/com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.hihonor.systemmanager/com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            ),
        ),
        Rom(
            brands = setOf("huawei"),
            targets = listOf(
                component("com.huawei.systemmanager/com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.huawei.systemmanager/com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                component("com.huawei.systemmanager/com.huawei.systemmanager.optimize.process.ProtectActivity"),
                // 自启动列表页被权限拦截时退回手机管家首页
                component("com.huawei.systemmanager/com.huawei.systemmanager.mainscreen.MainScreenActivity"),
            ),
        ),
        Rom(
            brands = setOf("vivo", "iqoo"),
            targets = listOf(
                component("com.vivo.permissionmanager/com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                component("com.iqoo.secure/com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
                component("com.iqoo.secure/com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                component("com.vivo.permissionmanager/com.vivo.permissionmanager.activity.PurviewTabActivity"),
            ),
        ),
        Rom(
            brands = setOf("meizu"),
            targets = listOf(
                component("com.meizu.safe/com.meizu.safe.permission.SmartBGActivity"),
                component("com.meizu.safe/com.meizu.safe.permission.PermissionMainActivity"),
            ),
        ),
        Rom(
            brands = setOf("samsung"),
            targets = listOf(
                component("com.samsung.android.lool/com.samsung.android.sm.ui.battery.BatteryActivity"),
                component("com.samsung.android.sm/com.samsung.android.sm.ui.battery.BatteryActivity"),
            ),
        ),
    )
}

/** 部分系统只允许签名应用打开自启动管理：逐个渠道尝试，全部失败回退到应用详情页。 */
internal fun Activity.openAutoStartSettings() {
    val direct = AutoStartChannels.firstLaunchable(
        AutoStartChannels.candidates(Build.MANUFACTURER, Build.BRAND)
    ) { target -> tryOpenSettings(target.toIntent()) }
    if (direct != null) return
    if (!tryOpenSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))) {
        tryOpenSettings(Intent(Settings.ACTION_SETTINGS))
    }
    Toast.makeText(this, "无法直达，请在系统设置中搜索“自启动”，允许 XMusic 后台自启动", Toast.LENGTH_LONG).show()
}

private fun AutoStartTarget.toIntent(): Intent? {
    component?.let { name ->
        return ComponentName.unflattenFromString(name)?.let { target -> Intent().setComponent(target) }
    }
    action?.let { return Intent(it) }
    return null
}

/** ROM 的跳转拦截方式不统一（无此页面、签名权限、参数校验），统一按未命中处理。 */
private fun Activity.tryOpenSettings(intent: Intent?): Boolean {
    if (intent == null) return false
    return try {
        startActivity(intent)
        true
    } catch (_: RuntimeException) {
        false
    }
}
