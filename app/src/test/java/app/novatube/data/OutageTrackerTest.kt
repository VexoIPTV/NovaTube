package app.novatube.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutageTrackerTest {

    @Test
    fun ersterStart_istKeineRueckkehr() {
        val t = OutageTracker()
        assertFalse(t.available("wlan"))
    }

    @Test
    fun ausfallUndDannNetz_istEineRueckkehr_genauEinmal() {
        val t = OutageTracker()
        t.available("wlan")
        t.lost("wlan")
        assertTrue(t.available("wlan2"))
        assertFalse(t.available("lan"))
    }

    @Test
    fun netzWechsel_ohneLuecke_istKeinAusfall() {
        val t = OutageTracker()
        t.available("wlan")
        assertFalse(t.available("lan"))
        t.lost("wlan")
        t.lost("lan")
        assertTrue(t.available("wlan"))
    }

    @Test
    fun einNetzVerlorenAberEinsDa_istKeinAusfall() {
        val t = OutageTracker()
        t.available("a")
        t.available("b")
        t.lost("a")
        assertFalse(t.available("c"))
    }

    @Test
    fun mehrereAusfaelle_zaehlenJedesMal() {
        val t = OutageTracker()
        t.available("a")
        t.lost("a")
        assertTrue(t.available("a"))
        t.lost("a")
        assertTrue(t.available("a"))
    }
}
