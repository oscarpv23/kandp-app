package family.kandp.app.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Line icons, drawn from the same paths as the mockups (24x24, round strokes). */
private fun lineIcon(name: String, vararg paths: String, width: Float = 1.8f) =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(
                pathData = addPathNodes(it),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

object KIcons {
    val home = lineIcon("home", "M3 10.5 12 3l9 7.5V21h-6v-6H9v6H3z")
    val bulb = lineIcon("bulb", "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2V16h5v-.1c0-.8.4-1.5 1-2A6 6 0 0 0 12 3z")
    val video = lineIcon("video", "M5 6h9a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z", "m16 10 5-3v10l-5-3z")
    val care = lineIcon("care", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M3 10h18M8 3v4M16 3v4M9 15l2 2 4-4")
    val lab = lineIcon("lab", "M5 4h14a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z",
        "M5 13h14a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2z", "M7 7.5h.01M7 16.5h.01")
    val power = lineIcon("power", "M12 3v9M6.3 6.3a8 8 0 1 0 11.4 0", width = 2f)
    val camera = lineIcon("camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0-7 0")
    val check = lineIcon("check", "m5 12 5 5L20 7", width = 2f)
    val plus = lineIcon("plus", "M12 5v14M5 12h14", width = 2.2f)
    val chevron = lineIcon("chevron", "m9 6 6 6-6 6", width = 2f)
}
