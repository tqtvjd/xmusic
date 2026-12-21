package com.xmusic.core.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track

/**
 * 播放链接解析器接口（用于解耦播放器核心与音源脚本解析层）。
 */
fun interface PlayUrlResolver {
    suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<ResolvedMusicUrl>

    /** 支持显式控制是否允许音质回退；仅实现单方法的调用方默认委托至原方法。 */
    suspend fun resolve(
        track: Track,
        preferredQuality: AudioQuality,
        allowFallback: Boolean
    ): AppResult<ResolvedMusicUrl> = resolve(track, preferredQuality)
}
