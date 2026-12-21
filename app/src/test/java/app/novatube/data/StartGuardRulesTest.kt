package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartGuardRulesTest {

    @Test
    fun gelungenerStart_setztDenZaehlerZurueck() {
        assertEquals(0, StartGuardRules.nextEarly(previousStartUnstable = false, early = 5))
    }

    @Test
    fun misslungenerStart_zaehltHoch() {
        assertEquals(1, StartGuardRules.nextEarly(previousStartUnstable = true, early = 0))
        assertEquals(2, StartGuardRules.nextEarly(previousStartUnstable = true, early = 1))
    }

    @Test
    fun sicherUndNormal_haengtAnDerSchwelle() {
        assertFalse(StartGuardRules.safeMode(0))
        assertFalse(StartGuardRules.safeMode(1))
        assertTrue(StartGuardRules.safeMode(2))
        assertTrue(StartGuardRules.safeMode(3))
    }

    @Test
    fun zweiAbstuerzeHintereinander_loesenDenSicherenStartAus() {
        var early = 0
        var unstable = false
        // Start 1 stürzt ab, Start 2 stürzt ab, Start 3 ist der sichere.
        val modes = mutableListOf<Boolean>()
        repeat(3) {
            early = StartGuardRules.nextEarly(unstable, early)
            modes.add(StartGuardRules.safeMode(early))
            unstable = true
        }
        assertEquals(listOf(false, false, true), modes)
    }

    @Test
    fun einGelungenerStartDazwischen_verhindertDenSicherenStart() {
        var early = 0
        var unstable = false
        early = StartGuardRules.nextEarly(unstable, early)
        unstable = true // Start 1 abgestürzt
        early = StartGuardRules.nextEarly(unstable, early)
        unstable = false // Start 2 lief lange genug
        early = StartGuardRules.nextEarly(unstable, early)
        unstable = true // Start 3 abgestürzt
        early = StartGuardRules.nextEarly(unstable, early)
        assertFalse(StartGuardRules.safeMode(early))
    }

    @Test
    fun startGiltNachZwanzigSekundenAlsGelungen() {
        assertEquals(20_000L, StartGuardRules.STABLE_AFTER_MS)
    }
}

class UpdateCheckTest {

    @Test
    fun passendeGroesse_istVollstaendig() {
        assertTrue(UpdateCheck.complete(13_000_000L, 13_000_000L))
    }

    @Test
    fun abgebrochenerDownload_istUnvollstaendig() {
        assertFalse(UpdateCheck.complete(13_000_000L, 9_000_000L))
    }

    @Test
    fun ohneGroessenangabe_zaehltNurDieMindestgroesse() {
        assertTrue(UpdateCheck.complete(-1L, 13_000_000L))
        assertFalse(UpdateCheck.complete(-1L, 200_000L))
        assertFalse(UpdateCheck.complete(0L, 0L))
    }

    @Test
    fun zuKleineDatei_istNieVollstaendig() {
        assertFalse(UpdateCheck.complete(500_000L, 500_000L))
        assertTrue(UpdateCheck.complete(500_000L, 500_000L, minBytes = 100_000L))
    }
}
