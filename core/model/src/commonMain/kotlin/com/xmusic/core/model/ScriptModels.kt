package com.xmusic.core.model

import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.minutes

/** 在线地址缓存和暂停续播共用的复用期限，实际有效期由音源决定。 */
val PLAY_URL_TTL = 15.minutes

/**
 * 自定义音源脚本头部元信息。
 */
@Serializable
data class ScriptMeta(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String = "",
    val author: String = "",
    val homepage: String = "",
    val rawScript: String = ""
)

/**
 * 自定义源声明支持的单个平台能力。
 */
@Serializable
data class ScriptSourceCapability(
    val platformId: String,
    val name: String,
    val type: String = "music",
    val actions: List<String> = emptyList(),
    val qualities: List<String> = emptyList()
)

/**
 * 脚本初始化完成后的能力注册结果。
 */
@Serializable
data class ScriptInitResult(
    val meta: ScriptMeta,
    val sources: Map<String, ScriptSourceCapability>,
    val openDevTools: Boolean = false
)

/**
 * 脚本解析出来的音频播放直链结果。
 */
@Serializable
data class ResolvedMusicUrl(
    val url: String,
    val quality: AudioQuality,
    val platform: MusicPlatform,
    val headers: Map<String, String> = emptyMap()
)

/**
 * 自定义音源脚本主动发送的更新提示事件（`EVENT_NAMES.updateAlert`）。
 */
@Serializable
data class ScriptUpdateAlert(
    val scriptId: String,
    val scriptName: String,
    val log: String,
    val updateUrl: String? = null
)

/**
 * 自定义音源脚本通过 `lyric` 动作返回的原始歌词文本集合。
 */
@Serializable
data class ResolvedScriptLyric(
    val lyric: String = "",
    val tlyric: String = "",
    val rlyric: String = "",
    val lxlyric: String = ""
) {
    fun isEmpty(): Boolean = lyric.isBlank() && lxlyric.isBlank()
}
