package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeJsonTest {

    private fun urls(text: String?) = SafeJson.list(text) { arr, i -> arr.getJSONObject(i).getString("url") }

    @Test
    fun gueltigeListe_wirdKomplettGelesen() {
        val r = urls("""[{"url":"a"},{"url":"b"},{"url":"c"}]""")
        assertEquals(listOf("a", "b", "c"), r.items)
        assertEquals(0, r.skipped)
        assertFalse(r.damaged)
    }

    @Test
    fun einKaputterEintrag_kostetNurIhn() {
        val r = urls("""[{"url":"a"},{"name":"ohne url"},{"url":"c"},"kein objekt"]""")
        assertEquals(listOf("a", "c"), r.items)
        assertEquals(2, r.skipped)
        assertTrue(r.damaged)
        assertFalse(r.unreadable)
    }

    @Test
    fun keineListe_giltAlsNichtLesbar_undIstLeer() {
        val r = urls("""{"url":"a"}""")
        assertTrue(r.items.isEmpty())
        assertTrue(r.unreadable)
        assertTrue(r.damaged)
    }

    @Test
    fun abgeschnittenerText_giltAlsNichtLesbar() {
        val r = urls("""[{"url":"a"},{"url":""")
        assertTrue(r.items.isEmpty())
        assertTrue(r.unreadable)
    }

    @Test
    fun leerOderNull_istLeer_aberNichtBeschaedigt() {
        for (text in listOf(null, "", "   ", "[]")) {
            val r = urls(text)
            assertTrue(r.items.isEmpty())
            assertFalse("Text: $text", r.damaged)
        }
    }

    @Test
    fun textliste_wirdEinzelnGelesen() {
        val r = SafeJson.list("""["eins", "zwei", ["verschachtelt"]]""") { arr, i -> arr.getString(i) }
        assertEquals(listOf("eins", "zwei"), r.items.take(2))
        assertTrue(r.items.size >= 2)
    }

    @Test
    fun wirftDieAuswertung_wirdDerEintragUebersprungen() {
        val r = SafeJson.list("""[1, 2, 3]""") { arr, i ->
            if (arr.getInt(i) == 2) error("kaputt") else arr.getInt(i)
        }
        assertEquals(listOf(1, 3), r.items)
        assertEquals(1, r.skipped)
    }
}
