package app.novatube.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Farbpalette im Stil von YouTube TV: fast schwarz, Rot als Akzent, Weiß für den Fokus. */
object Pal {
    val Bg = Color(0xFF0F0F0F)
    val Surface = Color(0xFF212121)
    val SurfaceHi = Color(0xFF2F2F2F)
    val Accent = Color(0xFFFF0000)
    val AccentSoft = Color(0xFFFFFFFF)
    val Text = Color(0xFFF1F1F1)
    val TextDim = Color(0xFFAAAAAA)
    val Live = Color(0xFFE00000)
    val Green = Color(0xFF2BA640)
}

/** Schriftstile (ohne Farbe, die wird an der Verwendung gesetzt). */
object Type {
    val hero = TextStyle(fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
    val screenTitle = TextStyle(fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
    val rowTitle = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
    val cardTitle = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val meta = TextStyle(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal)
    val body = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal)
    val button = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    val nav = TextStyle(fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    val badge = TextStyle(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    val field = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium)
}

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Accent,
            background = Pal.Bg,
            surface = Pal.Surface,
            onBackground = Pal.Text,
            onSurface = Pal.Text,
        ),
        content = content,
    )
}
