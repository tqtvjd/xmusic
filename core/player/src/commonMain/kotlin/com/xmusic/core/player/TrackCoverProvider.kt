package com.xmusic.core.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * 跨平台歌曲封面补全提供者。
 *
 * 由播控层（`core:player`）在切歌、预置切入或恢复快照时统一调用，
 * 使 App UI、系统通知栏与桌面小组件在后台冷启动场景下也能自动补全封面。
 */
fun interface TrackCoverProvider {
    /**
     * 获取歌曲封面地址；若存在过期缓存可先通过 [onStale] 回调立即展示，再返回最新结果。
     */
    suspend fun resolveCover(track: Track, onStale: (String) -> Unit): AppResult<String>
}

/**
 * 播控层封面补全协作者：只在 [PlaybackCoordinator] 串行线程内管理状态与取消旧请求。
 */
internal class TrackCoverEnricher(
    private val provider: TrackCoverProvider,
    private val scope: CoroutineScope,
    private val session: PlaybackCoordinator,
    private val onResolved: (Track, String) -> Unit
) {
    private var currentTrackKey: String? = null
    private var resolvedCoverUrl: String? = null
    private var coverJob: Job? = null

    fun onTrackChanged(track: Track?) {
        val trackKey = track?.coverEnrichKey()
        if (track == null) {
            currentTrackKey = null
            resolvedCoverUrl = null
            coverJob?.cancel()
            coverJob = null
            return
        }
        // 仅当同一曲目已有在途请求或已成功解析出封面时跳过；若上次失败则允许下次起播/切入时重试。
        if (trackKey == currentTrackKey && (coverJob?.isActive == true || resolvedCoverUrl != null)) {
            return
        }
        currentTrackKey = trackKey
        coverJob?.cancel()
        coverJob = null
        resolvedCoverUrl = null
        if (!track.coverUrl.isNullOrBlank() && !track.coverResolvedByRepository) {
            return
        }
        coverJob = scope.launch {
            val result = provider.resolveCover(track) { staleCover ->
                val normalized = staleCover.trim()
                if (normalized.isNotEmpty()) {
                    session.dispatch {
                        if (currentTrackKey == trackKey && normalized != resolvedCoverUrl) {
                            resolvedCoverUrl = normalized
                            onResolved(track, normalized)
                        }
                    }
                }
            }
            ensureActive()
            if (result !is AppResult.Success) return@launch
            val coverUrl = result.data.trim()
            if (coverUrl.isEmpty()) return@launch
            session.dispatch {
                if (currentTrackKey == trackKey && coverUrl != resolvedCoverUrl) {
                    resolvedCoverUrl = coverUrl
                    onResolved(track, coverUrl)
                }
            }
        }
    }

    fun cancel() {
        coverJob?.cancel()
        coverJob = null
        currentTrackKey = null
        resolvedCoverUrl = null
    }
}

private fun Track.coverEnrichKey(): String = "${platform.id}:$id"
