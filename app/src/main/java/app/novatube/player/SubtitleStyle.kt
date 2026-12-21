package app.novatube.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.CaptionStyleCompat
import app.novatube.data.Store

/** Baut aus den Einstellungen (Hintergrund, Farbe) den Stil für die Untertitel-Ansicht des Players. */
object SubtitleStyle {

    fun caption(): CaptionStyleCompat {
        val background = when (Store.subtitleBackground) {
            0 -> 0x00000000
            2 -> 0xFF000000.toInt()
            else -> 0x99000000.toInt()
        }
        val text = if (Store.subtitleColor == 1) 0xFFFFEB3B.toInt() else 0xFFFFFFFF.toInt()
        // Ohne Hintergrund bekommt die Schrift einen dunklen Rand, damit sie auf hellem Bild lesbar bleibt.
        val edge = if (Store.subtitleBackground == 0) {
            CaptionStyleCompat.EDGE_TYPE_OUTLINE
        } else {
            CaptionStyleCompat.EDGE_TYPE_NONE
        }
        return CaptionStyleCompat(text, background, 0x00000000, edge, 0xFF000000.toInt(), null)
    }
}
