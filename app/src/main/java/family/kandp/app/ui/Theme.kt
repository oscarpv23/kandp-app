package family.kandp.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colours from the approved mockups: dark neutral greys, one blue accent, amber for lights that are on. */
object K {
    val bg = Color(0xFF0E0F11)
    val surface = Color(0xFF17191C)
    val surface2 = Color(0xFF1F2226)
    val line = Color(0xFF2A2D32)
    val lineStrong = Color(0xFF3A3E44)
    val nav = Color(0xFF121315)
    val text = Color(0xFFECEDEE)
    val text2 = Color(0xFFC9CDD2)
    val muted = Color(0xFF9BA1A8)
    val blue = Color(0xFF8AB4F8)
    val blueSoft = Color(0xFF2A3550)
    val amber = Color(0xFFF5B454)
    val amberText = Color(0xFFD9C29A)
    val amberBg = Color(0xFF2A2418)
    val amberLine = Color(0xFF5A4A2A)
    val green = Color(0xFF7FD1AE)
    val coral = Color(0xFFF28B6B)
    val coralText = Color(0xFFF2A68E)
}

@Composable
fun KandpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = K.blue, onPrimary = K.bg,
            secondaryContainer = K.blueSoft, onSecondaryContainer = K.text,
            tertiary = K.amber,
            background = K.bg, onBackground = K.text,
            surface = K.surface, onSurface = K.text,
            surfaceVariant = K.surface2, onSurfaceVariant = K.muted,
            outline = K.line, outlineVariant = K.line,
            error = K.coral,
        ),
        content = content,
    )
}
