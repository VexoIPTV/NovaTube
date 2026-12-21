package app.novatube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft die reine Logik hinter Animations-Stufe, Oberflächengröße, Bildrand und „Nochmal Zurück“. */
class UiTuningTest {
    @Test
    fun unbekannteStufeWirdZuVoll() {
        assertEquals(UiTuning.MOTION_FULL, UiTuning.motionLevel(-1))
        assertEquals(UiTuning.MOTION_FULL, UiTuning.motionLevel(7))
        assertEquals(UiTuning.MOTION_REDUCED, UiTuning.motionLevel(1))
        assertEquals(UiTuning.MOTION_OFF, UiTuning.motionLevel(2))
    }

    @Test
    fun dauerJeStufe() {
        assertEquals(300, UiTuning.scaledDuration(UiTuning.MOTION_FULL, 300))
        assertEquals(150, UiTuning.scaledDuration(UiTuning.MOTION_REDUCED, 300))
        assertEquals(0, UiTuning.scaledDuration(UiTuning.MOTION_OFF, 300))
        // Sehr kurze Zeiten werden nicht zu 0, solange animiert wird.
        assertEquals(1, UiTuning.scaledDuration(UiTuning.MOTION_REDUCED, 1))
        assertEquals(0, UiTuning.scaledDuration(UiTuning.MOTION_FULL, 0))
        // Ein kaputter gespeicherter Wert verhält sich wie „Voll“.
        assertEquals(300, UiTuning.scaledDuration(99, 300))
    }

    @Test
    fun stufenWechselnReihum() {
        assertEquals(UiTuning.MOTION_REDUCED, UiTuning.nextMotion(UiTuning.MOTION_FULL))
        assertEquals(UiTuning.MOTION_OFF, UiTuning.nextMotion(UiTuning.MOTION_REDUCED))
        assertEquals(UiTuning.MOTION_FULL, UiTuning.nextMotion(UiTuning.MOTION_OFF))
        assertEquals("Voll", UiTuning.motionLabel(0))
        assertEquals("Reduziert", UiTuning.motionLabel(1))
        assertEquals("Aus", UiTuning.motionLabel(2))
    }

    @Test
    fun groessenFaktoren() {
        assertEquals(0.9f, UiTuning.scaleFactor(90), 0.0001f)
        assertEquals(1.0f, UiTuning.scaleFactor(100), 0.0001f)
        assertEquals(1.15f, UiTuning.scaleFactor(115), 0.0001f)
        assertEquals(1.3f, UiTuning.scaleFactor(130), 0.0001f)
    }

    @Test
    fun ungueltigeGroesseWirdZurNaechstenErlaubten() {
        assertEquals(0.9f, UiTuning.scaleFactor(0), 0.0001f)
        assertEquals(90, UiTuning.nearestSize(0))
        assertEquals(130, UiTuning.nearestSize(500))
        assertEquals(115, UiTuning.nearestSize(113))
        assertEquals("Normal (100 %)", UiTuning.sizeLabel(100))
    }

    @Test
    fun groessenWechselnReihum() {
        assertEquals(100, UiTuning.nextSize(90))
        assertEquals(115, UiTuning.nextSize(100))
        assertEquals(130, UiTuning.nextSize(115))
        assertEquals(90, UiTuning.nextSize(130))
    }

    @Test
    fun bildrandWechseltReihum() {
        assertEquals(16, UiTuning.nextOverscan(0))
        assertEquals(32, UiTuning.nextOverscan(16))
        assertEquals(48, UiTuning.nextOverscan(32))
        assertEquals(0, UiTuning.nextOverscan(48))
        assertEquals(32, UiTuning.nearestOverscan(30))
        assertEquals("Kein Rand", UiTuning.overscanLabel(0))
        assertEquals("32 dp", UiTuning.overscanLabel(32))
    }

    @Test
    fun randBleibtAmBildschirmGleichBreit() {
        // Mit Faktor 1,3 sind 32 dp der Oberfläche 32 / 1,3 Einheiten: am Bildschirm wieder 32 dp.
        val scaled = UiTuning.compensatedMarginDp(32, 1.3f)
        assertEquals(32f, scaled * 1.3f, 0.001f)
        assertEquals(0f, UiTuning.compensatedMarginDp(0, 1.15f), 0.0001f)
        // Ein ungültiger Faktor teilt nie durch null.
        assertEquals(16f, UiTuning.compensatedMarginDp(16, 0f), 0.0001f)
    }

    @Test
    fun zweitesZurueckBeendetNurInnerhalbDerZeit() {
        assertFalse(ExitConfirm.isConfirmed(ExitConfirm.NONE, 10_000L))
        assertTrue(ExitConfirm.isConfirmed(10_000L, 10_000L))
        assertTrue(ExitConfirm.isConfirmed(10_000L, 12_500L))
        assertFalse(ExitConfirm.isConfirmed(10_000L, 12_501L))
        // Eine Uhr, die rückwärts springt, zählt nicht als Bestätigung.
        assertFalse(ExitConfirm.isConfirmed(10_000L, 9_000L))
    }
}
