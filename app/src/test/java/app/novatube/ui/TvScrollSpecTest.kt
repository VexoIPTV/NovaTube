package app.novatube.ui

import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Container 1000, vorne 100 Platz (lead), hinten 50 vom Nächsten sichtbar (peek): sichtbar ist also 100 bis 950. */
@OptIn(ExperimentalFoundationApi::class)
class TvScrollSpecTest {

    private val spec = TvScrollSpec(lead = 100f, peek = 50f, animation = spring())

    @Test
    fun innerhalbDerRaender_bleibtDieListeStehen() {
        assertEquals(0f, spec.calculateScrollDistance(offset = 200f, size = 300f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun amAnfangsrand_gleitetNachVorne() {
        // Eintrag beginnt bei 40, soll bei 100 beginnen: 60 nach hinten (negativ = zurück).
        assertEquals(-60f, spec.calculateScrollDistance(offset = 40f, size = 200f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun amEndrand_gleitetSoWeit_dassPeekPlatzBleibt() {
        // Eintrag endet bei 1000, erlaubt ist bis 950: 50 weiter.
        assertEquals(50f, spec.calculateScrollDistance(offset = 700f, size = 300f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun einPixelToleranz_verhindertZittern() {
        assertEquals(0f, spec.calculateScrollDistance(offset = 99.5f, size = 200f, containerSize = 1000f), 0.001f)
        assertEquals(-1.5f, spec.calculateScrollDistance(offset = 98.5f, size = 200f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun eintragGenauSoGross_dassErNochPasst_wirdNichtBewegt() {
        // 850 + 100 + 50 = 1000: passt gerade noch.
        assertEquals(0f, spec.calculateScrollDistance(offset = 100f, size = 850f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun groesserAlsDerContainer_legtDenAnfangAnDenRand() {
        assertEquals(200f, spec.calculateScrollDistance(offset = 300f, size = 1000f, containerSize = 1000f), 0.001f)
    }

    @Test
    fun animationWirdDurchgereicht() {
        val animation = spring<Float>()
        assertSame(animation, TvScrollSpec(10f, 10f, animation).scrollAnimationSpec)
    }
}
