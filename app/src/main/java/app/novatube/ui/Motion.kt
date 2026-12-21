package app.novatube.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp

/** Gemeinsame Bewegungswerte: weiche Kurven statt harter Schritte. */
object Motion {
    /** Schnell los, lang auslaufend: für alles, was ins Bild kommt. */
    val decelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Sanft anlaufend: für alles, was das Bild verlässt. */
    val accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** Scrollen beim Wechseln des Fokus: ohne Nachschwingen, aber deutlich weicher als der Standard. */
    val scroll: AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 340f)

    /** Auswahl-Vergrößerung: ein ganz kleines Nachfedern lässt Karten lebendig wirken. */
    val focusScale: AnimationSpec<Float> = spring(dampingRatio = 0.62f, stiffness = 480f)
}

/**
 * Scroll-Verhalten für Listen und Reihen: Der fokussierte Eintrag wird nur bewegt, wenn er an den Rand kommt.
 * Dann gleitet die Liste so weit, dass vorne [lead] Platz bleibt und hinten [peek] vom nächsten Eintrag zu sehen ist.
 */
@OptIn(ExperimentalFoundationApi::class)
class TvScrollSpec(
    private val lead: Float,
    private val peek: Float,
    private val animation: AnimationSpec<Float>,
) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> get() = animation

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val end = offset + size
        val limit = containerSize - peek
        // Eintrag größer als der sichtbare Bereich: den Anfang an den Rand legen.
        if (size + lead + peek > containerSize) return offset - lead
        return when {
            offset < lead - 1f -> offset - lead
            end > limit + 1f -> end - limit
            else -> 0f
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberTvScrollSpec(lead: Dp, peek: Dp): BringIntoViewSpec {
    val density = LocalDensity.current
    return remember(density.density, lead, peek) {
        TvScrollSpec(with(density) { lead.toPx() }, with(density) { peek.toPx() }, Motion.scroll)
    }
}
