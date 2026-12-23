package app.novatube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft, welche Kapitelnamen unter der Suchleiste gezeigt werden. */
class ChapterLabelLogicTest {
    private val starts = listOf(0L, 195_000L, 552_000L, 880_000L, 1_150_000L)
    private val duration = 1_338_000L

    @Test
    fun aktuellesKapitelWirdGefunden() {
        assertEquals(0, ChapterLabelLogic.currentIndex(starts, 0L))
        assertEquals(1, ChapterLabelLogic.currentIndex(starts, 200_000L))
        assertEquals(4, ChapterLabelLogic.currentIndex(starts, duration))
        assertEquals(-1, ChapterLabelLogic.currentIndex(listOf(5_000L, 9_000L), 1_000L))
    }

    @Test
    fun weitAuseinanderLiegendeKapitelBekommenAlleEinenNamen() {
        assertEquals(listOf(0, 1, 2, 3, 4), ChapterLabelLogic.select(starts, duration, 600_000L))
    }

    @Test
    fun zuNaheKapitelWerdenAusgelassen() {
        // Zwei Kapitel mit nur 30 Sekunden Abstand in einem langen Video: nur eins bekommt einen Namen.
        val close = listOf(0L, 600_000L, 630_000L, 1_200_000L)
        val shown = ChapterLabelLogic.select(close, 1_800_000L, 10_000L)
        assertTrue(shown.contains(0))
        assertEquals(1, shown.count { it == 1 || it == 2 })
    }

    @Test
    fun dasAktuelleKapitelBleibtImmerSichtbar() {
        val close = listOf(0L, 600_000L, 630_000L, 1_200_000L)
        // Position im dritten Kapitel: dessen Name hat Vorrang vor dem zweiten.
        val shown = ChapterLabelLogic.select(close, 1_800_000L, 640_000L)
        assertTrue(shown.contains(2))
        assertTrue(!shown.contains(1))
    }

    @Test
    fun ohneKapitelOderDauerNichts() {
        assertTrue(ChapterLabelLogic.select(emptyList(), duration, 0L).isEmpty())
        assertTrue(ChapterLabelLogic.select(listOf(0L), duration, 0L).isEmpty())
        assertTrue(ChapterLabelLogic.select(starts, 0L, 0L).isEmpty())
    }

    @Test
    fun reihenfolgeEntsprichtDenKapiteln() {
        val shown = ChapterLabelLogic.select(starts, duration, 1_200_000L)
        assertEquals(shown.sorted(), shown)
    }
}
