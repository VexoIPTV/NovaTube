package app.novatube.ui

import kotlin.math.abs
import kotlin.math.exp

/**
 * Reine Rechenlogik für die weiche Anzeige der Wiedergabeposition (Suchleiste, Vorschaubild).
 * Bewusst ohne Android und ohne Compose, damit sie sich einfach testen lässt.
 *
 * Hintergrund: Der Player meldet die Position nur etwa alle 250 ms, und beim Spulen springt die Zielposition in
 * Schritten. Direkt gezeichnet ruckelt die Leiste deshalb. Die Anzeige läuft stattdessen jedes Bild ein Stück auf
 * die „gewünschte“ Position zu: beim Spulen auf das Ziel, beim Abspielen auf die hochgerechnete Position.
 */
object SeekSmoothing {
    /** Zeitkonstante beim Spulen und bei großen Sprüngen (kleiner = schneller). */
    const val FAST_TAU_MS = 85f

    /** Zeitkonstante beim normalen Abspielen (sanftes Nachziehen der Hochrechnung). */
    const val PLAY_TAU_MS = 140f

    /** Ab diesem Abstand (in ms Videozeit) gilt eine Änderung als Sprung und läuft mit der schnellen Konstante. */
    const val JUMP_MS = 3_000f

    /** Unter diesem Abstand (in ms Videozeit) wird direkt auf das Ziel gesetzt. */
    const val SNAP_MS = 0.75f

    /** Beim Abspielen wird nicht weiter als so viele ms über die letzte gemeldete Position hinaus gerechnet. */
    const val MAX_AHEAD_MS = 1_200L

    /** Beim Abspielen läuft die Leiste bei kleinen Rückständen nicht zurück (Messrauschen der Position). */
    const val NO_BACKWARD_MS = 400f

    /** Ein sehr langes Bild (Ruckler) soll die Anzeige nicht ruckartig springen lassen. */
    const val MAX_FRAME_MS = 100f

    /** Hält eine Position in 0 bis zur Dauer (wenn die Dauer bekannt ist). */
    fun clamp(positionMs: Long, durationMs: Long): Long {
        val low = positionMs.coerceAtLeast(0L)
        return if (durationMs > 0L) low.coerceAtMost(durationMs) else low
    }

    /**
     * Hochgerechnete Position beim Abspielen: letzte gemeldete Position plus verstrichene Zeit mal Tempo.
     * Steht das Video (Pause, Puffern, Ende), bleibt es bei der gemeldeten Position.
     */
    fun estimate(
        anchorMs: Long,
        elapsedMs: Long,
        speed: Float,
        playing: Boolean,
        durationMs: Long,
    ): Long {
        if (!playing) return clamp(anchorMs, durationMs)
        val rate = if (speed.isNaN()) 1f else speed.coerceIn(0.1f, 4f)
        val ahead = (elapsedMs.coerceAtLeast(0L) * rate).toLong().coerceAtMost(MAX_AHEAD_MS)
        return clamp(anchorMs + ahead, durationMs)
    }

    /** Wohin die Anzeige laufen soll: beim Spulen das Ziel, sonst die hochgerechnete Position. */
    fun target(
        scrubMs: Long?,
        anchorMs: Long,
        elapsedMs: Long,
        speed: Float,
        playing: Boolean,
        durationMs: Long,
    ): Long =
        if (scrubMs != null) clamp(scrubMs, durationMs)
        else estimate(anchorMs, elapsedMs, speed, playing, durationMs)

    /** Ein Schritt „Anzeige läuft auf das Ziel zu“ (gleitend, ohne Überschwingen, unabhängig von der Bildrate). */
    fun step(current: Float, target: Float, dtMs: Float, tauMs: Float): Float {
        if (dtMs <= 0f || tauMs <= 0f) return current
        val diff = target - current
        if (abs(diff) < SNAP_MS) return target
        val k = 1f - exp(-dtMs.coerceAtMost(MAX_FRAME_MS) / tauMs)
        return current + diff * k
    }

    /**
     * Nächster Anzeigewert für ein Bild.
     * [scrubbing]: der Nutzer spult gerade. Sonst wird beim Abspielen nicht um Kleinigkeiten zurückgelaufen.
     */
    fun follow(current: Float, target: Float, dtMs: Float, scrubbing: Boolean): Float {
        val diff = target - current
        if (!scrubbing && diff < 0f && -diff < NO_BACKWARD_MS) return current
        val fast = scrubbing || abs(diff) > JUMP_MS
        return step(current, target, dtMs, if (fast) FAST_TAU_MS else PLAY_TAU_MS)
    }

    /** Anteil 0..1 einer Position an der Dauer (0, wenn die Dauer unbekannt ist). */
    fun fraction(positionMs: Float, durationMs: Long): Float =
        if (durationMs <= 0L) 0f else (positionMs / durationMs.toFloat()).coerceIn(0f, 1f)
}
