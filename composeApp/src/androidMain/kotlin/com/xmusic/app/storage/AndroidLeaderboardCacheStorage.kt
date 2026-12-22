package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.Track
import com.xmusic.feature.discover.DiscoverCacheEntry
import com.xmusic.feature.discover.LeaderboardCacheStorage
import com.xmusic.feature.discover.currentEpochMillis

/**
 * Android 端排行榜曲目列表本地缓存持久化实现。
 */
class AndroidLeaderboardCacheStorage(
    context: Context,
    logger: AppLogger
) : LeaderboardCacheStorage {
    private val delegate = AndroidDiscoverCacheStorage(
        context = context,
        prefsName = "xmusic_leaderboard_cache",
        tag = "AndroidLeaderboardCache",
        label = "排行榜",
        itemSerializer = Track.serializer(),
        logger = logger
    )

    override fun loadEntry(key: String): DiscoverCacheEntry<Track>? = delegate.loadEntry(key)

    override fun saveEntry(key: String, tracks: List<Track>, savedAtEpochMs: Long) =
        delegate.saveEntry(key, tracks, savedAtEpochMs)

    override fun load(key: String): List<Track> = loadEntry(key)?.items.orEmpty()

    override fun save(key: String, tracks: List<Track>) = saveEntry(key, tracks, currentEpochMillis())

    fun getCacheSizeBytes(): Long = delegate.getCacheSizeBytes()

    fun clearAll() = delegate.clearAll()
}
