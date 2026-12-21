package app.novatube.ui

import kotlin.math.abs

/**
 * Reine Rechenlogik für Animations-Stufe, Oberflächengröße, Bildrand und „Nochmal Zurück“.
 * Bewusst ohne Android und ohne Compose, damit sie sich einfach testen lässt.
 */
object UiTuning {
    // ---------- Animations-Stufe ----------

    const val MOTION_FULL = 0
    const val MOTION_REDUCED = 1
    const val MOTION_OFF = 2

    val motionNames = listOf("Voll", "Reduziert", "Aus")

    /** Macht aus einem gespeicherten Wert eine gültige Stufe (unbekannte Werte werden zu „Voll“). */
    fun motionLevel(raw: Int): Int = if (raw in MOTION_FULL..MOTION_OFF) raw else MOTION_FULL

    /** Dauer je Stufe: Voll unverändert, Reduziert etwa die Hälfte (mindestens 1 ms), Aus 0. */
    fun scaledDuration(level: Int, ms: Int): Int {
        if (ms <= 0) return 0
        return when (motionLevel(level)) {
            MOTION_FULL -> ms
            MOTION_REDUCED -> maxOf(1, ms / 2)
            else -> 0
        }
    }

    fun motionLabel(level: Int): String = motionNames[motionLevel(level)]

    /** Nächste Stufe beim Drücken von OK (Voll, Reduziert, Aus, dann wieder Voll). */
    fun nextMotion(level: Int): Int = (motionLevel(level) + 1) % motionNames.size

    // ---------- Größe der Oberfläche ----------

    /** Erlaubte Größen in Prozent. */
    val sizePercents = listOf(90, 100, 115, 130)
    private val sizeNames = listOf("Klein (90 %)", "Normal (100 %)", "Groß (115 %)", "Sehr groß (130 %)")

    /** Die erlaubte Größe, die einem gespeicherten Wert am nächsten liegt. */
    fun nearestSize(percent: Int): Int = nearest(sizePercents, percent, 100)

    /** Faktor für die Bildschirmdichte, zum Beispiel 1,15 bei „Groß“. */
    fun scaleFactor(percent: Int): Float = nearestSize(percent) / 100f

    fun sizeLabel(percent: Int): String = sizeNames[sizePercents.indexOf(nearestSize(percent))]

    fun nextSize(percent: Int): Int = nextIn(sizePercents, percent, 100)

    // ---------- Bildrand ----------

    /** Erlaubte Ränder in dp (für Fernseher, die an den Bildkanten etwas abschneiden). */
    val overscanDps = listOf(0, 16, 32, 48)

    fun nearestOverscan(dp: Int): Int = nearest(overscanDps, dp, 0)

    fun overscanLabel(dp: Int): String {
        val value = nearestOverscan(dp)
        return if (value == 0) "Kein Rand" else "$value dp"
    }

    fun nextOverscan(dp: Int): Int = nextIn(overscanDps, dp, 0)

    /**
     * Der Rand soll am Bildschirm immer gleich breit sein, auch wenn die Oberfläche größer oder kleiner gestellt ist.
     * Weil die Oberfläche selbst mit [factor] skaliert wird, rechnet man den Rand durch den Faktor zurück.
     */
    fun compensatedMarginDp(marginDp: Int, factor: Float): Float {
        val safe = if (factor > 0.01f) factor else 1f
        return nearestOverscan(marginDp) / safe
    }

    // ---------- Hilfen ----------

    private fun nearest(options: List<Int>, value: Int, fallback: Int): Int {
        if (options.isEmpty()) return fallback
        var best = options[0]
        for (option in options) {
            if (abs(option - value) < abs(best - value)) best = option
        }
        return best
    }

    private fun nextIn(options: List<Int>, value: Int, fallback: Int): Int {
        val current = nearest(options, value, fallback)
        val index = options.indexOf(current)
        return options[(index + 1) % options.size]
    }
}

/** „Nochmal Zurück zum Beenden“: Entscheidung, ob ein Zurück die App beenden soll. */
object ExitConfirm {
    /** So lange (in Millisekunden) bleibt der Hinweis stehen und gilt das zweite Zurück. */
    const val WINDOW_MS = 2500L

    /** Zeitpunkt, der „kein Hinweis aktiv“ bedeutet. */
    const val NONE = -1L

    /** Wahr, wenn das erste Zurück höchstens [WINDOW_MS] zurückliegt (dann beendet das zweite Zurück die App). */
    fun isConfirmed(firstAt: Long, now: Long): Boolean = firstAt >= 0L && now - firstAt in 0L..WINDOW_MS
}
