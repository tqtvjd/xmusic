package com.xmusic.core.script

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ResolvedScriptLyric
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptUpdateAlert
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

const val DEFAULT_SCRIPT_INIT_TIMEOUT_MS: Long = 5_000L
const val DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS: Long = 15_000L

/**
 * 脚本实际调用到暂不支持的 LX 宿主 API 时的探测记录（仅含脱敏元信息）。
 */
data class LxUnsupportedApiInvocation(
    val api: String,
    val scriptName: String,
    val scriptVersion: String = "",
    val detail: String = ""
)

/**
 * LX 自定义音源脚本沙箱引擎接口。
 */
interface LxScriptEngine {
    val currentInitResult: ScriptInitResult?

    /**
     * 当前已就绪运行实例的进程内代次。加载中、初始化失败或关闭时为空；
     * 重新加载同一脚本时也分配新的代次。未提供代次的实现可解析播放地址，但不参与缓存。
     */
    val currentSessionGeneration: Long?
        get() = null

    /**
     * 当前运行会话是否已实际观测到单次解析向多上游/多线路发起扇出请求。
     */
    val hasObservedMultiUpstreamFanout: Boolean
        get() = false

    /**
     * 当前引擎的只读诊断快照：初始化耗时、失败阶段与首行原因、
     * 最近一次播放地址解析耗时以及已注册能力列表。未提供诊断能力的实现返回空快照。
     */
    val diagnostics: LxScriptDiagnostics
        get() = LxScriptDiagnostics()

    /** 当前脚本诊断的变更，包含初始化和播放地址解析结果。 */
    val diagnosticsUpdates: Flow<LxScriptDiagnostics>
        get() = emptyFlow()

    /** 脚本运行期间发送的更新提示事件流（单次会话最多触发一次）。 */
    val updateAlerts: Flow<ScriptUpdateAlert>
        get() = emptyFlow()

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
     * 通过已初始化的脚本解析指定歌曲的歌词（需脚本声明 `lyric` 能力）。
     */
    suspend fun resolveLyric(
        track: Track,
        timeoutMs: Long = DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS
    ): AppResult<ResolvedScriptLyric> =
        AppResult.Failure(AppError.UnsupportedAction("当前脚本引擎不支持歌词解析"))

    /**
     * 通过已初始化的脚本解析指定歌曲的封面图 URL（需脚本声明 `pic` 能力）。
     */
    suspend fun resolvePic(
        track: Track,
        timeoutMs: Long = DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS
    ): AppResult<String> =
        AppResult.Failure(AppError.UnsupportedAction("当前脚本引擎不支持封面解析"))

    /**
     * 在独立沙箱中对单个音源脚本做健康检查：先初始化，再按需解析一首样例歌曲。
     * 检查过程不影响当前已加载的脚本实例。未提供检查能力的实现返回不支持错误。
     */
    suspend fun healthCheck(
        rawScript: String,
        scriptId: String = "default",
        sampleTracks: List<Track> = emptyList(),
        initTimeoutMs: Long = DEFAULT_SCRIPT_INIT_TIMEOUT_MS,
        requestTimeoutMs: Long = DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS
    ): AppResult<LxScriptHealthReport> =
        AppResult.Failure(AppError.UnsupportedAction("当前脚本引擎不支持健康检查"))

    /**
     * 释放底层 JS 引擎资源。
     */
    fun close()
}
