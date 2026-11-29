package io.github.romantsisyk.safehar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * The app's icons: 24×24 outline icons with a 2 px stroke (the common style of Lucide, Feather, Tabler),
 * drawn here so the app needs no icon library. Tinted by [androidx.compose.material3.Icon].
 */
object AppIcons {
    private fun outline(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                addPathNodes(it), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    private fun filled(name: String, vararg paths: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
    }.build()

    val Record = filled("record", "M12 5a7 7 0 1 0 0 14a7 7 0 1 0 0-14z")
    val Stop = filled("stop", "M8 6h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z")
    val Dot = filled("dot", "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z")
    val Phone = outline("phone", "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z", "M12 18h.01")
    val ChevronDown = outline("chevron-down", "M6 9l6 6 6-6")
    val Search = outline("search", "M11 3a8 8 0 1 0 0 16a8 8 0 1 0 0-16z", "M21 21l-4.3-4.3")
    val Close = outline("close", "M18 6L6 18", "M6 6l12 12")
    val Settings = outline("settings", "M20 7h-9", "M14 17H5", "M17 14a3 3 0 1 0 0 6a3 3 0 1 0 0-6z", "M7 4a3 3 0 1 0 0 6a3 3 0 1 0 0-6z")
    val Shield = outline("shield", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M9 12l2 2 4-4")
    val ShieldOff = outline("shield-off", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z", "M4 4l16 16")
    val Key = outline("key", "M7.5 10a5.5 5.5 0 1 0 0 11a5.5 5.5 0 1 0 0-11z", "M21 2l-9.6 9.6", "M15.5 7.5l3 3L22 7l-3-3")
    val Copy = outline(
        "copy", "M10 8h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H10a2 2 0 0 1-2-2V10a2 2 0 0 1 2-2z",
        "M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2",
    )
    val Link = outline(
        "link", "M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71",
        "M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71",
    )
    val Terminal = outline("terminal", "M4 17l6-6-6-6", "M12 19h8")
    val Folder = outline(
        "folder",
        "M20 20a2 2 0 0 0 2-2V8a2 2 0 0 0-2-2h-7.9a2 2 0 0 1-1.69-.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2z",
    )
    val File = outline("file", "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z", "M14 2v6h6")
    val Warning = outline(
        "warning", "M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z",
        "M12 9v4", "M12 17h.01",
    )
    val Info = outline("info", "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20z", "M12 16v-4", "M12 8h.01")
    val Check = outline("check", "M20 6L9 17l-5-5")
    val CheckCircle = outline("check-circle", "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20z", "M8 12l3 3 5-6")
    val Trash = outline("trash", "M3 6h18", "M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6", "M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2")
    val Refresh = outline(
        "refresh", "M21 12a9 9 0 0 0-9-9 9.75 9.75 0 0 0-6.74 2.74L3 8", "M3 3v5h5",
        "M3 12a9 9 0 0 0 9 9 9.75 9.75 0 0 0 6.74-2.74L21 16", "M16 16h5v5",
    )
    val Pulse = outline("pulse", "M22 12h-4l-3 9L9 3l-3 9H2")
    val ArrowUp = outline("arrow-up", "M12 19V5", "M5 12l7-7 7 7")
    val ArrowDown = outline("arrow-down", "M12 5v14", "M19 12l-7 7-7-7")
    val Usb = outline("usb", "M12 2v14", "M8 6l4-4 4 4", "M12 16a3 3 0 1 0 0 6a3 3 0 1 0 0-6z", "M7 10v2l5 3", "M17 9v3l-5 3")
    val Globe = outline("globe", "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0-20z", "M2 12h20", "M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z")
    /** The app mark for small sizes (toolbar): phone + shield, no flow lines. */
    val LogoMark = outline(
        "logo-mark", "M6 3h5a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
        "M18.5 8.5c1 .8 2 1.2 3 1.3v3.4c0 2.3-1.3 3.6-3 4.6-1.7-1-3-2.3-3-4.6V9.8c1-.1 2-.5 3-1.3z",
    )
    val Inbox = outline(
        "inbox", "M22 12h-6l-2 3h-4l-2-3H2",
        "M5.45 5.11L2 12v6a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-6l-3.45-6.89A2 2 0 0 0 16.76 4H7.24a2 2 0 0 0-1.79 1.11z",
    )
}
