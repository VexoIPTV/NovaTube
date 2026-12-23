package app.novatube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft die reine Rechenlogik hinter der weichen Anzeige beim Abspielen und Spulen. */
class SeekSmoothingTest {
    @Test
    fun hochrechnungLaeuftMitTempoWeiter() {
        assertEquals(10_100L, SeekSmoothing.estimate(10_000L, 100L, 1f, true, 60_000L))
        assertEquals(10_200L, SeekSmoothing.estimate(10_000L, 100L, 2f, true, 60_000L))
        assertEquals(10_050L, SeekSmoothing.estimate(10_000L, 100L, 0.5f, true, 60_000L))
    }

    @Test
    fun hochrechnungStehtBeiPauseUndPuffern() {
        assertEquals(10_000L, SeekSmoothing.estimate(10_000L, 900L, 1f, false, 60_000L))
    }

    @Test
    fun hochrechnungLaeuftNichtWeitDavon() {
        // Bleibt die Meldung der Position aus, wird nur begrenzt weitergerechnet.
        assertEquals(10_000L + SeekSmoothing.MAX_AHEAD_MS, SeekSmoothing.estimate(10_000L, 30_000L, 1f, true, 0L))
    }

    @Test
    fun hochrechnungBleibtInDerDauer() {
        assertEquals(60_000L, SeekSmoothing.estimate(59_900L, 1_000L, 1f, true, 60_000L))
        assertEquals(0L, SeekSmoothing.estimate(-50L, 0L, 1f, false, 60_000L))
    }

    @Test
    fun hochrechnungMitUnsinnigenWerten() {
        assertEquals(10_000L, SeekSmoothing.estimate(10_000L, -500L, 1f, true, 60_000L))
        // Tempo NaN wird wie 1x behandelt, absurdes Tempo wird begrenzt.
        assertEquals(10_100L, SeekSmoothing.estimate(10_000L, 100L, Float.NaN, true, 60_000L))
        assertEquals(10_400L, SeekSmoothing.estimate(10_000L, 100L, 100f, true, 60_000L))
    }

    @Test
    fun zielBeimSpulenIstDieSpulPosition() {
        assertEquals(30_000L, SeekSmoothing.target(30_000L, 10_000L, 100L, 1f, true, 60_000L))
        assertEquals(60_000L, SeekSmoothing.target(99_000L, 10_000L, 100L, 1f, true, 60_000L))
        assertEquals(10_100L, SeekSmoothing.target(null, 10_000L, 100L, 1f, true, 60_000L))
    }

    @Test
    fun schrittNaehertSichOhneUeberschwingen() {
        var value = 0f
        var last = 0f
        repeat(120) {
            value = SeekSmoothing.step(value, 10_000f, 16f, 85f)
            assertTrue(value >= last)
            assertTrue(value <= 10_000f)
            last = value
        }
        assertEquals(10_000f, value, 1f)
    }

    @Test
    fun schrittIstUnabhaengigVonDerBildrate() {
        // Zwei Bilder zu 8 ms ergeben etwa das Gleiche wie ein Bild zu 16 ms.
        val one = SeekSmoothing.step(0f, 1_000f, 16f, 85f)
        val two = SeekSmoothing.step(SeekSmoothing.step(0f, 1_000f, 8f, 85f), 1_000f, 8f, 85f)
        assertEquals(one, two, 1f)
    }

    @Test
    fun schrittOhneZeitBleibtStehen() {
        assertEquals(500f, SeekSmoothing.step(500f, 1_000f, 0f, 85f), 0f)
        assertEquals(500f, SeekSmoothing.step(500f, 1_000f, -5f, 85f), 0f)
        assertEquals(500f, SeekSmoothing.step(500f, 1_000f, 16f, 0f), 0f)
    }

    @Test
    fun sehrNaheWerteRastenAufDemZielEin() {
        assertEquals(1_000f, SeekSmoothing.step(999.5f, 1_000f, 16f, 85f), 0f)
    }

    @Test
    fun langesBildLaesstDieAnzeigeNichtSpringen() {
        // Ein Ruckler von einer Sekunde wirkt wie ein Bild von 100 ms, nicht wie ein Sprung ans Ziel.
        val value = SeekSmoothing.step(0f, 10_000f, 1_000f, 85f)
        assertTrue(value < 9_000f)
        assertTrue(value > 0f)
    }

    @Test
    fun beimAbspielenKeinKleinesZurueckLaufen() {
        // Die gemeldete Position liegt 150 ms hinter der Anzeige: stehen bleiben statt zurücklaufen.
        assertEquals(5_000f, SeekSmoothing.follow(5_000f, 4_850f, 16f, false), 0f)
        // Beim Spulen läuft die Anzeige dagegen auch rückwärts.
        assertTrue(SeekSmoothing.follow(5_000f, 4_850f, 16f, true) < 5_000f)
    }

    @Test
    fun beimAbspielenGrosserSprungZurueckLaeuft() {
        // Ein echter Sprung zurück (zum Beispiel −10 Sekunden) wird mitgemacht.
        assertTrue(SeekSmoothing.follow(20_000f, 10_000f, 16f, false) < 20_000f)
    }

    @Test
    fun grosseSpruengeLaufenSchneller() {
        val small = SeekSmoothing.follow(0f, 1_000f, 16f, false)
        val big = SeekSmoothing.follow(0f, 20_000f, 16f, false)
        // Anteil des zurückgelegten Wegs: bei großen Sprüngen mit der schnellen Konstante größer.
        assertTrue(big / 20_000f > small / 1_000f)
    }

    @Test
    fun klemmenUndAnteil() {
        assertEquals(0L, SeekSmoothing.clamp(-5L, 100L))
        assertEquals(100L, SeekSmoothing.clamp(500L, 100L))
        assertEquals(500L, SeekSmoothing.clamp(500L, 0L))
        assertEquals(0.5f, SeekSmoothing.fraction(50f, 100L), 0f)
        assertEquals(1f, SeekSmoothing.fraction(500f, 100L), 0f)
        assertEquals(0f, SeekSmoothing.fraction(50f, 0L), 0f)
    }
}
