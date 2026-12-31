package com.xmusic.app.storage

import android.content.Context
import coil3.SingletonImageLoader
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.XMusicPlaybackService
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android 端统一缓存门面实现：统一统计并清理音频分片缓存、Coil 图片缓存与媒体元数据缓存。
 */
class AndroidAppCacheCoordinator(
    context: Context,
    private val audioCacheManager: AudioCacheManager,
    private val metadataCacheStorage: AndroidMediaMetadataCacheStorage,
    private val sourceRepository: MusicSourceRepository,
    private val songListCacheStorage: AndroidSongListCacheStorage,
    private val leaderboardCacheStorage: AndroidLeaderboardCacheStorage
) : AppCacheCoordinator {
    private val appContext = context.applicationContext
    private val imageCacheDir = File(appContext.cacheDir, IMAGE_CACHE_DIR_NAME)

    override suspend fun findTrack(platform: MusicPlatform, songMid: String) =
        sourceRepository.trackById(platform, songMid)

    override suspend fun getCacheUsage(): CacheUsageSnapshot {
        val audioBytes = audioCacheManager.getCacheSizeBytes()
        val metadataBytes = metadataCacheStorage.getCacheSizeBytes()
        val discoverBytes = withContext(Dispatchers.IO) {
            songListCacheStorage.getCacheSizeBytes() + leaderboardCacheStorage.getCacheSizeBytes()
        }
        val imageBytes = withContext(Dispatchers.IO) { directorySizeBytes(imageCacheDir) }
        return CacheUsageSnapshot(
            audioBytes = audioBytes.coerceAtLeast(0L),
            otherBytes = (metadataBytes + discoverBytes + imageBytes).coerceAtLeast(0L)
        )
    }

    override suspend fun updateMaxAudioCacheSizeBytes(maxBytes: Long) {
        audioCacheManager.updateMaxCacheSizeBytes(maxBytes)
    }

    override suspend fun clearAllCaches() {
        audioCacheManager.clearCache()
        clearSupportingCaches()
    }

    override suspend fun clearOtherCaches() {
        audioCacheManager.clearIncomplete()
        clearSupportingCaches()
    }

    private suspend fun clearSupportingCaches() {
        metadataCacheStorage.clearAll()
        withContext(Dispatchers.IO) {
            songListCacheStorage.clearAll()
            leaderboardCacheStorage.clearAll()
        }
        sourceRepository.clearMetadataMemoryCache()
        XMusicPlaybackService.clearArtworkCache()
        withContext(Dispatchers.IO) {
            runCatching {
                // 仅通过 Coil DiskCache.clear() 清理，禁止 deleteRecursively() 破坏运行中 DiskLruCache 的目录与 journal。
                val imageLoader = SingletonImageLoader.get(appContext)
                imageLoader.memoryCache?.clear()
                imageLoader.diskCache?.clear()
            }
        }
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    companion object {
        const val IMAGE_CACHE_DIR_NAME = "image_cache"
        const val IMAGE_DISK_CACHE_MAX_BYTES = 100L * 1024L * 1024L
    }
}
