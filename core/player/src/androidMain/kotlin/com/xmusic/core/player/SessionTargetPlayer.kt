package com.xmusic.core.player

import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture

internal const val INTERNAL_PLAYBACK = "com.xmusic.app.INTERNAL_PLAYBACK"

/** 只向会话投影选中的曲目。实际播放器不接收临时链接，也不能播放上一个资源。 */
@androidx.annotation.OptIn(UnstableApi::class)
internal class SessionTargetPlayer(private val audio: Player) : ForwardingSimpleBasePlayer(audio) {
    private var target: PlaybackTarget? = null

    private val bridge get() = XMusicPlaybackService.MediaActionBridge
    private var resumeId: String? = null

    fun refresh() = invalidateState()

    fun consumeResume(play: Boolean): Boolean {
        val id = resumeId ?: return false
        resumeId = null
        return play && id == audio.currentMediaItem?.mediaId
    }

    fun show(value: PlaybackTarget?) {
        if (target == value) return
        target = value
        resumeId = null
        if (value != null) {
            audio.pause()
            val next = audio.currentMediaItemIndex + 1
            if (next in 1 until audio.mediaItemCount) audio.removeMediaItems(next, audio.mediaItemCount)
        }
        invalidateState()
    }

    override fun getState(): State {
        val base = super.getState()
        val actions = bridge.controls?.actions?.invoke()
        val commands = base.availableCommands.buildUpon().apply {
            val next = intArrayOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            val previous = intArrayOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            if (actions?.next == true) addAll(*next) else removeAll(*next)
            if (actions?.previous == true) addAll(*previous) else removeAll(*previous)
        }.build()
        val actual = base.buildUpon().setAvailableCommands(commands).build()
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
        val id = mediaItems.getOrNull(startIndex.coerceAtLeast(0))?.mediaId
        val resume = bridge.resume?.takeIf { it.mediaId == id }
        resumeId = null
        if (resume != null) {
            bridge.resume = null
            if (!resume.accept()) return com.google.common.util.concurrent.Futures.immediateVoidFuture()
            resumeId = id
        } else if (id != bridge.expectedWindow && (target != null || id?.startsWith("xm-load:") == true)) {
            return com.google.common.util.concurrent.Futures.immediateVoidFuture()
        }
        bridge.expectedWindow = null
        bridge.pending = null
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
