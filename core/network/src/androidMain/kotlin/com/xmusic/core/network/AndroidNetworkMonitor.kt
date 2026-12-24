package com.xmusic.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NetworkTransport
import com.xmusic.core.model.NoOpAppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 将系统网络能力位映射为跨平台 [NetworkStatus] 的纯函数，便于单测验证各类边界组合。
 */
internal fun mapNetworkCapabilities(
    hasInternet: Boolean,
    isValidated: Boolean,
    isCaptivePortal: Boolean,
    isWifi: Boolean,
    isCellular: Boolean,
    isNotMetered: Boolean
): NetworkStatus {
    val transport = when {
        isWifi -> NetworkTransport.WIFI
        isCellular -> NetworkTransport.CELLULAR
        hasInternet || isCaptivePortal -> NetworkTransport.OTHER
        else -> NetworkTransport.NONE
    }
    val availability = when {
        isCaptivePortal -> NetworkAvailability.CAPTIVE_PORTAL
        !hasInternet -> NetworkAvailability.OFFLINE
        isValidated -> NetworkAvailability.ONLINE
        else -> NetworkAvailability.NO_INTERNET
    }
    return NetworkStatus(
        availability = availability,
        transport = if (availability == NetworkAvailability.OFFLINE) NetworkTransport.NONE else transport,
        isMetered = availability != NetworkAvailability.OFFLINE && !isNotMetered,
        isWeakNetwork = false
    )
}

/**
 * Android 平台网络状态监控实现，基于 [ConnectivityManager.registerDefaultNetworkCallback]。
 *
 * - 仅需普通权限 `ACCESS_NETWORK_STATE`，无需动态申请；
 * - 内置多网卡 `onLost` 归属校验与断网防抖，避免 Wi-Fi 与蜂窝切换产生假断网抖动；
 * - 若系统受限或异常导致无法注册回调，安全回退为 [NetworkStatus.UNKNOWN_ONLINE]，绝不误报离线或崩溃。
 */
class AndroidNetworkMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val logger: AppLogger = NoOpAppLogger,
    offlineDebounceMs: Long = NetworkStatusDebouncer.DEFAULT_OFFLINE_DEBOUNCE_MS,
    override val weakNetworkEstimator: WeakNetworkEstimator = WeakNetworkEstimator(scope = scope)
) : NetworkMonitor {

    private val appContext = context.applicationContext
    private val connectivityManager: ConnectivityManager? =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val debouncer = NetworkStatusDebouncer(
        scope = scope,
        offlineDebounceMs = offlineDebounceMs,
        initialStatus = NetworkStatus.UNKNOWN_ONLINE
    )
    private val _status = MutableStateFlow(NetworkStatus.UNKNOWN_ONLINE)
    private val lock = Any()

    private var started: Boolean = false
    private var callbackRegistered: Boolean = false
    private var activeNetwork: Network? = null
    private var lastBaseStatus: NetworkStatus = NetworkStatus.UNKNOWN_ONLINE
    private var mergeJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            synchronized(lock) {
                if (!started) return
                activeNetwork = network
                val caps = runCatching { connectivityManager?.getNetworkCapabilities(network) }.getOrNull()
                if (caps != null) {
                    debouncer.onRawStatus(caps.toNetworkStatus())
                } else {
                    // 系统刚切网时能力位可能短暂为空，先取消在途离线防抖，等待紧随其后的 onCapabilitiesChanged。
                    debouncer.cancelPending()
                }
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            synchronized(lock) {
                if (!started) return
                val currentDefault = runCatching { connectivityManager?.activeNetwork }.getOrNull()
                if (activeNetwork != null && network != activeNetwork && currentDefault != network) {
                    return
                }
                activeNetwork = network
                debouncer.onRawStatus(networkCapabilities.toNetworkStatus())
            }
        }

        override fun onLost(network: Network) {
            synchronized(lock) {
                if (!started) return
                val currentDefault = runCatching { connectivityManager?.activeNetwork }.getOrNull()
                // 若丢失的不是当前默认网络，忽略旧网卡迟到回调。
                if (currentDefault != null && currentDefault != network) {
                    activeNetwork = currentDefault
                    val currentCaps = runCatching { connectivityManager?.getNetworkCapabilities(currentDefault) }.getOrNull()
                    if (currentCaps != null) {
                        debouncer.onRawStatus(currentCaps.toNetworkStatus())
                    } else {
                        debouncer.cancelPending()
                    }
                    return
                }
                activeNetwork = null
                debouncer.onRawStatus(NetworkStatus.OFFLINE)
            }
        }

        override fun onUnavailable() {
            synchronized(lock) {
                if (!started) return
                activeNetwork = null
                debouncer.onRawStatus(NetworkStatus.OFFLINE)
            }
        }
    }

    override val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private fun startMergeLoopLocked() {
        mergeJob?.cancel()
        lastBaseStatus = debouncer.status.value
        _status.value = mergeStatus(lastBaseStatus, weakNetworkEstimator.isWeakNetwork.value)
        mergeJob = scope.launch {
            combine(debouncer.status, weakNetworkEstimator.isWeakNetwork) { base, weak ->
                base to weak
            }.collect { (base, weak) ->
                val shouldResetWeak = synchronized(lock) {
                    val prev = lastBaseStatus
                    lastBaseStatus = base
                    base.isOffline ||
                        (prev.isOffline && !base.isOffline) ||
                        (prev.transport != base.transport && base.transport != NetworkTransport.NONE)
                }
                if (shouldResetWeak && weak) {
                    weakNetworkEstimator.reset()
                    _status.value = mergeStatus(base, false)
                } else {
                    if (shouldResetWeak) weakNetworkEstimator.reset()
                    _status.value = mergeStatus(base, weak)
                }
            }
        }
    }

    private fun mergeStatus(base: NetworkStatus, isWeak: Boolean): NetworkStatus =
        base.copy(isWeakNetwork = !base.isOffline && isWeak)

    override fun start() {
        synchronized(lock) {
            if (started) return
            started = true
            weakNetworkEstimator.reset()
            val cm = connectivityManager
            if (cm == null) {
                logger.w(TAG, "无法获取 ConnectivityManager，网络监控回退为在线兜底")
                debouncer.resetInitial(NetworkStatus.UNKNOWN_ONLINE)
                startMergeLoopLocked()
                return
            }
            try {
                val initialNetwork = cm.activeNetwork
                activeNetwork = initialNetwork
                val initialStatus = if (initialNetwork == null) {
                    NetworkStatus.OFFLINE
                } else {
                    // 已有默认网络但能力位暂不可读时回退为在线兜底，避免冷启动误报离线。
                    cm.getNetworkCapabilities(initialNetwork)?.toNetworkStatus() ?: NetworkStatus.UNKNOWN_ONLINE
                }
                debouncer.resetInitial(initialStatus)
                cm.registerDefaultNetworkCallback(networkCallback)
                callbackRegistered = true
                startMergeLoopLocked()
                logger.d(TAG, "网络监听已启动，初始状态=$initialStatus")
            } catch (e: SecurityException) {
                logger.w(TAG, "缺少网络状态访问权限，回退为在线兜底", e)
                debouncer.resetInitial(NetworkStatus.UNKNOWN_ONLINE)
                startMergeLoopLocked()
            } catch (e: RuntimeException) {
                logger.w(TAG, "注册默认网络回调失败，回退为在线兜底", e)
                debouncer.resetInitial(NetworkStatus.UNKNOWN_ONLINE)
                startMergeLoopLocked()
            }
        }
    }

    override fun stop() {
        synchronized(lock) {
            if (!started) return
            started = false
            val shouldUnregister = callbackRegistered
            callbackRegistered = false
            activeNetwork = null
            mergeJob?.cancel()
            mergeJob = null
            debouncer.cancelPending()
            weakNetworkEstimator.reset()
            if (shouldUnregister) {
                runCatching {
                    connectivityManager?.unregisterNetworkCallback(networkCallback)
                }.onFailure { e ->
                    logger.w(TAG, "注销默认网络回调失败", e)
                }
            }
        }
    }

    private fun NetworkCapabilities.toNetworkStatus(): NetworkStatus = mapNetworkCapabilities(
        hasInternet = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        isValidated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        isCaptivePortal = hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        isWifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
        isCellular = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
        isNotMetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    )

    private companion object {
        const val TAG = "AndroidNetworkMonitor"
    }
}
