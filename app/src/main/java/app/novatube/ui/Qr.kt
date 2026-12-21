package app.novatube.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** So viele leere Module (Kästchen) liegen rund um den QR-Code. Der Standard verlangt vier. */
const val QR_QUIET_ZONE = 4

/**
 * Rechnet einen Text in die Module eines QR-Codes um (Fehlerkorrektur M, ohne Rand).
 * Rein und ohne Oberfläche, damit sich die Funktion einfach testen lässt.
 *
 * Das Ergebnis ist ein Quadrat: `matrix[zeile][spalte]`, true = dunkles Kästchen.
 * Bei leerem oder zu langem Text liefert die Funktion null.
 */
fun qrMatrix(text: String): Array<BooleanArray>? {
    if (text.isEmpty()) return null
    return try {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 0,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        // Breite und Höhe 0: Die Bibliothek liefert genau eine Zelle je Modul, ohne Rand.
        val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        Array(bits.height) { y -> BooleanArray(bits.width) { x -> bits.get(x, y) } }
    } catch (e: Exception) {
        // Text passt in keinen QR-Code (zu lang) oder ist nicht kodierbar
        null
    }
}

/**
 * Zeichnet einen QR-Code: schwarze Module auf weißem Grund mit ruhiger Zone, damit Handys ihn auch
 * vom Sofa aus sicher lesen. Der Hintergrund bleibt immer weiß, auch im dunklen Design.
 */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier, size: Dp = 220.dp) {
    val matrix = remember(text) { qrMatrix(text) }
    Canvas(modifier.size(size)) {
        drawRect(Color.White)
        val m = matrix ?: return@Canvas
        val cells = m.size + 2 * QR_QUIET_ZONE
        // Ganze Pixel je Kästchen, damit es keine feinen Lücken zwischen den Modulen gibt.
        val cell = kotlin.math.floor(minOf(this.size.width, this.size.height) / cells)
        if (cell < 1f) return@Canvas
        val origin = Offset(
            (this.size.width - cell * cells) / 2f + cell * QR_QUIET_ZONE,
            (this.size.height - cell * cells) / 2f + cell * QR_QUIET_ZONE,
        )
        for (y in m.indices) {
            val row = m[y]
            var x = 0
            while (x < row.size) {
                if (!row[x]) {
                    x++
                    continue
                }
                // Zusammenhängende dunkle Module einer Zeile in einem Rechteck zeichnen.
                var end = x
                while (end < row.size && row[end]) end++
                drawRect(
                    Color.Black,
                    topLeft = Offset(origin.x + cell * x, origin.y + cell * y),
                    size = Size(cell * (end - x), cell),
                )
                x = end
            }
        }
    }
}
