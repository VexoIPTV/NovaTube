package app.novatube.data

/**
 * Kurzfassung des Fehlerprotokolls für den Fernseher: Der Bildschirm zeigt nur wenige Zeilen, und bei einem Absturz
 * steht die Ursache (Name des Fehlers) ganz oben im Eintrag, die langen Aufrufzeilen darunter. Hier bleiben die
 * Kopfzeilen, die Fehlernamen mit „Caused by“, die ersten Aufrufzeilen und alle Zeilen aus dem eigenen Code.
 * Reine Textverarbeitung ohne Android, damit sie sich testen lässt.
 */
object CrashSummary {
    /** Der letzte Eintrag des Protokolls (ab der letzten Zeile, die mit „=== “ beginnt), sonst leer. */
    fun lastEntry(log: String): String {
        var start = log.lastIndexOf("=== ")
        while (start > 0 && log[start - 1] != '\n') {
            start = log.lastIndexOf("=== ", start - 1)
        }
        return if (start < 0) "" else log.substring(start)
    }

    /** Die Kopfzeilen (Zeit und Titel) der letzten [count] Einträge, älteste zuerst, ohne das „=== “. */
    fun headlines(log: String, count: Int): List<String> =
        log.lineSequence()
            .filter { it.startsWith("=== ") }
            .map { it.removePrefix("=== ").trim() }
            .toList()
            .takeLast(count.coerceAtLeast(0))

    /**
     * Kürzt einen Eintrag auf höchstens [maxLines] Zeilen. Behalten werden die zwei Kopfzeilen, alle Zeilen, die keine
     * Aufrufzeilen sind (Fehlername, „Caused by“), je die ersten drei Aufrufzeilen danach und bis zu [maxOwnFrames]
     * Aufrufzeilen aus [ownPackage]. Lange Zeilen werden nach [maxLineChars] Zeichen abgeschnitten.
     */
    fun summarize(
        entry: String,
        maxLines: Int = 26,
        maxLineChars: Int = 170,
        ownPackage: String = "app.novatube",
        maxOwnFrames: Int = 8,
    ): String {
        val lines = entry.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var framesSinceHeader = 0
        var ownFrames = 0
        for ((index, line) in lines.withIndex()) {
            val isFrame = line.startsWith("at ")
            val keep = when {
                index < 2 -> true
                line.startsWith("...") -> false
                !isFrame -> {
                    framesSinceHeader = 0
                    true
                }
                else -> {
                    framesSinceHeader += 1
                    if (framesSinceHeader <= 3) {
                        true
                    } else if (line.contains(ownPackage) && ownFrames < maxOwnFrames) {
                        ownFrames += 1
                        true
                    } else {
                        false
                    }
                }
            }
            if (keep) out.add(shorten(line, maxLineChars))
            if (out.size >= maxLines) break
        }
        return out.joinToString("\n")
    }

    private fun shorten(line: String, maxChars: Int): String =
        if (line.length <= maxChars) line else line.take((maxChars - 1).coerceAtLeast(1)) + "…"
}
