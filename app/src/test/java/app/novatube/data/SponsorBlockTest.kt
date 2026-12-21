package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockTest {

    @Test
    fun label_uebersetztDieKategorien() {
        assertEquals("Sponsorenblock", SponsorBlock.label("sponsor"))
        assertEquals("Abspann", SponsorBlock.label("outro"))
        assertEquals("Nicht-Musik-Teil", SponsorBlock.label("music_offtopic"))
    }

    @Test
    fun label_unbekannteKategorie_hatEinenAllgemeinenNamen() {
        assertEquals("Abschnitt", SponsorBlock.label("gibt-es-nicht"))
    }

    @Test
    fun jedeBekannteKategorie_hatEinenEigenenNamen() {
        val labels = SponsorBlock.allCategories.map { SponsorBlock.label(it) }
        assertEquals(SponsorBlock.allCategories.size, labels.toSet().size)
        assertTrue("Abschnitt" !in labels)
    }
}
