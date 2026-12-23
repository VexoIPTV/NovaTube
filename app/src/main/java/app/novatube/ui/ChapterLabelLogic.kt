package app.novatube.ui

import kotlin.math.abs

/**
 * Reine Rechenlogik für die Kapitelnamen unter der Suchleiste im Player.
 * Bewusst ohne Android und ohne Compose, damit sie sich einfach testen lässt.
 */
object ChapterLabelLogic {
    /** Mindestabstand zwischen zwei Namen als Anteil der Leistenbreite (sonst würden sie sich überdecken). */
    const val MIN_GAP = 0.11f

    /** Nummer des Kapitels, in dem [positionMs] liegt (-1, wenn vor dem ersten). */
    fun currentIndex(starts: List<Long>, positionMs: Long): Int = starts.indexOfLast { it <= positionMs }

    /**
     * Welche Kapitel einen Namen bekommen: immer das aktuelle, dazu die anderen, solange sie genug Abstand halten.
     * Gibt die Nummern in der Reihenfolge der Kapitel zurück. Ohne bekannte Dauer oder mit unter zwei Kapiteln leer.
     */
    fun select(starts: List<Long>, durationMs: Long, positionMs: Long, minGap: Float = MIN_GAP): List<Int> {
        if (durationMs <= 0L || starts.size < 2) return emptyList()
        val fractions = starts.map { (it.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) }
        val current = currentIndex(starts, positionMs)
        val chosen = ArrayList<Int>()
        if (current >= 0) chosen.add(current)
        for (i in starts.indices) {
            if (i == current) continue
            if (chosen.all { abs(fractions[it] - fractions[i]) >= minGap }) chosen.add(i)
        }
        chosen.sort()
        return chosen
    }
}
