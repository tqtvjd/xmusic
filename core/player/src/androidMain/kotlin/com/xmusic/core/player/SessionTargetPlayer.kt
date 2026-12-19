package com.xmusic.core.player

import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture

/** 只向会话投影选中的曲目。实际播放器不接收临时链接，也不能播放上一个资源。 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SessionTargetPlayer(private val audio: Player) : ForwardingSimpleBasePlayer(audio) {
    private var target: PlaybackTarget? = null

    fun show(value: PlaybackTarget?) {
        if (target == value) return
        target = value
        if (value != null) audio.pause()
        invalidateState()
    }

    override fun getState(): State {
        val actual = super.getState()
        val pending = target ?: return actual
        val track = pending.track
        val metadata = buildTrackMediaMetadata(track)
        val item = MediaItem.Builder().setMediaId(track.id).setMediaMetadata(metadata).build()
        val data = MediaItemData.Builder("pending:" + track.id)
            .setMediaItem(item)
            .setMediaMetadata(metadata)
            .apply { if (track.durationMs > 0) setDurationUs(track.durationMs * 1000L) }
            .build()
        return actual.buildUpon()
            .setPlaylist(listOf(data))
            .setCurrentMediaItemIndex(0)
            .setPlayerError(null)
            .setPlayWhenReady(!pending.failed, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(if (pending.failed) Player.STATE_IDLE else Player.STATE_BUFFERING)
            .setIsLoading(!pending.failed)
            .setContentPositionMs(pending.positionMs)
            .setContentBufferedPositionMs { pending.positionMs }
            .setTotalBufferedDurationMs { 0L }
            .build()
    }

    override fun handleSetMediaItems(
        mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long
    ): ListenableFuture<*> {
        target = null
        return super.handleSetMediaItems(mediaItems, startIndex, startPositionMs)
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        val pending = target
        if (playWhenReady && pending != null) {
            if (pending.failed) pending.retry()
            return com.google.common.util.concurrent.Futures.immediateVoidFuture()
        }
        return super.handleSetPlayWhenReady(playWhenReady)
    }
}
