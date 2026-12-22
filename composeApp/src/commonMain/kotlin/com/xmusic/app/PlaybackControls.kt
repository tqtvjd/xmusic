package com.xmusic.app

import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.favoriteTrackKey
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.nextMode
import com.xmusic.core.player.awaitStartResult
import com.xmusic.core.player.StartResult

/** 在应用主线程协调播控。仅修改快照或收藏时无需实例化 Media3。 */
internal class PlaybackControls(
    private val storage: UserPreferencesStorage,
    private val preferences: UserPreferencesViewModel
) {
    val categories get() = preferences.favoriteCategories
    var active: AudioPlayerController? = null
        private set

    fun attach(controller: AudioPlayerController) {
        active = controller
    }

    fun snapshot(): PlaybackSnapshot? =
        active?.takeIf { it.state.value.queue.isNotEmpty() }?.captureSnapshot()
            ?: storage.loadPlaybackSnapshot()

    fun restoreIfEmpty(controller: AudioPlayerController) {
        if (controller.state.value.queue.isEmpty()) {
            storage.loadPlaybackSnapshot()?.let { controller.restoreSnapshot(it, autoPlay = false) }
        }
    }

    fun cycleMode() {
        val controller = active
        if (controller != null && controller.state.value.queue.isNotEmpty()) {
            controller.cyclePlaybackMode()
        } else {
            storage.withRestoreLock {
                storage.loadPlaybackSnapshot()?.let {
                    storage.savePlaybackSnapshot(it.copy(playbackMode = it.playbackMode.nextMode))
                }
            }
        }
    }

    fun currentTrack(): Track? {
        val snapshot = snapshot() ?: return null
        return snapshot.queue.getOrNull(snapshot.currentIndex) ?: snapshot.queue.firstOrNull()
    }

    fun isCurrentTrackFavorite(): Boolean {
        val track = currentTrack() ?: return false
        return categories.value.containsDefaultFavorite(track)
    }

    fun toggleCurrentTrackFavorite(): Boolean {
        val track = currentTrack() ?: return false
        preferences.toggleFavorite(track)
        return categories.value.containsDefaultFavorite(track)
    }

    fun toggleFavorite(track: Track) = toggleFavorite(track.favoriteTrackKey())

    /** 桌面旧按钮或页面旧回调只能操作当时展示的歌曲。 */
    fun toggleFavorite(expected: FavoriteTrackKey?) {
        val track = currentTrack() ?: return
        if (expected == null || track.favoriteTrackKey() == expected) preferences.toggleFavorite(track)
    }

    enum class Action { TOGGLE, PLAY, PAUSE, PREVIOUS, NEXT }

    fun dispatch(action: Action, target: AudioPlayerController? = active) {
        val controller = target ?: return
        when (action) {
            Action.TOGGLE -> controller.togglePlayPause()
            Action.PLAY -> controller.resumeCurrentTrack()
            Action.PAUSE -> controller.pause()
            Action.PREVIOUS -> controller.skipToPrevious()
            Action.NEXT -> controller.skipToNext()
        }
    }

    fun seekTo(positionMs: Long, target: AudioPlayerController? = active) {
        target?.seekTo(positionMs)
    }

    /** 服务入口只等待自己发起的请求，不能因旧请求超时中断新的播放。 */
    suspend fun dispatchAndAwaitStart(
        controller: AudioPlayerController,
        action: Action
    ): StartResult {
        if (controller.state.value.currentTrack == null) return StartResult.FAILED
        return controller.awaitStartResult { dispatch(action, controller) }
    }
}
