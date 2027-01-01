package com.proappli.browser.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Icônes au trait des pages pb://, les mêmes que sur ordinateur (core/nav_icons.py). */
object NavIcons {
    val NEWS by lazy { icon("NEWS", "M4 5h13v13a2 2 0 0 0 2 2H6a2 2 0 0 1-2-2z M17 9h4v9a2 2 0 0 1-4 0 M7 8.5h7M7 12h7M7 15.5h4") }
    val WEATHER by lazy { icon("WEATHER", "M8 3v1.5M3.2 5.2l1.1 1.1M1.5 10H3M12.8 5.2l-1.1 1.1 M4.9 12A3.7 3.7 0 1 1 11.6 9 M9 20h8.5a3.5 3.5 0 0 0 .4-7A5.2 5.2 0 0 0 8 14.1 3 3 0 0 0 9 20z") }
    val TV by lazy { icon("TV", "M5 8h14a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2z M8 3l4 5 4-5 M8 22.5h8") }
    val VIDEO by lazy { icon("VIDEO", "M3 5.5h18v13H3z M10 9l5 3-5 3z") }
    val MUSIC by lazy { icon("MUSIC", "M4 17.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z M15 15.5a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0z M9 17.5V6l11-2v11.5") }
    val BOOKS by lazy { icon("BOOKS", "M12 6.5C10 4.8 7 4.3 3 4.5v14c4-.2 7 .3 9 2 2-1.7 5-2.2 9-2v-14c-4-.2-7 .3-9 2z M12 6.5v14") }
    val PLAY by lazy { icon("PLAY", "M7.5 7h9A5 5 0 0 1 21.4 11l.6 4.4a2.5 2.5 0 0 1-4.4 1.9L15.8 15H8.2l-1.8 2.3A2.5 2.5 0 0 1 2 15.4L2.6 11A5 5 0 0 1 7.5 7z M8 9.5v3M6.5 11h3M15 12h.01M17.5 10h.01") }
    val FILES by lazy { icon("FILES", "M3 6.5a1.5 1.5 0 0 1 1.5-1.5h5l2 2.5h8A1.5 1.5 0 0 1 21 9v9a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 18z") }
    val WEB by lazy { icon("WEB", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z M3 12h18M12 3c3 3 3.6 6 3.6 9s-.6 6-3.6 9c-3-3-3.6-6-3.6-9S9 6 12 3z") }
    val FORUMS by lazy { icon("FORUMS", "M3 4h12v9H8l-3 3v-3H3z M17.5 8.5H21V17h-2v3l-3-3h-6v-1.5") }
    val ADS by lazy { icon("ADS", "M3.5 12.5v-8h8l9 9-8 8z M7 8a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z") }
    val SEND by lazy { icon("SEND", "M12 15.5v-11M7.5 8.5 12 4l4.5 4.5 M4 16.5v4h16v-4") }
    val DM by lazy { icon("DM", "M4 4.5h16a1 1 0 0 1 1 1V16a1 1 0 0 1-1 1h-8.5L7 21v-4H4a1 1 0 0 1-1-1V5.5a1 1 0 0 1 1-1z M8 10.8h.01M12 10.8h.01M16 10.8h.01") }
    val FEED by lazy { icon("FEED", "M5 6.5h15M5 12h15M5 17.5h10 M1.5 6.5a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z M1.5 12a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z M1.5 17.5a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0z") }
    val CONTACTS by lazy { icon("CONTACTS", "M6 4.5h10.5a2 2 0 0 1 2 2v13H8a2 2 0 0 1-2-2z M6 17.5h12.5 M8.8 10.5a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0 -4.4 0z M7.8 15.6a3.2 3.2 0 0 1 6.4 0 M3 7.5h2M3 12h2M3 16.5h2") }
    val ZAPS by lazy { icon("ZAPS", "M13 2 4 14h7l-1 8 10-12h-7z") }
    val STAR by lazy { icon("STAR", "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 16.9l-5.2 2.8 1-5.9L3.5 9.7l5.9-.8z") }
    val HISTORY by lazy { icon("HISTORY", "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0z M12 7v5l3.5 2") }
    val PASSWORDS by lazy { icon("PASSWORDS", "M4 15a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M11 12 20 3M16.5 6.5l3 3M14 9l2 2") }
    val HEART by lazy { icon("HEART", "M12 20.5C5 15.8 3 12.5 3 9a4.6 4.6 0 0 1 9-1.6A4.6 4.6 0 0 1 21 9c0 3.5-2 6.8-9 11.5z") }
    val FULLSCREEN by lazy { icon("FULLSCREEN", "M4 9V4h5M15 4h5v5M20 15v5h-5M9 20H4v-5") }
    val DISPLAY by lazy { icon("DISPLAY", "M2.5 19 8 5l5.5 14M4.5 14.5h7 M15 19l3.2-8 3.3 8M16 16.5h4.4") }
    val COPY by lazy { icon("COPY", "M9 8.5h11v12H9z M15.5 8.5v-5h-11v12H9") }
    val PRINT by lazy { icon("PRINT", "M7 8.5V3.5h10v5 M7 17H4a1 1 0 0 1-1-1V9.5a1 1 0 0 1 1-1h16a1 1 0 0 1 1 1V16a1 1 0 0 1-1 1h-3 M7 13.5h10v7H7z") }
    val SAVE by lazy { icon("SAVE", "M12 3.5v11M7.5 10.5l4.5 4.5 4.5-4.5 M4 16.5v4h16v-4") }
    val IMAGE by lazy { icon("IMAGE", "M4 4.5h16v15H4z M4 16l4.5-4.5 4 4 3-3L20 17 M14.5 8.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z") }
    val IDENTITY by lazy { icon("IDENTITY", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M4 20.5a8 6.5 0 0 1 16 0") }
    val AI by lazy { icon("AI", "M11 4l1.9 5.1L18 11l-5.1 1.9L11 18l-1.9-5.1L4 11l5.1-1.9z M18.5 15.5v5M16 18h5") }
    val DNS by lazy { icon("DNS", "M4 4.5h16v6H4z M4 13.5h16v6H4z M7.5 7.5h.01M7.5 16.5h.01") }

    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
