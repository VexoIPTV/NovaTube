package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft die Ruckel-Auswertung: Grenzen der Stufen, Pausen, Mindestzahl, Reihenfolge, Limit und Textformat. */
class JankStatsTest {
    private fun JankBook.add(screen: String, deltaMs: Long, times: Int = 1) {
        repeat(times) { addFrame(screen, deltaMs) }
    }

    private fun JankBook.screen(name: String): JankScreen = screens().first { it.name == name }

    @Test
    fun stufenGrenzen() {
        val book = JankBook(minFrames = 1)
        book.add("A", 1)
        book.add("A", 23)
        book.add("A", 24)
        book.add("A", 49)
        book.add("A", 50)
        book.add("A", 100)
        book.add("A", 101)
        book.add("A", 1000)
        val a = book.screen("A")
        assertEquals(8, a.frames)
        assertEquals(2, a.slow) // 24 und 49
        assertEquals(2, a.janky) // 50 und 100
        assertEquals(2, a.frozen) // 101 und 1000
        assertEquals(6, a.bad)
        assertEquals(1000L, a.worstMs)
    }

    @Test
    fun abstaendeUeber1000MsSindPausenUndZaehlenNicht() {
        val book = JankBook(minFrames = 1)
        book.add("A", 16, 3)
        book.add("A", 1001)
        book.add("A", 5000)
        book.add("A", 60_000)
        val a = book.screen("A")
        assertEquals(3, a.frames)
        assertEquals(0, a.frozen)
        assertEquals(16L, a.worstMs)
    }

    @Test
    fun nullUndNegativeAbstaendeWerdenIgnoriert() {
        val book = JankBook(minFrames = 1)
        book.add("A", 0)
        book.add("A", -5)
        assertTrue(book.screens().isEmpty())
        book.add("A", 16)
        assertEquals(1, book.screen("A").frames)
    }

    @Test
    fun einNurPausenBildschirmLegtKeinenEintragAn() {
        val book = JankBook(minFrames = 1)
        book.add("Pause", 2000, 10)
        assertTrue(book.screens().isEmpty())
    }

    @Test
    fun groessterAbstandNurAusGezaehltenBildern() {
        val book = JankBook(minFrames = 1)
        book.add("A", 90)
        book.add("A", 30)
        book.add("A", 1500)
        assertEquals(90L, book.screen("A").worstMs)
    }

    @Test
    fun mindestensSechzigBilderFuerDieAnzeige() {
        val book = JankBook()
        book.add("Wenig", 30, 59)
        book.add("Genug", 30, 60)
        val lines = book.lines()
        assertEquals(1, lines.size)
        assertTrue(lines[0].startsWith("Genug: "))
        // das 60. Bild holt den Bildschirm in die Liste
        book.add("Wenig", 16)
        assertEquals(2, book.lines().size)
    }

    @Test
    fun leerSolangeNichtsGemessenWurde() {
        assertTrue(JankBook().lines().isEmpty())
    }

    @Test
    fun hoechsterAnteilSchlechterBilderZuerst() {
        val book = JankBook()
        // A: 10 von 100 schlecht (10 %)
        book.add("A", 16, 90)
        book.add("A", 30, 10)
        // B: 40 von 200 schlecht (20 %)
        book.add("B", 16, 160)
        book.add("B", 60, 40)
        // C: nichts schlecht
        book.add("C", 16, 100)
        // D: viele schlechte Bilder, aber nur 5 % (50 von 1000)
        book.add("D", 16, 950)
        book.add("D", 30, 50)
        val names = book.screens().map { it.name }
        assertEquals(listOf("B", "A", "D", "C"), names)
    }

    @Test
    fun beiGleichemAnteilZaehlenZuerstStandbilderDannRuckeln() {
        val book = JankBook()
        book.add("Langsam", 16, 90)
        book.add("Langsam", 30, 10)
        book.add("Ruckelt", 16, 90)
        book.add("Ruckelt", 70, 10)
        book.add("Steht", 16, 90)
        book.add("Steht", 150, 10)
        val names = book.screens().map { it.name }
        assertEquals(listOf("Steht", "Ruckelt", "Langsam"), names)
    }

    @Test
    fun hoechstensVierundzwanzigBildschirme() {
        val book = JankBook()
        for (i in 0 until 30) book.add("S$i", 16, 60)
        assertEquals(24, book.screens().size)
        assertTrue(book.lines().any { it.startsWith("S23: ") })
        assertFalse(book.lines().any { it.startsWith("S24: ") })
        // schon bekannte Bildschirme zählen weiter, auch wenn das Limit erreicht ist
        book.add("S0", 16)
        book.add("S29", 16, 100)
        assertEquals(61, book.screen("S0").frames)
        assertEquals(24, book.screens().size)
        assertFalse(book.lines().any { it.startsWith("S29: ") })
    }

    @Test
    fun beispielZeileImVorgegebenenFormat() {
        val book = JankBook()
        // 1520 Bilder: 122 langsam (8 %), 30 ruckelnd (2 %), der Rest normal
        book.add("Start", 16, 1368)
        book.add("Start", 30, 122)
        book.add("Start", 60, 29)
        book.add("Start", 90)
        assertEquals(
            listOf("Start: 8 % langsam, 2 % ruckelnd, 0 Standbilder (1520 Bilder, größter Abstand 90 ms)"),
            book.lines(),
        )
    }

    @Test
    fun standbilderEinzahlUndMehrzahl() {
        val one = JankBook()
        one.add("A", 16, 99)
        one.add("A", 200)
        assertTrue(one.lines()[0].contains(", 1 Standbild ("))
        assertFalse(one.lines()[0].contains("Standbilder"))

        val two = JankBook()
        two.add("A", 16, 98)
        two.add("A", 200, 2)
        assertTrue(two.lines()[0].contains(", 2 Standbilder ("))
        assertTrue(two.lines()[0].endsWith("(100 Bilder, größter Abstand 200 ms)"))
    }

    @Test
    fun prozentGerundetUndKleineWerteSichtbar() {
        assertEquals("0 %", JankBook.percent(0, 100))
        assertEquals("0 %", JankBook.percent(5, 0))
        assertEquals("unter 1 %", JankBook.percent(1, 1520))
        assertEquals("1 %", JankBook.percent(1, 150)) // 0,67 % rundet auf 1
        assertEquals("8 %", JankBook.percent(122, 1520))
        assertEquals("2 %", JankBook.percent(30, 1520))
        assertEquals("100 %", JankBook.percent(60, 60))
    }

    @Test
    fun zuruecksetzenLoeschtAlles() {
        val book = JankBook()
        book.add("A", 30, 100)
        assertEquals(1, book.lines().size)
        book.reset()
        assertTrue(book.lines().isEmpty())
        // danach wird wieder normal gezählt
        book.add("A", 16, 60)
        assertEquals(60, book.screen("A").frames)
    }

    @Test
    fun erklaerungNenntDieGrenzen() {
        assertTrue(JankBook.LEGEND.contains("24 ms"))
        assertTrue(JankBook.LEGEND.contains("50 ms"))
        assertTrue(JankBook.LEGEND.contains("100 ms"))
    }
}
