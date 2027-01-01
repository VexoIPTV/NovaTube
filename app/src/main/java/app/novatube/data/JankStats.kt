package app.novatube.data

/** Messwerte eines Bildschirms: wie viele Bilder es gab und wie viele davon zu spät kamen. */
data class JankScreen(
    val name: String,
    val frames: Int,
    /** Langsam: Abstand zwischen zwei Bildern ab 24 ms (weniger als 50 ms). */
    val slow: Int,
    /** Ruckelnd: Abstand ab 50 ms bis 100 ms. */
    val janky: Int,
    /** Standbild: Abstand über 100 ms. */
    val frozen: Int,
    /** Größter gemessener Abstand in Millisekunden. */
    val worstMs: Long,
) {
    /** Alle Bilder, die nicht normal waren. */
    val bad: Int get() = slow + janky + frozen
}

/**
 * Sammelt die Abstände zwischen zwei Bildern (in Millisekunden) getrennt nach Bildschirm und macht daraus kurze
 * deutsche Textzeilen. Normal sind unter 24 ms (das sind rund 40 Bilder pro Sekunde oder mehr). Abstände über
 * 1000 ms zählen nicht: Das sind Pausen (Bildschirm aus, Player im Hintergrund), kein Ruckeln.
 * Reine Logik ohne Android, damit sie sich testen lässt. Alle Aufrufe sind thread-sicher und legen pro Bild
 * nichts Neues im Speicher an (nur beim ersten Bild eines neuen Bildschirms).
 */
class JankBook(
    private val maxScreens: Int = MAX_SCREENS,
    private val minFrames: Int = MIN_FRAMES,
) {
    private class Counts {
        var frames = 0
        var slow = 0
        var janky = 0
        var frozen = 0
        var worstMs = 0L
    }

    private val byScreen = HashMap<String, Counts>()

    /** Nimmt einen Bildabstand auf. Null, Negatives und alles über 1000 ms wird ignoriert. */
    @Synchronized
    fun addFrame(screen: String, deltaMs: Long) {
        if (deltaMs <= 0L || deltaMs > PAUSE_ABOVE_MS) return
        var counts = byScreen[screen]
        if (counts == null) {
            // Bildschirme über dem Limit werden nicht mehr gemerkt; die schon bekannten zählen weiter.
            if (byScreen.size >= maxScreens) return
            counts = Counts()
            byScreen[screen] = counts
        }
        counts.frames += 1
        if (deltaMs >= NORMAL_BELOW_MS) {
            if (deltaMs < SLOW_BELOW_MS) {
                counts.slow += 1
            } else if (deltaMs <= JANKY_UP_TO_MS) {
                counts.janky += 1
            } else {
                counts.frozen += 1
            }
        }
        if (deltaMs > counts.worstMs) counts.worstMs = deltaMs
    }

    /** Alles löschen. */
    @Synchronized
    fun reset() {
        byScreen.clear()
    }

    /** Die Bildschirme mit genug Bildern, der mit dem höchsten Anteil schlechter Bilder zuerst. */
    @Synchronized
    fun screens(): List<JankScreen> {
        val list = ArrayList<JankScreen>(byScreen.size)
        for ((name, c) in byScreen) {
            if (c.frames >= minFrames) {
                list.add(JankScreen(name, c.frames, c.slow, c.janky, c.frozen, c.worstMs))
            }
        }
        list.sortWith(WORST_FIRST)
        return list
    }

    /** Eine kurze Zeile je Bildschirm, der Schlechteste zuerst. Leer, solange noch zu wenig gemessen wurde. */
    fun lines(): List<String> = screens().map { describe(it) }

    companion object {
        /** Darunter gilt ein Bildabstand als normal. */
        const val NORMAL_BELOW_MS = 24L

        /** Ab hier (bis [JANKY_UP_TO_MS]) gilt ein Bildabstand als ruckelnd. */
        const val SLOW_BELOW_MS = 50L

        /** Bis hier (einschließlich) ruckelt es; darüber ist es ein Standbild. */
        const val JANKY_UP_TO_MS = 100L

        /** Längere Abstände sind Pausen und werden nicht gezählt. */
        const val PAUSE_ABOVE_MS = 1000L

        /** So viele Bildschirme werden höchstens gemerkt. */
        const val MAX_SCREENS = 24

        /** Bildschirme mit weniger Bildern sind zu ungenau und werden nicht aufgeführt. */
        const val MIN_FRAMES = 60

        /** Erklärung für die Anzeige am Fernseher. */
        const val LEGEND = "Abstand zwischen zwei Bildern: langsam ab $NORMAL_BELOW_MS ms, ruckelnd ab $SLOW_BELOW_MS ms, " +
            "Standbild über $JANKY_UP_TO_MS ms. Je weniger, desto flüssiger."

        // Anteile ohne Kommazahlen vergleichen (bad / frames); bei Gleichstand zählen Standbilder, dann Ruckeln, dann der größte Abstand.
        private val WORST_FIRST = Comparator<JankScreen> { a, b ->
            val left = a.bad.toLong() * b.frames
            val right = b.bad.toLong() * a.frames
            when {
                left != right -> right.compareTo(left)
                a.frozen != b.frozen -> b.frozen.compareTo(a.frozen)
                a.janky != b.janky -> b.janky.compareTo(a.janky)
                a.worstMs != b.worstMs -> b.worstMs.compareTo(a.worstMs)
                else -> a.name.compareTo(b.name)
            }
        }

        /** Zum Beispiel: „Start: 8 % langsam, 2 % ruckelnd, 0 Standbilder (1520 Bilder, größter Abstand 90 ms)“. */
        fun describe(screen: JankScreen): String =
            screen.name + ": " + percent(screen.slow, screen.frames) + " langsam, " +
                percent(screen.janky, screen.frames) + " ruckelnd, " + frozenText(screen.frozen) +
                " (" + screen.frames + " Bilder, größter Abstand " + screen.worstMs + " ms)"

        /** Ganze Prozent; null bleibt „0 %“, alles unter einem halben Prozent heißt „unter 1 %“. */
        fun percent(count: Int, total: Int): String {
            if (count <= 0 || total <= 0) return "0 %"
            val rounded = (count * 100L + total / 2) / total
            return if (rounded < 1L) "unter 1 %" else "$rounded %"
        }

        private fun frozenText(count: Int): String = if (count == 1) "1 Standbild" else "$count Standbilder"
    }
}
