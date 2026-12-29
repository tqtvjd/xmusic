package com.xmusic.core.designsystem.component

import android.os.Trace

internal actual fun beginSceneTrace(name: String) = Trace.beginSection(name)
internal actual fun endSceneTrace() = Trace.endSection()
