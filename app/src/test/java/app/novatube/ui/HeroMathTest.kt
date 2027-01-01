package app.novatube.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft die reine Rechnung hinter dem Übergang „Karte wächst zum Video“. */
class HeroMathTest {
    private val eps = 0.001f

    @Test
    fun modusJeAnimationsStufe() {
        // Aus: gar kein Übergang.
        assertEquals(HeroMode.Off, HeroMath.mode(motionEnabled = false, motionRise = false))
        assertEquals(HeroMode.Off, HeroMath.mode(motionEnabled = false, motionRise = true))
        // Reduziert: nur einblenden, ohne Wachsen.
        assertEquals(HeroMode.Fade, HeroMath.mode(motionEnabled = true, motionRise = false))
        // Voll: von der Karte aus wachsen.
        assertEquals(HeroMode.Grow, HeroMath.mode(motionEnabled = true, motionRise = true))
    }

    @Test
    fun gueltigeKarteImFensterIstBrauchbar() {
        assertTrue(HeroMath.isUsable(100f, 200f, 400f, 225f, 1920f, 1080f))
        // Ganz am Rand, aber noch komplett im Bild.
        assertTrue(HeroMath.isUsable(0f, 0f, 400f, 225f, 1920f, 1080f))
        assertTrue(HeroMath.isUsable(1520f, 855f, 400f, 225f, 1920f, 1080f))
    }

    @Test
    fun leereOderNegativeFlaecheIstUnbrauchbar() {
        assertFalse(HeroMath.isUsable(100f, 100f, 0f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, 0f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, -400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, -225f, 1920f, 1080f))
    }

    @Test
    fun fensterOhneGroesseIstUnbrauchbar() {
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, 225f, 0f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, 225f, 1920f, 0f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, 225f, -1f, -1f))
    }

    @Test
    fun ungueltigeZahlenSindUnbrauchbar() {
        assertFalse(HeroMath.isUsable(Float.NaN, 100f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, Float.NaN, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, Float.NaN, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, Float.POSITIVE_INFINITY, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(Float.NEGATIVE_INFINITY, 100f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 100f, 400f, 225f, Float.NaN, 1080f))
    }

    @Test
    fun karteAusserhalbDesFenstersIstUnbrauchbar() {
        // Links, rechts, oben und unten komplett draußen.
        assertFalse(HeroMath.isUsable(-500f, 100f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(1920f, 100f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, -300f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 1080f, 400f, 225f, 1920f, 1080f))
    }

    @Test
    fun nurTeilweiseSichtbareKarte() {
        // Drei Viertel sichtbar: brauchbar.
        assertTrue(HeroMath.isUsable(-100f, 100f, 400f, 225f, 1920f, 1080f))
        // Genau die Hälfte sichtbar: noch brauchbar.
        assertTrue(HeroMath.isUsable(-200f, 100f, 400f, 225f, 1920f, 1080f))
        // Nur ein Viertel sichtbar: kein Übergang.
        assertFalse(HeroMath.isUsable(-300f, 100f, 400f, 225f, 1920f, 1080f))
        assertFalse(HeroMath.isUsable(100f, 1080f - 50f, 400f, 225f, 1920f, 1080f))
    }

    @Test
    fun vollbildIstDasGanzeFenster() {
        val full = HeroMath.fullscreen(1920f, 1080f)
        assertEquals(0f, full.left, eps)
        assertEquals(0f, full.top, eps)
        assertEquals(1920f, full.width, eps)
        assertEquals(1080f, full.height, eps)
        assertEquals(1920f, full.right, eps)
        assertEquals(1080f, full.bottom, eps)
    }

    @Test
    fun rechteckAmAnfangUndEnde() {
        val card = HeroRect(100f, 200f, 400f, 225f)
        val full = HeroMath.fullscreen(1920f, 1080f)
        val start = HeroMath.lerp(card, full, 0f)
        assertEquals(card.left, start.left, eps)
        assertEquals(card.top, start.top, eps)
        assertEquals(card.width, start.width, eps)
        assertEquals(card.height, start.height, eps)
        val end = HeroMath.lerp(card, full, 1f)
        assertEquals(0f, end.left, eps)
        assertEquals(0f, end.top, eps)
        assertEquals(1920f, end.width, eps)
        assertEquals(1080f, end.height, eps)
    }

    @Test
    fun rechteckInDerMitte() {
        val card = HeroRect(100f, 200f, 400f, 225f)
        val full = HeroMath.fullscreen(1920f, 1080f)
        val mid = HeroMath.lerp(card, full, 0.5f)
        // Linke und obere Kante laufen auf 0, rechte und untere auf die Fenstergrenze.
        assertEquals(50f, mid.left, eps)
        assertEquals(100f, mid.top, eps)
        assertEquals((500f + 1920f) / 2f, mid.right, eps)
        assertEquals((425f + 1080f) / 2f, mid.bottom, eps)
        assertEquals(mid.right - mid.left, mid.width, eps)
        assertEquals(mid.bottom - mid.top, mid.height, eps)
    }

    @Test
    fun fortschrittWirdBegrenzt() {
        val card = HeroRect(100f, 200f, 400f, 225f)
        val full = HeroMath.fullscreen(1920f, 1080f)
        val before = HeroMath.lerp(card, full, -3f)
        assertEquals(card.width, before.width, eps)
        val after = HeroMath.lerp(card, full, 7f)
        assertEquals(1920f, after.width, eps)
        val broken = HeroMath.lerp(card, full, Float.NaN)
        assertEquals(card.left, broken.left, eps)
        assertEquals(card.height, broken.height, eps)
        assertEquals(0f, HeroMath.clamp01(Float.NaN), eps)
        assertEquals(1f, HeroMath.clamp01(Float.POSITIVE_INFINITY), eps)
    }

    @Test
    fun zahlenMischen() {
        assertEquals(10f, HeroMath.lerp(10f, 20f, 0f), eps)
        assertEquals(15f, HeroMath.lerp(10f, 20f, 0.5f), eps)
        assertEquals(20f, HeroMath.lerp(10f, 20f, 1f), eps)
        assertEquals(20f, HeroMath.lerp(10f, 20f, 2f), eps)
    }

    @Test
    fun streckungVomFensterZurKarte() {
        val full = HeroMath.fullscreen(1920f, 1080f)
        assertEquals(1f, HeroMath.scaleX(full, 1920f), eps)
        assertEquals(1f, HeroMath.scaleY(full, 1080f), eps)
        val card = HeroRect(100f, 200f, 480f, 270f)
        assertEquals(0.25f, HeroMath.scaleX(card, 1920f), eps)
        assertEquals(0.25f, HeroMath.scaleY(card, 1080f), eps)
        // Ohne Fenstergröße keine Teilung durch 0.
        assertEquals(1f, HeroMath.scaleX(card, 0f), eps)
        assertEquals(1f, HeroMath.scaleY(card, 0f), eps)
    }

    @Test
    fun eckenradiusSchrumpftBisNull() {
        assertEquals(24f, HeroMath.cornerRadius(24f, 0f), eps)
        assertEquals(12f, HeroMath.cornerRadius(24f, 0.5f), eps)
        assertEquals(0f, HeroMath.cornerRadius(24f, 1f), eps)
        assertEquals(0f, HeroMath.cornerRadius(24f, 5f), eps)
        assertEquals(24f, HeroMath.cornerRadius(24f, Float.NaN), eps)
    }
}
