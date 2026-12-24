package com.xmusic.core.model

/**
 * 当前设备网络可用性分类。
 */
enum class NetworkAvailability {
    /** 已连接且系统已验证可访问互联网。 */
    ONLINE,

    /** 已连接网络，但系统尚未验证通过互联网连通性（弱参考信号，不作为硬拦截依据）。 */
    NO_INTERNET,

    /** 已连接网络，但需要网页登录认证（如公共 Wi-Fi Portal）。 */
    CAPTIVE_PORTAL,

    /** 当前无活跃网络连接。 */
    OFFLINE
}

/**
 * 当前活跃网络的底层传输类型。
 */
enum class NetworkTransport {
    WIFI,
    CELLULAR,
    OTHER,
    NONE
}

/**
 * 跨平台不可变网络状态快照。
 */
data class NetworkStatus(
    val availability: NetworkAvailability = NetworkAvailability.ONLINE,
    val transport: NetworkTransport = NetworkTransport.OTHER,
    val isMetered: Boolean = false,
    val isWeakNetwork: Boolean = false
) {
    /** 当前是否明确无活跃网络连接。 */
    val isOffline: Boolean
        get() = availability == NetworkAvailability.OFFLINE

    /** 当前是否已验证可正常访问互联网。 */
    val isOnline: Boolean
        get() = availability == NetworkAvailability.ONLINE

    /** 当前是否存在断网、未验证或需认证等连通性异常。 */
    val hasConnectivityIssue: Boolean
        get() = availability != NetworkAvailability.ONLINE

    companion object {
        /** 未接入平台监控或回退兜底时的默认乐观在线状态。 */
        val UNKNOWN_ONLINE: NetworkStatus = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.OTHER,
            isMetered = false,
            isWeakNetwork = false
        )

        /** 明确离线状态常量。 */
        val OFFLINE: NetworkStatus = NetworkStatus(
            availability = NetworkAvailability.OFFLINE,
            transport = NetworkTransport.NONE,
            isMetered = false,
            isWeakNetwork = false
        )
    }
}
