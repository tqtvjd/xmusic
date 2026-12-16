package com.xmusic.feature.settings

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppError
import com.xmusic.core.network.UpdateRoute
import com.xmusic.core.model.AppResult
import com.xmusic.core.network.ReleaseUpdate
import com.xmusic.core.network.UpdatePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UpdateUiState(
    val enabled: Boolean,
    val status: String,
    val route: UpdateRoute,
    val invalidSignature: Boolean = false,
    val checking: Boolean = false,
    val prompt: ReleaseUpdate? = null
)

/** 主线程串行处理，自动与手动检查复用正在进行的请求。 */
class UpdateViewModel(
    private val scope: CoroutineScope,
    private val installedCode: Int,
    private val installedName: String,
    initial: UpdatePolicy,
    private val save: (UpdatePolicy) -> Unit,
    private val now: () -> Long,
    private val fetch: suspend () -> AppResult<ReleaseUpdate>,
    private val logger: AppLogger
) {
    private var policy = initial
    private val current = "当前版本 v$installedName"
    private val mutable = MutableStateFlow(UpdateUiState(initial.enabled, current, initial.route))
    val state = mutable.asStateFlow()
    private var manualRequest = false

    fun selectRoute(route: UpdateRoute) {
        policy = policy.copy(route = route)
        save(policy)
        mutable.value = mutable.value.copy(route = route)
    }

    fun setEnabled(enabled: Boolean) {
        policy = policy.copy(enabled = enabled)
        save(policy)
        mutable.value = mutable.value.copy(enabled = enabled)
    }

    fun check(manual: Boolean) {
        val time = now()
        if (!policy.shouldCheck(time, manual) || mutable.value.prompt != null) return
        if (mutable.value.checking) {
            if (manual) manualRequest = true
            return
        }
        manualRequest = manual
        policy = policy.copy(lastAttemptMs = time)
        save(policy)
        mutable.value = mutable.value.copy(status = "正在检查更新…", checking = true, invalidSignature = false)
        scope.launch {
            try {
                val result = fetch()
                val idle = mutable.value.copy(checking = false, status = current)
                mutable.value = when {
                    result is AppResult.Failure -> {
                        logger.w("ReleaseUpdates", result.error.message)
                        when {
                            !manualRequest -> idle
                            result.error is AppError.ParseError ->
                                idle.copy(status = "版本清单验签失败，点击重试", invalidSignature = true)
                            else -> idle.copy(status = "检查失败，请检查网络后点击重试")
                        }
                    }
                    !manualRequest && !policy.enabled -> idle
                    result is AppResult.Success -> {
                        val release = result.data
                        when {
                            policy.shouldNotify(installedCode, release.versionCode, manualRequest) ->
                                idle.copy(status = "发现新版本 v${release.versionName}", prompt = release)
                            manualRequest -> idle.copy(status = "已是最新版本 · v$installedName")
                            else -> idle
                        }
                    }
                    else -> idle
                }
            } finally {
                if (mutable.value.checking) {
                    mutable.value = mutable.value.copy(checking = false, status = current)
                }
            }
        }
    }

    fun dismiss() {
        mutable.value = mutable.value.copy(prompt = null, invalidSignature = false)
    }

    fun skip() {
        val release = mutable.value.prompt ?: return
        policy = policy.copy(skippedCode = release.versionCode)
        save(policy)
        mutable.value = mutable.value.copy(prompt = null, status = "已跳过 v${release.versionName}，点击可重新查看")
    }
}
