package com.xmusic.core.designsystem.component

/** 仅输出固定的绘制阶段名，方便将烟花与整页帧时间关联。 */
internal expect fun beginSceneTrace(name: String)
internal expect fun endSceneTrace()
