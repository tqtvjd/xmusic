package com.xmusic.core.script

/**
 * 音源脚本冷启动与按需恢复契约。
 *
 * 供播控解析层（如 `PlayUrlResolver`）在后台或冷启动播放时确保已保存的激活脚本已加载，
 * 避免底层播放链路反向依赖 UI 层的 `SourceViewModel`。
 */
fun interface ScriptBootstrapper {
    /**
     * 确保当前激活的自定义音源脚本已在引擎中就绪。
     *
     * @return 当前存在可用的已激活脚本返回 `true`，否则返回 `false`。
     */
    suspend fun ensureReady(): Boolean
}
