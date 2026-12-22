package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.SongListItem
import com.xmusic.feature.discover.DiscoverCacheEntry
import com.xmusic.feature.discover.SongListCacheStorage
import com.xmusic.feature.discover.currentEpochMillis

/**
 * Android 端歌单广场本地缓存持久化实现。
 */
class AndroidSongListCacheStorage(
    context: Context,
    logger: AppLogger
) : SongListCacheStorage {
    private val delegate = AndroidDiscoverCacheStorage(
        context = context,
        prefsName = "xmusic_songlist_cache",
        tag = "AndroidSongListCache",
        label = "歌单",
        itemSerializer = SongListItem.serializer(),
        logger = logger
    )

    override fun loadEntry(key: String): DiscoverCacheEntry<SongListItem>? = delegate.loadEntry(key)

    override fun saveEntry(key: String, items: List<SongListItem>, savedAtEpochMs: Long) =
        delegate.saveEntry(key, items, savedAtEpochMs)

    override fun load(key: String): List<SongListItem> = loadEntry(key)?.items.orEmpty()

    override fun save(key: String, items: List<SongListItem>) = saveEntry(key, items, currentEpochMillis())

    fun getCacheSizeBytes(): Long = delegate.getCacheSizeBytes()

    fun clearAll() = delegate.clearAll()
}
