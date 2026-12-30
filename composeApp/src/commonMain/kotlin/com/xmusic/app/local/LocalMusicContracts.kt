package com.xmusic.app.local

import com.xmusic.core.model.LocalSafFolder
import com.xmusic.core.model.LocalScanSettings
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.Track

/**
 * 单次本地音乐扫描结果。
 */
data class LocalScanResult(
    val entries: List<LocalTrackEntry>,
    val updatedSafFolders: List<LocalSafFolder>,
    val errorMessage: String? = null
)

/**
 * 跨平台本地音乐扫描与资源读取接口（Android 由 MediaStore + SAF 实现）。
 */
interface LocalMusicScanner {
    suspend fun scan(
        settings: LocalScanSettings,
        hasMediaStorePermission: Boolean,
        previousEntries: List<LocalTrackEntry> = emptyList()
    ): LocalScanResult

    suspend fun isUriReadable(track: Track): Boolean

    suspend fun loadLocalLyric(track: Track): String?

    suspend fun loadOrExtractCoverUri(track: Track): String?

    fun releaseSafPermission(uri: String) = Unit
}

/**
 * 本地音乐配置与扫描索引持久化接口。
 */
interface LocalMusicStorage {
    fun loadSettings(): LocalScanSettings
    fun saveSettings(settings: LocalScanSettings)
    fun loadCachedEntries(): List<LocalTrackEntry>
    fun saveCachedEntries(entries: List<LocalTrackEntry>)
    fun loadLastScanEpochMs(): Long
    fun saveLastScanEpochMs(epochMs: Long)
    fun loadPermissionAskedBefore(): Boolean
    fun savePermissionAskedBefore(asked: Boolean)
}

/**
 * 默认空实现，便于纯 JVM 单元测试与非 Android 目标编译。
 */
object NoOpLocalMusicScanner : LocalMusicScanner {
    override suspend fun scan(
        settings: LocalScanSettings,
        hasMediaStorePermission: Boolean,
        previousEntries: List<LocalTrackEntry>
    ): LocalScanResult = LocalScanResult(emptyList(), settings.safFolders)

    override suspend fun isUriReadable(track: Track): Boolean = true

    override suspend fun loadLocalLyric(track: Track): String? = null

    override suspend fun loadOrExtractCoverUri(track: Track): String? = null
}

object NoOpLocalMusicStorage : LocalMusicStorage {
    override fun loadSettings(): LocalScanSettings = LocalScanSettings()
    override fun saveSettings(settings: LocalScanSettings) = Unit
    override fun loadCachedEntries(): List<LocalTrackEntry> = emptyList()
    override fun saveCachedEntries(entries: List<LocalTrackEntry>) = Unit
    override fun loadLastScanEpochMs(): Long = 0L
    override fun saveLastScanEpochMs(epochMs: Long) = Unit
    override fun loadPermissionAskedBefore(): Boolean = false
    override fun savePermissionAskedBefore(asked: Boolean) = Unit
}
