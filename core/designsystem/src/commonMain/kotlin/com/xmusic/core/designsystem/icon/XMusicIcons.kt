package com.xmusic.core.designsystem.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 应用使用的 24 × 24 矢量图标，沿用 HTML 原型中的路径。
 * 原型未单独绘制的图标沿用原有 Material Icons 路径（Apache-2.0）。
 */
object XMusicIcons {
    val PlaybackWarning: ImageVector by lazy {
        icon(
            "PlaybackWarning",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M12 7.5v5m0 3.5h.01", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val SourceImport: ImageVector by lazy {
        icon(
            "SourceImport",
            Shape("M12 4v10M8 10.5l4 4 4-4M5 16.5v2A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5v-2", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val Add: ImageVector by lazy {
        icon(
            "Add",
            Shape("M12 6v12M6 12h12", fillAlpha = 0f, strokeWidth = 2.1f)
        )
    }

    val Power: ImageVector by lazy {
        icon(
            "Power",
            Shape("M12 3v9M6 6a9 9 0 1 0 12 0", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val Agreement: ImageVector by lazy {
        icon(
            "Agreement",
            Shape(
                """
                M6.5 3.5h7.2L18.5 8v12.5a1.5 1.5 0 0 1 -1.5 1.5h-10a1.5 1.5 0 0 1 -1.5 -1.5v-15a1.5 1.5 0 0 1 1.5
                -1.5Z
                """.trimIndent(),
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape("M13.5 3.8V8h4.2", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M9 12h6M9 15.5h6", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val ArrowBack: ImageVector by lazy {
        icon(
            "ArrowBack",
            Shape("M15 6l-6 6 6 6", fillAlpha = 0f, strokeWidth = 2.2f),
            autoMirror = true
        )
    }

    /** 睡眠定时入口，圆头描边 2.05 与全屏播放页顶栏视觉粗细对齐。 */
    val Alarm: ImageVector by lazy {
        icon(
            "Alarm",
            Shape("M3.5 13.9a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0Z", 0f, 2.05f),
            Shape("M12 8.5V13.9H15.6M2.8 7 6 3.8M18 3.8 21.2 7", 0f, 2.05f)
        )
    }

    val ListeningWave: ImageVector by lazy {
        icon("ListeningWave", Shape("M2 10v4M6 6v12M10 3v18M14 8v8M18 5v14M22 10v4", 0f, 2.6f))
    }

    val AutoUpdate: ImageVector by lazy {
        icon("AutoUpdate", Shape("M20 9a8.5 8.5 0 1 0 0 6M20 4v5h-5M12 8v4l3 2", 0f, 1.8f))
    }

    val Check: ImageVector by lazy {
        icon(
            "Check",
            Shape(
                """
                M9 16.17L5.53 12.7c-0.39 -0.39 -1.02 -0.39 -1.41 0c-0.39 0.39 -0.39 1.02 0 1.41l4.18 4.18c0.39 0.39 1.02
                0.39 1.41 0L20.29 7.71c0.39 -0.39 0.39 -1.02 0 -1.41c-0.39 -0.39 -1.02 -0.39 -1.41 0L9 16.17Z
                """.trimIndent()
            )
        )
    }

    val Close: ImageVector by lazy {
        icon(
            "Close",
            Shape("M6.5 6.5l11 11M17.5 6.5l-11 11", fillAlpha = 0f, strokeWidth = 2.2f)
        )
    }

    val VerifiedManifest: ImageVector by lazy {
        icon(
            "VerifiedManifest",
            Shape("M12 2L4 5v6q0 7 8 11 8-4 8-11V5Z M8 11l3 3 5-5", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val BackupTransfer: ImageVector by lazy {
        icon(
            "BackupTransfer",
            Shape(
                "M5.5 4.2h13a2 2 0 0 1 2 2v11.6a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2V6.2a2 2 0 0 1 2-2Z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape("M7.4 11.1l2.7-2.6v7", fillAlpha = 0f, strokeWidth = 1.65f),
            Shape("M13.9 8.5v7l2.7-2.6", fillAlpha = 0f, strokeWidth = 1.65f)
        )
    }

    val AudioOffload: ImageVector by lazy {
        icon(
            "AudioOffload",
            Shape("M6 6h10a3.5 3.5 0 0 1 3.5 3.5v5A3.5 3.5 0 0 1 16 18H6a3.5 3.5 0 0 1-3.5-3.5v-5A3.5 3.5 0 0 1 6 6Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M22 10.5v3M6.5 12h2l2-3 1.5 6 1.5-3h2", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val AutoSwitchSource: ImageVector by lazy {
        icon(
            "AutoSwitchSource",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M8.2 10.2h7.6l-2.6-2.4", fillAlpha = 0f, strokeWidth = 1.65f),
            Shape("M15.8 13.8H8.2l2.6 2.4", fillAlpha = 0f, strokeWidth = 1.65f)
        )
    }

    val SwitchSource: ImageVector by lazy {
        icon(
            "SwitchSource",
            Shape("M4 9.2h16l-3.6-3.6M20 14.8H4l3.6 3.6", 0f, 2.15f)
        )
    }

    val ImportLink: ImageVector by lazy {
        icon(
            "ImportLink",
            Shape(
                "M10 13a5 5 0 0 0 7.07 0l2.12-2.12a5 5 0 0 0-7.07-7.07L10.9 5",
                fillAlpha = 0f,
                strokeWidth = 2f
            ),
            Shape(
                "M14 11a5 5 0 0 0-7.07 0L4.8 13.12a5 5 0 0 0 7.07 7.07L13.1 19",
                fillAlpha = 0f,
                strokeWidth = 2f
            )
        )
    }

    val DesktopWidget: ImageVector by lazy {
        icon(
            "DesktopWidget",
            Shape(
                "M5.8 3.5h12.4a2.3 2.3 0 0 1 2.3 2.3v12.4a2.3 2.3 0 0 1-2.3 2.3H5.8a2.3 2.3 0 0 1-2.3-2.3V5.8a2.3 2.3 0 0 1 2.3-2.3Z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape(
                "M6.8 8.2h4.4a0.8 0.8 0 0 1 0.8 0.8v4.4a0.8 0.8 0 0 1-0.8 0.8H6.8a0.8 0.8 0 0 1-0.8-0.8V9a0.8 0.8 0 0 1 0.8-0.8Z",
                fillAlpha = 0f,
                strokeWidth = 1.7f
            ),
            Shape("M14.5 9.6h3M14.5 12.8h2.2M6.8 17.2h10.4", fillAlpha = 0f, strokeWidth = 1.7f)
        )
    }

    val DesktopLyric: ImageVector by lazy {
        icon(
            "DesktopLyric",
            Shape(
                "M6.3 3.5h11.4a2.8 2.8 0 0 1 2.8 2.8v11.4a2.8 2.8 0 0 1-2.8 2.8H6.3a2.8 2.8 0 0 1-2.8-2.8V6.3a2.8 2.8 0 0 1 2.8-2.8Z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape("M7.2 8.8h5.8M7.2 12.6h3.2", fillAlpha = 0f, strokeWidth = 1.7f),
            Shape("M15.8 15.6a2 2 0 1 1-4 0a2 2 0 1 1 4 0Z", fillAlpha = 0f, strokeWidth = 1.7f),
            Shape("M15.8 15.6V10.6h1.8", fillAlpha = 0f, strokeWidth = 1.7f)
        )
    }

    val BluetoothLyric: ImageVector by lazy {
        icon(
            "BluetoothLyric",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M8.8 9.2l6.2 5.6-3.2 2.8V6.4l3.2 2.8-6.2 5.6", fillAlpha = 0f, strokeWidth = 1.7f)
        )
    }

    val BackgroundProtection: ImageVector by lazy {
        icon(
            "BackgroundProtection",
            Shape(
                "M12 3.2l6.8 2.8v5.5c0 4.6-2.9 7.8-6.8 9.3-3.9-1.5-6.8-4.7-6.8-9.3V6L12 3.2Z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape("M9.1 12.1l2 2.1 4-4.2", fillAlpha = 0f, strokeWidth = 1.85f)
        )
    }

    val AudioEffects: ImageVector by lazy {
        icon(
            "AudioEffects",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M8 16.5v-3.2M8 9.7V7.5M12 16.5V12.5M12 8.9V7.5M16 16.5v-1.8M16 11.1V7.5", fillAlpha = 0f, strokeWidth = 1.85f),
            Shape("M6.5 11.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0Z"),
            Shape("M10.5 10.7a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0Z"),
            Shape("M14.5 12.9a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0-3 0Z")
        )
    }

    val PlaylistAdd: ImageVector by lazy {
        icon(
            "PlaylistAdd",
            Shape("M6.5 4h9A2.5 2.5 0 0 1 18 6.5v6.5M11.5 20H6.5A2.5 2.5 0 0 1 4 17.5v-11A2.5 2.5 0 0 1 6.5 4", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M8 9h6M8 13h4", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M14 17.5a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M17.5 16v3M16 17.5h3", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val SmartSkip: ImageVector by lazy {
        icon(
            "SmartSkip",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M8.6 9v6a.55.55 0 0 0 .85.46l4.4-3a.55.55 0 0 0 0-.92l-4.4-3a.55.55 0 0 0-.85.46Z"),
            Shape("M15.6 8.8v6.4", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val CheckUpdate: ImageVector by lazy {
        icon(
            "CheckUpdate",
            Shape("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0Z", fillAlpha = 0.14f, strokeWidth = 0f),
            Shape("M20 9.2a8.5 8.5 0 1 0 0 5.6M20 4.5v4.7h-4.7", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M12 8.2v7.4m-2.8-2.8 2.8 2.8 2.8-2.8", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val CloudDownload: ImageVector by lazy {
        icon(
            "CloudDownload",
            Shape("M6 19a5 5 0 0 1-.5-10A7 7 0 0 1 19 10a4.5 4.5 0 0 1-.5 9Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M12 10v6m-2.5-2.5L12 16l2.5-2.5", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val CloudSync: ImageVector by lazy {
        icon(
            "CloudSync",
            Shape("M6.2 19.5a4.5 4.5 0 0 1-.8-8.93 6.5 6.5 0 0 1 12.55-.48A4.71 4.71 0 0 1 18 19.5Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M7 12.2l3.1-2.1v6.3", fillAlpha = 0f, strokeWidth = 1.65f),
            Shape("M13.9 10.1v6.3l2.7-2.4", fillAlpha = 0f, strokeWidth = 1.65f)
        )
    }

    val CloudUpload: ImageVector by lazy {
        icon(
            "CloudUpload",
            Shape("M6 19a5 5 0 0 1-.5-10A7 7 0 0 1 19 10a4.5 4.5 0 0 1-.5 9Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M12 16v-6m-2.5 2.5L12 10l2.5 2.5", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val Code: ImageVector by lazy {
        icon(
            "Code",
            Shape("M8.5 8L4.5 12l4 4M15.5 8l4 4-4 4M13 6l-2 12", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val ReorderTracks: ImageVector by lazy {
        icon(
            "ReorderTracks",
            Shape("M7 20V4m-4 4 4-4 4 4m6-4v16m-4-4 4 4 4-4", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val SortLines: ImageVector by lazy {
        icon(
            "SortLines",
            Shape("M4 7h12M4 12h9M4 17h6", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M18 9v10M15 16l3 3 3-3", fillAlpha = 0f, strokeWidth = 2.1f)
        )
    }

    val AlbumDisc: ImageVector by lazy {
        icon(
            "AlbumDisc",
            Shape("M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0-17 0Z", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0Z", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val DeleteOutline: ImageVector by lazy {
        icon(
            "DeleteOutline",
            Shape("M4.5 7h15", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M9.5 4.2h5", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M6.8 7l.9 11.4a2 2 0 0 0 2 1.8h4.6a2 2 0 0 0 2-1.8L17.2 7", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M10.2 11.2v4.8M13.8 11.2v4.8", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val Edit: ImageVector by lazy {
        icon(
            "Edit",
            Shape(
                """
                M3 17.46v3.04c0 0.28 0.22 0.5 0.5 0.5h3.04c0.13 0 0.26 -0.05 0.35 -0.15L17.81 9.94l-3.75 -3.75L3.15
                17.1c-0.1 0.1 -0.15 0.22 -0.15 0.36ZM20.71 7.04c0.39 -0.39 0.39 -1.02 0 -1.41l-2.34 -2.34c-0.39 -0.39
                -1.02 -0.39 -1.41 0l-1.83 1.83l3.75 3.75l1.83 -1.83Z
                """.trimIndent()
            )
        )
    }

    val Extension: ImageVector by lazy {
        icon(
            "Extension",
            Shape(
                """
                M13 4.5a2 2 0 1 1 2.8 2.8l-.3.2H17a2.5 2.5 0 0 1 2.5 2.5v1.5a2 2 0 1 1 0 3.5V17a2.5 2.5 0 0 1-2.5
                2.5h-2a2 2 0 1 0-3.5 0H7A2.5 2.5 0 0 1 4.5 17v-2a2 2 0 1 1 0-3.5V10A2.5 2.5 0 0 1 7 7.5h1.5l-.2-.2a2 2 0
                1 1 2.8-2.8
                """.trimIndent(), fillAlpha = 0.14f, strokeWidth = 1.9f
            )
        )
    }

    val Favorite: ImageVector by lazy {
        icon(
            "Favorite",
            Shape(
                """
                M13.35 20.13c-0.76 0.69 -1.93 0.69 -2.69 -0.01l-0.11 -0.1C5.3 15.27 1.87 12.16 2 8.28c0.06 -1.7 0.93
                -3.33 2.34 -4.29c2.64 -1.8 5.9 -0.96 7.66 1.1c1.76 -2.06 5.02 -2.91 7.66 -1.1c1.41 0.96 2.28 2.59 2.34
                4.29c0.14 3.88 -3.3 6.99 -8.55 11.76l-0.1 0.09Z
                """.trimIndent()
            )
        )
    }

    const val HeartActionPath = "M19.5 12.572l-7.5 7.428-7.5-7.428A5 5 0 1 1 12 6.006a5 5 0 1 1 7.5 6.572z"

    val FavoriteBorder: ImageVector by lazy {
        icon(
            "FavoriteBorder",
            Shape(HeartActionPath, fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val FavoritesShortcut: ImageVector by lazy {
        icon(
            "FavoritesShortcut",
            Shape(
                "M12 20.2c-.3 0-.6-.1-.8-.3l-6.3-5.9a4.7 4.7 0 0 1 0-6.8 4.6 4.6 0 0 1 6.5 0l.6.6.6-.6" +
                    "a4.6 4.6 0 0 1 6.5 0 4.7 4.7 0 0 1 0 6.8l-6.3 5.9c-.2.2-.5.3-.8.3z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            )
        )
    }

    val FilterList: ImageVector by lazy {
        icon(
            "FilterList",
            Shape("M4 6h16l-6 7.5v5l-4 1.5v-6.5z", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val FolderOpen: ImageVector by lazy {
        icon(
            "FolderOpen",
            Shape(
                """
                M4 7a2.5 2.5 0 0 1 2.5-2.5h3.2l1.8 2h6A2.5 2.5 0 0 1 20 9v8a2.5 2.5 0 0 1-2.5 2.5h-11A2.5 2.5 0 0 1 4
                17V7z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            )
        )
    }

    val GraphicEq: ImageVector by lazy {
        icon(
            "GraphicEq",
            Shape(
                """
                M8 4.5h8a4.5 4.5 0 0 1 4.5 4.5v6a4.5 4.5 0 0 1 -4.5 4.5h-8a4.5 4.5 0 0 1 -4.5 -4.5v-6a4.5 4.5 0 0 1 4.5
                -4.5z
                """.trimIndent(), fillAlpha = 0.14f, strokeWidth = 1.9f
            ),
            Shape("M8 14.5v-5M12 15.8v-7.6M16 13.5v-3", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val Explore: ImageVector by lazy {
        icon(
            "Explore",
            Shape("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M17 7l-3 7-7 3 3-7Z")
        )
    }

    val GridView: ImageVector by lazy {
        icon(
            "GridView",
            Shape(
                """
                M6.2 4h2.6a2.2 2.2 0 0 1 2.2 2.2v2.6a2.2 2.2 0 0 1 -2.2 2.2h-2.6a2.2 2.2 0 0 1 -2.2 -2.2v-2.6a2.2 2.2 0 0
                1 2.2 -2.2z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            ),
            Shape(
                """
                M15.2 4h2.6a2.2 2.2 0 0 1 2.2 2.2v2.6a2.2 2.2 0 0 1 -2.2 2.2h-2.6a2.2 2.2 0 0 1 -2.2 -2.2v-2.6a2.2 2.2 0
                0 1 2.2 -2.2z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            ),
            Shape(
                """
                M6.2 13h2.6a2.2 2.2 0 0 1 2.2 2.2v2.6a2.2 2.2 0 0 1 -2.2 2.2h-2.6a2.2 2.2 0 0 1 -2.2 -2.2v-2.6a2.2 2.2 0
                0 1 2.2 -2.2z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            ),
            Shape(
                """
                M15.2 13h2.6a2.2 2.2 0 0 1 2.2 2.2v2.6a2.2 2.2 0 0 1 -2.2 2.2h-2.6a2.2 2.2 0 0 1 -2.2 -2.2v-2.6a2.2 2.2 0
                0 1 2.2 -2.2z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            )
        )
    }

    val Headphones: ImageVector by lazy {
        icon(
            "Headphones",
            Shape("M4.5 13.5v-1.5a7.5 7.5 0 0 1 15 0v1.5", fillAlpha = 0f, strokeWidth = 2.2f),
            Shape(
                """
                M5.25 13.5h0a1.75 1.75 0 0 1 1.75 1.75v2.5a1.75 1.75 0 0 1 -1.75 1.75h0a1.75 1.75 0 0 1 -1.75
                -1.75v-2.5a1.75 1.75 0 0 1 1.75 -1.75z
                """.trimIndent()
            ),
            Shape(
                """
                M18.75 13.5h0a1.75 1.75 0 0 1 1.75 1.75v2.5a1.75 1.75 0 0 1 -1.75 1.75h0a1.75 1.75 0 0 1 -1.75
                -1.75v-2.5a1.75 1.75 0 0 1 1.75 -1.75z
                """.trimIndent()
            )
        )
    }

    val History: ImageVector by lazy {
        icon(
            "History",
            Shape("M3.8 12a8.2 8.2 0 1 0 16.4 0a8.2 8.2 0 1 0 -16.4 0z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M12 8v4.2l2.8 1.8", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val Info: ImageVector by lazy {
        icon(
            "Info",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M12 11.2v5", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M10.9 8.2a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z")
        )
    }

    val KeyboardArrowDown: ImageVector by lazy {
        icon(
            "KeyboardArrowDown",
            Shape("M6 9l6 6 6-6", fillAlpha = 0f, strokeWidth = 2.4f)
        )
    }

    val KeyboardArrowRight: ImageVector by lazy {
        icon(
            "KeyboardArrowRight",
            Shape("M9.5 6.5l5.5 5.5-5.5 5.5", fillAlpha = 0f, strokeWidth = 2.2f),
            autoMirror = true
        )
    }

    val Leaderboard: ImageVector by lazy {
        icon(
            "Leaderboard",
            Shape(
                """
                M5.6 10.5h0a2.1 2.1 0 0 1 2.1 2.1v5.3a2.1 2.1 0 0 1 -2.1 2.1h0a2.1 2.1 0 0 1 -2.1 -2.1v-5.3a2.1 2.1 0 0 1
                2.1 -2.1z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            ),
            Shape(
                """
                M12 4h0a2.1 2.1 0 0 1 2.1 2.1v11.8a2.1 2.1 0 0 1 -2.1 2.1h0a2.1 2.1 0 0 1 -2.1 -2.1v-11.8a2.1 2.1 0 0 1
                2.1 -2.1z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            ),
            Shape(
                """
                M18.4 8h0a2.1 2.1 0 0 1 2.1 2.1v7.8a2.1 2.1 0 0 1 -2.1 2.1h0a2.1 2.1 0 0 1 -2.1 -2.1v-7.8a2.1 2.1 0 0 1
                2.1 -2.1z
                """.trimIndent(), fillAlpha = 0f, strokeWidth = 2f
            )
        )
    }

    val LibraryMusic: ImageVector by lazy {
        icon(
            "LibraryMusic",
            Shape(
                """
                M20 2L8 2c-1.1 0 -2 0.9 -2 2v12c0 1.1 0.9 2 2 2h12c1.1 0 2 -0.9 2 -2L22 4c0 -1.1 -0.9 -2 -2 -2ZM17
                7h-2v5.37c0 1.27 -0.9 2.44 -2.16 2.6c-1.69 0.23 -3.11 -1.25 -2.8 -2.95c0.2 -1.1 1.18 -1.95 2.3 -2.02c0.63
                -0.04 1.2 0.16 1.66 0.51L14 6c0 -0.55 0.45 -1 1 -1h2c0.55 0 1 0.45 1 1s-0.45 1 -1 1ZM3 6c-0.55 0 -1 0.45
                -1 1v13c0 1.1 0.9 2 2 2h13c0.55 0 1 -0.45 1 -1s-0.45 -1 -1 -1L5 20c-0.55 0 -1 -0.45 -1 -1L4 7c0 -0.55
                -0.45 -1 -1 -1Z
                """.trimIndent()
            )
        )
    }

    val Link: ImageVector get() = ImportLink

    /** 歌词左对齐：四条横线，后两条从左起排。 */
    val LyricAlignLeft: ImageVector by lazy {
        icon(
            "LyricAlignLeft",
            Shape("M3 5h18M3 10h12M3 15h18M3 20h12", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    /** 歌词居中：四条横线，后两条居中。 */
    val LyricAlignCenter: ImageVector by lazy {
        icon(
            "LyricAlignCenter",
            Shape("M3 5h18M6 10h12M3 15h18M6 20h12", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    /** 歌词右对齐：四条横线，后两条从右起排。 */
    val LyricAlignRight: ImageVector by lazy {
        icon(
            "LyricAlignRight",
            Shape("M3 5h18M9 10h12M3 15h18M9 20h12", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    /** 歌词偏移入口：波形调节图标。 */
    val LyricOffset: ImageVector by lazy {
        icon(
            "LyricOffset",
            Shape("M3 10v4m4-8v12m5-15v18m5-14v10m4-7v4", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val MoreVert: ImageVector by lazy {
        icon(
            "MoreVert",
            Shape(
                """
                M12 8c1.1 0 2 -0.9 2 -2s-0.9 -2 -2 -2s-2 0.9 -2 2s0.9 2 2 2ZM12 10c-1.1 0 -2 0.9 -2 2s0.9 2 2 2s2 -0.9 2
                -2s-0.9 -2 -2 -2ZM12 16c-1.1 0 -2 0.9 -2 2s0.9 2 2 2s2 -0.9 2 -2s-0.9 -2 -2 -2Z
                """.trimIndent()
            )
        )
    }

    val MusicNote: ImageVector by lazy {
        icon(
            "MusicNote",
            Shape("M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z")
        )
    }

    val Skin: ImageVector by lazy {
        icon(
            "Skin",
            Shape("M8 3 2 6l2 5 3-1v11h10V10l3 1 2-5-6-3a4 4 0 0 1-8 0Z", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val Palette: ImageVector by lazy {
        icon(
            "Palette",
            Shape(
                """
                M12 3a9 9 0 1 0 0 18c1.1 0 1.8-.7 1.8-1.6 0-.5-.2-.9-.4-1.3-.3-.4-.4-.7-.4-1.1 0-.9.7-1.6 1.6-1.6h1.9A4.5
                4.5 0 0 0 21 11c0-4.4-4-8-9-8z
                """.trimIndent(), fillAlpha = 0.14f, strokeWidth = 1.9f
            ),
            Shape("M7.3 10a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
            Shape("M10.8 7.5a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
            Shape("M14.6 10a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z"),
            Shape("M7.6 14.2a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0z")
        )
    }

    val Pause: ImageVector by lazy {
        icon(
            "Pause",
            Shape(
                """
                M8.1 5h0a2.1 2.1 0 0 1 2.1 2.1v9.8a2.1 2.1 0 0 1 -2.1 2.1h0a2.1 2.1 0 0 1 -2.1 -2.1v-9.8a2.1 2.1 0 0 1
                2.1 -2.1z
                """.trimIndent()
            ),
            Shape(
                """
                M15.9 5h0a2.1 2.1 0 0 1 2.1 2.1v9.8a2.1 2.1 0 0 1 -2.1 2.1h0a2.1 2.1 0 0 1 -2.1 -2.1v-9.8a2.1 2.1 0 0 1
                2.1 -2.1z
                """.trimIndent()
            )
        )
    }

    val PersonOutline: ImageVector by lazy {
        icon(
            "PersonOutline",
            Shape("M8.4 8.5a3.6 3.6 0 1 0 7.2 0a3.6 3.6 0 1 0 -7.2 0z", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M5.5 19.5c.8-3.2 3.3-5 6.5-5s5.7 1.8 6.5 5", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val PlayArrow: ImageVector by lazy {
        icon(
            "PlayArrow",
            Shape("M8.5 6.8v10.4c0 .95 1.05 1.52 1.84 1l7.9-5.2a1.2 1.2 0 0 0 0-2l-7.9-5.2c-.79-.52-1.84.05-1.84 1z")
        )
    }

    val PlayCircleOutline: ImageVector by lazy {
        icon(
            "PlayCircleOutline",
            Shape("M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0Z", fillAlpha = 0.14f, strokeWidth = 1.9f),
            Shape("M10 8.7v6.6a.6.6 0 0 0 .9.5l5-3.3a.6.6 0 0 0 0-1l-5-3.3a.6.6 0 0 0-.9.5Z")
        )
    }

    val Repeat: ImageVector by lazy {
        icon(
            "Repeat",
            Shape("M17 3l3 3-3 3", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M4 11V9a3 3 0 0 1 3-3h13", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M7 21l-3-3 3-3", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M20 13v2a3 3 0 0 1-3 3H4", fillAlpha = 0f, strokeWidth = 2f)
        )
    }

    val RepeatOne: ImageVector by lazy {
        icon(
            "RepeatOne",
            Shape(
                """
                M7 7h10v1.79c0 0.45 0.54 0.67 0.85 0.35l2.79 -2.79c0.2 -0.2 0.2 -0.51 0 -0.71l-2.79 -2.79c-0.31 -0.31
                -0.85 -0.09 -0.85 0.36L17 5L6 5c-0.55 0 -1 0.45 -1 1v4c0 0.55 0.45 1 1 1s1 -0.45 1 -1L7 7ZM17 17L7
                17v-1.79c0 -0.45 -0.54 -0.67 -0.85 -0.35l-2.79 2.79c-0.2 0.2 -0.2 0.51 0 0.71l2.79 2.79c0.31 0.31 0.85
                0.09 0.85 -0.36L7 19h11c0.55 0 1 -0.45 1 -1v-4c0 -0.55 -0.45 -1 -1 -1s-1 0.45 -1 1v3ZM13 14.25L13 9.81c0
                -0.45 -0.36 -0.81 -0.81 -0.81c-0.13 0 -0.25 0.03 -0.36 0.09l-1.49 0.74c-0.21 0.1 -0.34 0.32 -0.34 0.55c0
                0.34 0.28 0.62 0.62 0.62h0.88v3.25c0 0.41 0.34 0.75 0.75 0.75s0.75 -0.34 0.75 -0.75Z
                """.trimIndent()
            )
        )
    }

    val Search: ImageVector by lazy {
        icon(
            "Search",
            Shape("M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M16 16l4 4", fillAlpha = 0f, strokeWidth = 2.1f)
        )
    }

    val NorthWest: ImageVector by lazy {
        icon(
            "NorthWest",
            Shape("M17 17L7 7", fillAlpha = 0f, strokeWidth = 2.0f),
            Shape("M7 16V7h9", fillAlpha = 0f, strokeWidth = 2.0f)
        )
    }

    val Refresh: ImageVector by lazy {
        icon(
            "Refresh",
            Shape("M21 12a9 9 0 1 1-2.64-6.36", fillAlpha = 0f, strokeWidth = 2.0f),
            Shape("M21 3v6h-6", fillAlpha = 0f, strokeWidth = 2.0f)
        )
    }

    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            Shape(
                "M10.1 2.5Q10.2 2 10.8 2H13.2Q13.8 2 13.9 2.5L14.4 4.5Q16 5 17.2 6.1" +
                    "L19.2 5.5Q19.8 5.3 20.1 5.8L21.3 7.9Q21.6 8.4 21.2 8.8" +
                    "L19.7 10.3Q20.1 12 19.7 13.7L21.2 15.2Q21.6 15.6 21.3 16.1" +
                    "L20.1 18.2Q19.8 18.7 19.2 18.5L17.2 17.9Q16 19 14.4 19.5" +
                    "L13.9 21.5Q13.8 22 13.2 22H10.8Q10.2 22 10.1 21.5L9.6 19.5Q8 19 6.8 17.9" +
                    "L4.8 18.5Q4.2 18.7 3.9 18.2L2.7 16.1Q2.4 15.6 2.8 15.2" +
                    "L4.3 13.7Q3.9 12 4.3 10.3L2.8 8.8Q2.4 8.4 2.7 7.9" +
                    "L3.9 5.8Q4.2 5.3 4.8 5.5L6.8 6.1Q8 5 9.6 4.5Z",
                fillAlpha = 0f,
                strokeWidth = 1.8f
            ),
            Shape("M8.8 12a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0-6.4 0Z", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val Feedback: ImageVector by lazy {
        icon(
            "Feedback",
            Shape(
                "M4.5 6.5A2.5 2.5 0 0 1 7 4h10a2.5 2.5 0 0 1 2.5 2.5v7A2.5 2.5 0 0 1 17 16H9.8l-4 3.4a.6.6 0 0 1-1-.46V16A2.5 2.5 0 0 1 4.5 13.5Z",
                fillAlpha = 0f,
                strokeWidth = 1.8f
            ),
            Shape("M8.5 8.8h7M8.5 12h4.5", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val Shuffle: ImageVector by lazy {
        icon(
            "Shuffle",
            Shape(
                """
                M10.59 9.17L6.12 4.7c-0.39 -0.39 -1.02 -0.39 -1.41 0c-0.39 0.39 -0.39 1.02 0 1.41l4.46 4.46l1.42
                -1.4ZM15.35 4.85l1.19 1.19L4.7 17.88c-0.39 0.39 -0.39 1.02 0 1.41c0.39 0.39 1.02 0.39 1.41 0L17.96
                7.46l1.19 1.19c0.31 0.31 0.85 0.09 0.85 -0.36L20 4.5c0 -0.28 -0.22 -0.5 -0.5 -0.5h-3.79c-0.45 0 -0.67
                0.54 -0.36 0.85ZM14.83 13.41l-1.41 1.41l3.13 3.13l-1.2 1.2c-0.31 0.31 -0.09 0.85 0.36 0.85h3.79c0.28 0
                0.5 -0.22 0.5 -0.5v-3.79c0 -0.45 -0.54 -0.67 -0.85 -0.35l-1.19 1.19l-3.13 -3.14Z
                """.trimIndent()
            )
        )
    }

    val SkipNext: ImageVector by lazy {
        icon(
            "SkipNext",
            Shape("M6.8 6.9v10.2c0 .85.94 1.36 1.65.9l7.7-5.1a1.08 1.08 0 0 0 0-1.8l-7.7-5.1c-.71-.46-1.65.05-1.65.9z"),
            Shape(
                """
                M18.35 6h0a1.15 1.15 0 0 1 1.15 1.15v9.7a1.15 1.15 0 0 1 -1.15 1.15h0a1.15 1.15 0 0 1 -1.15
                -1.15v-9.7a1.15 1.15 0 0 1 1.15 -1.15z
                """.trimIndent()
            )
        )
    }

    val SkipPrevious: ImageVector by lazy {
        icon(
            "SkipPrevious",
            Shape(
                """
                M5.65 6h0a1.15 1.15 0 0 1 1.15 1.15v9.7a1.15 1.15 0 0 1 -1.15 1.15h0a1.15 1.15 0 0 1 -1.15
                -1.15v-9.7a1.15 1.15 0 0 1 1.15 -1.15z
                """.trimIndent()
            ),
            Shape("M17.2 6.9v10.2c0 .85-.94 1.36-1.65.9l-7.7-5.1a1.08 1.08 0 0 1 0-1.8l7.7-5.1c.71-.46 1.65.05 1.65.9z")
        )
    }

    val Storage: ImageVector by lazy {
        icon(
            "Storage",
            Shape(
                "M4.9 3.6h14.2a1.4 1.4 0 0 1 1.4 1.4v1.2a1.4 1.4 0 0 1-1.4 1.4h-14.2a1.4 1.4 0 0 1-1.4-1.4v-1.2" +
                    "a1.4 1.4 0 0 1 1.4-1.4Z", fillAlpha = 0.14f, strokeWidth = 1.9f
            ),
            Shape(
                "M4.9 10h14.2a1.4 1.4 0 0 1 1.4 1.4v1.2a1.4 1.4 0 0 1-1.4 1.4h-14.2a1.4 1.4 0 0 1-1.4-1.4v-1.2" +
                    "a1.4 1.4 0 0 1 1.4-1.4Z", fillAlpha = 0.14f, strokeWidth = 1.9f
            ),
            Shape(
                "M4.9 16.4h14.2a1.4 1.4 0 0 1 1.4 1.4v1.2a1.4 1.4 0 0 1-1.4 1.4h-14.2a1.4 1.4 0 0 1-1.4-1.4v-1.2" +
                    "a1.4 1.4 0 0 1 1.4-1.4Z", fillAlpha = 0.14f, strokeWidth = 1.9f
            ),
            Shape("M6.8 5.6h.5m-.5 6.4h.5m-.5 6.4h.5", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    val Visibility: ImageVector by lazy {
        icon(
            "Visibility",
            Shape("M2 12s4-6 10-6 10 6 10 6-4 6-10 6-10-6-10-6Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0Z", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    val TrackList: ImageVector by lazy {
        icon("TrackList", Shape("M4.5 6h15M4.5 12h15M4.5 18h9", fillAlpha = 0f, strokeWidth = 1.8f))
    }

    val VisibilityOff: ImageVector by lazy {
        icon(
            "VisibilityOff",
            Shape("M2 12s4-6 10-6 10 6 10 6-4 6-10 6-10-6-10-6Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M9.5 12a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0Z", fillAlpha = 0f, strokeWidth = 1.8f),
            Shape("M3 3l18 18", fillAlpha = 0f, strokeWidth = 1.8f)
        )
    }

    /** 设置页「移动网络音质」图标（圆角方框 + 阶梯信号柱）。 */
    val MobileQuality: ImageVector by lazy {
        icon(
            "MobileQuality",
            Shape(
                "M8 4.5h8a4.5 4.5 0 0 1 4.5 4.5v6a4.5 4.5 0 0 1-4.5 4.5H8A4.5 4.5 0 0 1 3.5 15V9A4.5 4.5 0 0 1 8 4.5Z",
                fillAlpha = 0.14f,
                strokeWidth = 1.9f
            ),
            Shape("M7.5 15.5v-2.2M11.2 15.5v-4.6M14.9 15.5v-7M17.5 8.5l-1.3-1.3M17.5 8.5l1.3-1.3", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    /** 顶部离线提示条 Wi-Fi 断开图标。 */
    val WifiOff: ImageVector by lazy {
        icon(
            "WifiOff",
            Shape("M2 2l20 20", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M8.5 16.5a5 5 0 0 1 7 0", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M5 12.8a10 10 0 0 1 5.2-2.6", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M15.8 10.6a10 10 0 0 1 3.2 2.2", fillAlpha = 0f, strokeWidth = 2.1f),
            Shape("M12 20h0.01", fillAlpha = 0f, strokeWidth = 2.4f)
        )
    }

    /** 弱网信号柱图标。 */
    val WeakSignal: ImageVector by lazy {
        icon(
            "WeakSignal",
            Shape("M14 10v8M19 6v12", fillAlpha = 0f, strokeWidth = 2.0f),
            Shape("M4 18h2M9 14v4", fillAlpha = 0f, strokeWidth = 2.2f)
        )
    }

    /** 歌曲评论入口图标（对齐 H5 原型）。 */
    val Comment: ImageVector by lazy {
        icon(
            "Comment",
            Shape(
                "M21 11.5a8.38 8.38 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.38 8.38 0 0 1-3.8-.9L3 21l1.9-5.7a8.38 8.38 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.38 8.38 0 0 1 3.8-.9h.5a8.48 8.48 0 0 1 8 8v.5z",
                fillAlpha = 0f,
                strokeWidth = 1.95f
            )
        )
    }

    /** 评论只读点赞数图标。 */
    val ThumbUpOutline: ImageVector by lazy {
        icon(
            "ThumbUpOutline",
            Shape(
                "M7 10v12M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88z",
                fillAlpha = 0f,
                strokeWidth = 1.9f
            )
        )
    }

    /** 查看歌手详情图标（对齐 H5 `artistAction`）。 */
    val Artist: ImageVector by lazy {
        icon(
            "Artist",
            Shape("M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8Z", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M4.5 20a7.5 7.5 0 0 1 15 0", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    /** 查看专辑详情图标（对齐 H5 `albumAction`）。 */
    val Album: ImageVector by lazy {
        icon(
            "Album",
            Shape("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18Z", fillAlpha = 0f, strokeWidth = 1.9f),
            Shape("M12 9.4a2.6 2.6 0 1 0 0 5.2a2.6 2.6 0 1 0 0-5.2Z", fillAlpha = 0f, strokeWidth = 1.9f)
        )
    }

    private data class Shape(
        val data: String,
        val fillAlpha: Float = 1f,
        val strokeWidth: Float = 0f,
        val strokeCap: StrokeCap = StrokeCap.Round
    )

    private fun icon(name: String, vararg shapes: Shape, autoMirror: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
            val ink = SolidColor(Color.Black)
            shapes.forEach { shape ->
                addPath(
                    pathData = PathParser().parsePathString(shape.data).toNodes(),
                    fill = ink.takeIf { shape.fillAlpha > 0f },
                    fillAlpha = shape.fillAlpha,
                    stroke = ink.takeIf { shape.strokeWidth > 0f },
                    strokeLineWidth = shape.strokeWidth,
                    strokeLineCap = shape.strokeCap,
                    strokeLineJoin = StrokeJoin.Round
                )
            }
        }.build()
}
