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
    val Add: ImageVector by lazy {
        icon(
            "Add",
            Shape("M12 6v12M6 12h12", fillAlpha = 0f, strokeWidth = 2.1f)
        )
    }

    val ArrowBack: ImageVector by lazy {
        icon(
            "ArrowBack",
            Shape("M15 6l-6 6 6 6", fillAlpha = 0f, strokeWidth = 2.2f),
            autoMirror = true
        )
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

    val CloudDownload: ImageVector by lazy {
        icon(
            "CloudDownload",
            Shape(
                """
                M19.35 10.04C18.67 6.59 15.64 4 12 4C9.11 4 6.6 5.64 5.35 8.04C2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6
                6h13c2.76 0 5 -2.24 5 -5c0 -2.64 -2.05 -4.78 -4.65 -4.96ZM17 13l-4.65 4.65c-0.2 0.2 -0.51 0.2 -0.71 0L7
                13h3V9h4v4h3Z
                """.trimIndent()
            )
        )
    }

    val CloudSync: ImageVector by lazy {
        icon(
            "CloudSync",
            Shape(
                """
                M24 17.48c0 1.38 -1.12 2.5 -2.5 2.5L15 20c-1.66 0 -3 -1.34 -3 -3c0 -1.6 1.26 -2.9 2.84 -2.98C15.4 12.83
                16.6 12 18 12c1.76 0 3.2 1.3 3.45 2.99c0.02 0 0.03 -0.01 0.05 -0.01C22.88 14.98 24 16.1 24 17.48ZM10 15c0
                -0.55 -0.45 -1 -1 -1s-1 0.45 -1 1v1.44c-1.22 -1.1 -2 -2.67 -2 -4.44c0 -2.38 1.39 -4.43 3.4 -5.4C9.77 6.42
                10 6.04 10 5.63c0 -0.71 -0.73 -1.18 -1.37 -0.88C5.89 6.03 4 8.79 4 12c0 2.4 1.06 4.54 2.73 6H5c-0.55 0 -1
                0.45 -1 1s0.45 1 1 1h4c0.55 0 1 -0.45 1 -1V15ZM19 6c0.55 0 1 -0.45 1 -1s-0.45 -1 -1 -1h-4c-0.55 0 -1 0.45
                -1 1v4c0 0.55 0.45 1 1 1s1 -0.45 1 -1V7.56c0.98 0.89 1.68 2.08 1.92 3.44l2.02 0c-0.25 -1.99 -1.23 -3.74
                -2.66 -5H19Z
                """.trimIndent()
            )
        )
    }

    val CloudUpload: ImageVector by lazy {
        icon(
            "CloudUpload",
            Shape(
                """
                M19.35 10.04C18.67 6.59 15.64 4 12 4C9.11 4 6.6 5.64 5.35 8.04C2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6
                6h13c2.76 0 5 -2.24 5 -5c0 -2.64 -2.05 -4.78 -4.65 -4.96ZM14 13v4h-4v-4H7l4.65 -4.65c0.2 -0.2 0.51 -0.2
                0.71 0L17 13h-3Z
                """.trimIndent()
            )
        )
    }

    val Code: ImageVector by lazy {
        icon(
            "Code",
            Shape("M8.5 8L4.5 12l4 4M15.5 8l4 4-4 4M13 6l-2 12", fillAlpha = 0f, strokeWidth = 2f)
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

    val FavoriteBorder: ImageVector by lazy {
        icon(
            "FavoriteBorder",
            Shape("M19.5 12.572l-7.5 7.428-7.5-7.428A5 5 0 1 1 12 6.006a5 5 0 1 1 7.5 6.572z", fillAlpha = 0f, strokeWidth = 2f)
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

    val Link: ImageVector by lazy {
        icon(
            "Link",
            Shape("M10 13a5 5 0 0 0 7.54.54l2-2a5 5 0 0 0-7.07-7.07l-1.15 1.15", fillAlpha = 0f, strokeWidth = 2f),
            Shape("M14 11a5 5 0 0 0-7.54-.54l-2 2a5 5 0 0 0 7.07 7.07l1.15-1.15", fillAlpha = 0f, strokeWidth = 2f)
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
            Shape(
                """
                M10.8 15.9l4.67 -3.5c0.27 -0.2 0.27 -0.6 0 -0.8L10.8 8.1c-0.33 -0.25 -0.8 -0.01 -0.8 0.4v7c0 0.41 0.47
                0.65 0.8 0.4ZM12 2C6.48 2 2 6.48 2 12s4.48 10 10 10s10 -4.48 10 -10S17.52 2 12 2ZM12 20c-4.41 0 -8 -3.59
                -8 -8s3.59 -8 8 -8s8 3.59 8 8s-3.59 8 -8 8Z
                """.trimIndent()
            )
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

    val Settings: ImageVector by lazy {
        icon(
            "Settings",
            Shape(
                """
                M19.5 12c0 -0.23 -0.01 -0.45 -0.03 -0.68l1.86 -1.41c0.4 -0.3 0.51 -0.86 0.26 -1.3l-1.87 -3.23c-0.25 -0.44
                -0.79 -0.62 -1.25 -0.42l-2.15 0.91c-0.37 -0.26 -0.76 -0.49 -1.17 -0.68l-0.29 -2.31C14.8 2.38 14.37 2
                13.87 2h-3.73C9.63 2 9.2 2.38 9.14 2.88L8.85 5.19c-0.41 0.19 -0.8 0.42 -1.17 0.68L5.53 4.96c-0.46 -0.2 -1
                -0.02 -1.25 0.42L2.41 8.62c-0.25 0.44 -0.14 0.99 0.26 1.3l1.86 1.41C4.51 11.55 4.5 11.77 4.5 12s0.01 0.45
                0.03 0.68l-1.86 1.41c-0.4 0.3 -0.51 0.86 -0.26 1.3l1.87 3.23c0.25 0.44 0.79 0.62 1.25 0.42l2.15
                -0.91c0.37 0.26 0.76 0.49 1.17 0.68l0.29 2.31C9.2 21.62 9.63 22 10.13 22h3.73c0.5 0 0.93 -0.38 0.99
                -0.88l0.29 -2.31c0.41 -0.19 0.8 -0.42 1.17 -0.68l2.15 0.91c0.46 0.2 1 0.02 1.25 -0.42l1.87 -3.23c0.25
                -0.44 0.14 -0.99 -0.26 -1.3l-1.86 -1.41C19.49 12.45 19.5 12.23 19.5 12ZM12.04 15.5c-1.93 0 -3.5 -1.57
                -3.5 -3.5s1.57 -3.5 3.5 -3.5s3.5 1.57 3.5 3.5S13.97 15.5 12.04 15.5Z
                """.trimIndent()
            )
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
                """
                M4 20h16c1.1 0 2 -0.9 2 -2s-0.9 -2 -2 -2L4 16c-1.1 0 -2 0.9 -2 2s0.9 2 2 2ZM4 17h2v2L4 19v-2ZM2 6c0 1.1
                0.9 2 2 2h16c1.1 0 2 -0.9 2 -2s-0.9 -2 -2 -2L4 4c-1.1 0 -2 0.9 -2 2ZM6 7L4 7L4 5h2v2ZM4 14h16c1.1 0 2
                -0.9 2 -2s-0.9 -2 -2 -2L4 10c-1.1 0 -2 0.9 -2 2s0.9 2 2 2ZM4 11h2v2L4 13v-2Z
                """.trimIndent()
            )
        )
    }

    val Visibility: ImageVector by lazy {
        icon(
            "Visibility",
            Shape(
                """
                M12 4C7 4 2.73 7.11 1 11.5C2.73 15.89 7 19 12 19s9.27 -3.11 11 -7.5C21.27 7.11 17 4 12 4ZM12 16.5c-2.76 0
                -5 -2.24 -5 -5s2.24 -5 5 -5s5 2.24 5 5s-2.24 5 -5 5ZM12 8.5c-1.66 0 -3 1.34 -3 3s1.34 3 3 3s3 -1.34 3
                -3s-1.34 -3 -3 -3Z
                """.trimIndent()
            )
        )
    }

    val VisibilityOff: ImageVector by lazy {
        icon(
            "VisibilityOff",
            Shape(
                """
                M12 6.5c2.76 0 5 2.24 5 5c0 0.51 -0.1 1 -0.24 1.46l3.06 3.06c1.39 -1.23 2.49 -2.77 3.18 -4.53C21.27 7.11
                17 4 12 4c-1.27 0 -2.49 0.2 -3.64 0.57l2.17 2.17c0.47 -0.14 0.96 -0.24 1.47 -0.24ZM2.71 3.16c-0.39 0.39
                -0.39 1.02 0 1.41l1.97 1.97C3.06 7.83 1.77 9.53 1 11.5C2.73 15.89 7 19 12 19c1.52 0 2.97 -0.3 4.31
                -0.82l2.72 2.72c0.39 0.39 1.02 0.39 1.41 0c0.39 -0.39 0.39 -1.02 0 -1.41L4.13 3.16c-0.39 -0.39 -1.03
                -0.39 -1.42 0ZM12 16.5c-2.76 0 -5 -2.24 -5 -5c0 -0.77 0.18 -1.5 0.49 -2.14l1.57 1.57c-0.03 0.18 -0.06
                0.37 -0.06 0.57c0 1.66 1.34 3 3 3c0.2 0 0.38 -0.03 0.57 -0.07L14.14 16c-0.65 0.32 -1.37 0.5 -2.14
                0.5ZM14.97 11.17c-0.15 -1.4 -1.25 -2.49 -2.64 -2.64l2.64 2.64Z
                """.trimIndent()
            )
        )
    }

    private data class Shape(
        val data: String,
        val fillAlpha: Float = 1f,
        val strokeWidth: Float = 0f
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
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                )
            }
        }.build()
}
