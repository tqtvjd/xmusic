package com.xmusic.core.network

import com.xmusic.core.model.NetworkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 跨平台网络状态监控契约。
 */
interface NetworkMonitor {
    /** 当前网络状态流（含防抖后的可用性、传输类型、是否计费及弱网标记）。 */
    val status: StateFlow<NetworkStatus>

    /** 可选的被动弱网评估器，用于接收 HTTP 与播放流观测样本并自动融合至 [status]。 */
    val weakNetworkEstimator: WeakNetworkEstimator? get() = null

    /** 同步读取当前最新网络状态快照。 */
    fun currentStatus(): NetworkStatus = status.value

    /** 启动底层网络监听（幂等）。 */
    fun start() {}

    /** 停止底层网络监听并释放系统回调（幂等）。 */
    fun stop() {}
}

/**
 * 空实现兜底：默认乐观视为在线，用于未提供平台监控的场景与单测。
 */
object NoOpNetworkMonitor : NetworkMonitor {
    private val state = MutableStateFlow(NetworkStatus.UNKNOWN_ONLINE)
    override val status: StateFlow<NetworkStatus> = state.asStateFlow()
}

/**
 * 线程安全的纯 Kotlin 网络状态防抖器：
 * - 运行时从「非离线 -> 离线」延迟 [offlineDebounceMs] 后才真正对外发射，过滤 Wi-Fi 与蜂窝瞬间切换导致的假断网；
 * - 初始快照与恢复为「非离线」的状态均立即生效，并取消任何在途的离线防抖任务；
 * - 全路径通过 [PlatformLock] 与递增代次 [generation] 串行保护，彻底杜绝回调线程与主线程协程竞态覆写。
 */
class NetworkStatusDebouncer(
    private val scope: CoroutineScope,
    private val offlineDebounceMs: Long = DEFAULT_OFFLINE_DEBOUNCE_MS,
    initialStatus: NetworkStatus = NetworkStatus.UNKNOWN_ONLINE
) {
    private val lock = PlatformLock()
    private val _status = MutableStateFlow(initialStatus)
    val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private var generation: Long = 0L
    private var pendingOfflineJob: Job? = null
    private var pendingOfflineStatus: NetworkStatus? = null

    /** 设置初始状态（立即生效，不走防抖，适合启动时同步读取当前飞行模式等离线状态）。 */
    fun resetInitial(status: NetworkStatus) {
        val jobToCancel = lock.withLock {
            generation++
            val old = pendingOfflineJob
            pendingOfflineJob = null
            pendingOfflineStatus = null
            _status.value = status
            old
        }
        jobToCancel?.cancel()
    }

    /** 提交运行时的最新原始网络状态。 */
    fun onRawStatus(raw: NetworkStatus) {
        var jobToCancel: Job? = null
        var expectedGen: Long? = null

        lock.withLock {
            if (!raw.isOffline) {
                generation++
                jobToCancel = pendingOfflineJob
                pendingOfflineJob = null
                pendingOfflineStatus = null
                if (_status.value != raw) {
                    _status.value = raw
                }
                return@withLock
            }

            if (_status.value.isOffline) {
                generation++
                jobToCancel = pendingOfflineJob
                pendingOfflineJob = null
                pendingOfflineStatus = null
                if (_status.value != raw) {
                    _status.value = raw
                }
                return@withLock
            }

            if (offlineDebounceMs <= 0L) {
                generation++
                jobToCancel = pendingOfflineJob
                pendingOfflineJob = null
                pendingOfflineStatus = null
                _status.value = raw
                return@withLock
            }

            pendingOfflineStatus = raw
            if (pendingOfflineJob?.isActive == true) return@withLock
            expectedGen = ++generation
        }

        jobToCancel?.cancel()
        val gen = expectedGen ?: return

        val launched = scope.launch {
            delay(offlineDebounceMs)
            lock.withLock {
                if (generation != gen) return@withLock
                val target = pendingOfflineStatus
                pendingOfflineJob = null
                pendingOfflineStatus = null
                if (target != null && target.isOffline) {
                    _status.value = target
                }
            }
        }
        val cancelLaunched = lock.withLock {
            if (generation == gen && pendingOfflineStatus != null) {
                pendingOfflineJob = launched
                false
            } else {
                true
            }
        }
        if (cancelLaunched) launched.cancel()
    }

    /** 释放防抖协程并递增代次，确保已过挂起点的旧防抖任务无法覆写状态。 */
    fun cancelPending() {
        val jobToCancel = lock.withLock {
            generation++
            val old = pendingOfflineJob
            pendingOfflineJob = null
            pendingOfflineStatus = null
            old
        }
        jobToCancel?.cancel()
    }

    companion object {
        const val DEFAULT_OFFLINE_DEBOUNCE_MS: Long = 800L
    }
}
