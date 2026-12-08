package com.xmusic.core.script

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track

const val DEFAULT_SCRIPT_INIT_TIMEOUT_MS: Long = 5_000L
const val DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS: Long = 15_000L

/**
 * LX 自定义音源脚本沙箱引擎接口。
 */
interface LxScriptEngine {
    val currentInitResult: ScriptInitResult?

    /**
     * 加载并初始化一段 LX 自定义音源 JS 脚本，等待其触发 EVENT_NAMES.inited 事件。
     */
    suspend fun loadScript(
        rawScript: String,
        scriptId: String = "default",
        initTimeoutMs: Long = DEFAULT_SCRIPT_INIT_TIMEOUT_MS
    ): AppResult<ScriptInitResult>

    /**
     * 通过已初始化的脚本解析指定歌曲与目标音质的播放直链。
     */
    suspend fun resolveMusicUrl(
        track: Track,
        quality: AudioQuality,
        timeoutMs: Long = DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS
    ): AppResult<ResolvedMusicUrl>

    /**
     * 释放底层 JS 引擎资源。
     */
    fun close()
}
