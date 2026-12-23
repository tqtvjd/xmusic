package com.xmusic.core.player

/**
 * 测试辅助：等待播放命令进入 [com.xmusic.core.model.PlaybackStatus.PLAYING]。
 */
suspend fun AudioPlayerController.awaitPlaybackStart(start: () -> Unit): Boolean =
    awaitStartResult(start) == StartResult.PLAYING
