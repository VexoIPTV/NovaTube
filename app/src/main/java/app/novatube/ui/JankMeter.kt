package app.novatube.ui

import android.view.Choreographer
import app.novatube.data.JankBook

/**
 * Misst, wo die App ruckelt: Der Choreographer meldet jedes Bild, daraus wird der Abstand zum vorigen Bild
 * berechnet und dem aktuellen Bildschirm zugeordnet (Auswertung in [JankBook]). Gemessen wird nur, solange die App
 * im Vordergrund ist ([start] und [stop] aus onResume und onPause). Pro Bild entsteht nichts Neues im Speicher.
 * Die Werte bleiben nur bis zum Beenden der App und kommen nicht ins Fehlerprotokoll.
 */
object JankMeter {
    /** Name des Bildschirms, dem die Messung gerade zugeordnet wird (wird von der Navigation gesetzt). */
    @Volatile
    var screen: String = "Start"

    private val book = JankBook()

    // Nur auf dem Hauptthread benutzt (start, stop und doFrame laufen dort).
    private var choreographer: Choreographer? = null
    private var running = false
    private var lastFrameNanos = 0L

    private val callback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val last = lastFrameNanos
            lastFrameNanos = frameTimeNanos
            // Das erste Bild nach dem Start hat noch keinen Vorgänger.
            if (last != 0L) {
                book.addFrame(screen, (frameTimeNanos - last + 500_000L) / 1_000_000L)
            }
            choreographer?.postFrameCallback(this)
        }
    }

    /** Beginnt zu messen (auf dem Hauptthread aufrufen, z. B. in onResume). Mehrfaches Aufrufen schadet nicht. */
    fun start() {
        if (running) return
        val c = Choreographer.getInstance()
        choreographer = c
        running = true
        lastFrameNanos = 0L
        c.postFrameCallback(callback)
    }

    /** Hört auf zu messen (z. B. in onPause). Die bisherigen Werte bleiben erhalten. */
    fun stop() {
        running = false
        choreographer?.removeFrameCallback(callback)
        lastFrameNanos = 0L
    }

    /** Kurze Textzeilen je Bildschirm, der Schlechteste zuerst. Leer, solange zu wenig gemessen wurde. Von jedem Thread aufrufbar. */
    fun report(): List<String> = book.lines()

    /** Löscht alle bisherigen Messwerte. */
    fun reset() {
        book.reset()
    }
}
