package com.xmusic.feature.settings

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.network.ReleaseUpdate
import com.xmusic.core.network.UpdatePolicy
import com.xmusic.core.network.UpdateRoute
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.*

class UpdateViewModelTest {
    private var saved = UpdatePolicy()
    private var requests = 0
    private val next = ReleaseUpdate(
        10001999, "1.0.1", "stable", "更新说明",
        ReleaseUpdate.Apk("arm64-v8a", "https://example.org/test.apk", 1, "0".repeat(64))
    )

    private fun model(response: suspend () -> AppResult<ReleaseUpdate>) = UpdateViewModel(
        CoroutineScope(Dispatchers.Unconfined), 10000999, "1.0.0", saved,
        { saved = it }, { 1234L }, { requests++; response() }, NoOpAppLogger
    )

    @Test
    fun 关闭自动检查后手动仍能检查且稍后提醒不跳过() {
        model { error("不应请求") }.setEnabled(false)
        val vm = model { AppResult.Success(next) }
        vm.check(false)
        assertEquals(0, requests)
        vm.check(true)
        assertEquals(next, vm.state.value.prompt)
        vm.dismiss()
        assertNull(vm.state.value.prompt)
        assertNull(saved.skippedCode)
    }

    @Test
    fun 跳过跨启动生效且手动检查能重新查看() {
        val vm = model { AppResult.Success(next) }
        vm.check(false)
        vm.skip()
        assertEquals(next.versionCode, saved.skippedCode)
        assertNull(vm.state.value.prompt)
        model { error("同一天不重复请求") }.check(false)
        saved = saved.copy(lastAttemptMs = null)
        val restarted = model { AppResult.Success(next) }
        restarted.check(false)
        assertNull(restarted.state.value.prompt)
        restarted.check(true)
        assertEquals(next, restarted.state.value.prompt)
    }

    @Test
    fun 手动复用进行中的自动请求并显示失败() {
        val pending = CompletableDeferred<AppResult<ReleaseUpdate>>()
        val vm = model { pending.await() }
        vm.check(false)
        assertTrue(vm.state.value.checking)
        vm.check(true)
        vm.check(true)
        pending.complete(AppResult.Failure(AppError.Network("离线")))
        assertEquals(1, requests)
        assertFalse(vm.state.value.checking)
        assertTrue(vm.state.value.status.contains("重试"))
    }

    @Test
    fun 自动失败静默且手动确认当前版本() {
        val vm = model { AppResult.Failure(AppError.Network("离线")) }
        vm.check(false)
        assertEquals("当前版本 v1.0.0", vm.state.value.status)
        val current = model { AppResult.Success(next.copy(versionCode = 10000999, versionName = "1.0.0")) }
        current.check(true)
        assertEquals("已是最新版本 · v1.0.0", current.state.value.status)
        assertNull(current.state.value.prompt)
    }

    @Test
    fun 记住已选线路且未知域名回退到默认线路() {
        val vm = model { AppResult.Success(next) }
        assertEquals(UpdateRoute.FAST, vm.state.value.route)
        vm.selectRoute(UpdateRoute.BACKUP)
        assertEquals(UpdateRoute.BACKUP, model { AppResult.Success(next) }.state.value.route)
        assertEquals(UpdateRoute.OFFICIAL, UpdateRoute.fromHost("github.com"))
        assertEquals(UpdateRoute.FAST, UpdateRoute.fromHost("github.com.example.org"))
    }

    @Test
    fun 自动验签失败静默而手动阻止下载且允许重试() {
        val vm = model {
            if (requests < 3) AppResult.Failure(AppError.ParseError("签名无效"))
            else AppResult.Success(next)
        }
        vm.check(false)
        assertFalse(vm.state.value.invalidSignature)
        vm.check(true)
        assertTrue(vm.state.value.invalidSignature)
        assertNull(vm.state.value.prompt)
        vm.check(true)
        assertFalse(vm.state.value.invalidSignature)
        assertEquals(next, vm.state.value.prompt)
    }

    @Test
    fun 下载地址白名单仅放行内置线路的HTTPS链接() {
        assertTrue(UpdateRoute.isAllowedDownloadUrl("https://github.com/tqtvjd/xmusic/releases/download/v1.0.3/xmusic-v1.0.3-arm64-v8a.apk"))
        assertTrue(UpdateRoute.isAllowedDownloadUrl("https://ghfast.top/https://github.com/tqtvjd/xmusic/releases/download/v1.0.3/xmusic-v1.0.3-arm64-v8a.apk"))
        assertTrue(UpdateRoute.isAllowedDownloadUrl("https://gh-proxy.org/https://github.com/tqtvjd/xmusic/releases/download/v1.0.3/xmusic-v1.0.3-arm64-v8a.apk"))
        assertFalse(UpdateRoute.isAllowedDownloadUrl("http://github.com/tqtvjd/xmusic/releases/download/v1.0.3/xmusic.apk"))
        assertFalse(UpdateRoute.isAllowedDownloadUrl("file:///sdcard/Download/evil.apk"))
        assertFalse(UpdateRoute.isAllowedDownloadUrl("intent://evil#Intent;end"))
        assertFalse(UpdateRoute.isAllowedDownloadUrl("https://evil.example.com/xmusic.apk"))
        assertFalse(UpdateRoute.isAllowedDownloadUrl("https://github.com@evil.example.com/xmusic.apk"))
    }
}
