package app.novatube.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring as composeSpring
import androidx.compose.animation.core.tween as composeTween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import app.novatube.data.Store

/** Stufe der Animationen (Einstellung „Animationen“). */
enum class MotionLevel { Full, Reduced, Off }

/**
 * Gemeinsame Bewegungswerte: weiche Kurven statt harter Schritte.
 * Alles hier richtet sich nach der Animations-Stufe aus den Einstellungen:
 * Voll = weiche Übergänge, Reduziert = kürzer und ohne Federn, Aus = alles sofort.
 */
object Motion {
    /** Schnell los, lang auslaufend: für alles, was ins Bild kommt. */
    val decelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Sanft anlaufend: für alles, was das Bild verlässt. */
    val accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    // ---------- Stufe ----------

    /** Aktuelle Stufe. Liest Compose-Zustand: Wer das beim Komponieren oder Zeichnen liest, passt sich beim Umstellen an. */
    val level: MotionLevel
        get() = when (UiTuning.motionLevel(Store.motionLevel)) {
            UiTuning.MOTION_REDUCED -> MotionLevel.Reduced
            UiTuning.MOTION_OFF -> MotionLevel.Off
            else -> MotionLevel.Full
        }

    /** Es wird überhaupt animiert (Voll oder Reduziert). */
    val enabled: Boolean get() = level != MotionLevel.Off

    /** Volle Animationen mit Federn, Aufsteigen und Schimmer. */
    val full: Boolean get() = level == MotionLevel.Full

    /** Eingeblendete Flächen steigen leicht auf und Fenster wachsen heran (nur bei „Voll“). */
    val rise: Boolean get() = full

    /** Ladeplatzhalter schimmern (nur bei „Voll“). */
    val shimmer: Boolean get() = full

    /** Schatten unter fokussierten Karten (bei „Aus“ weggelassen, das spart Zeichenarbeit). */
    val shadows: Boolean get() = enabled

    /** Dauer in Millisekunden je Stufe (Voll unverändert, Reduziert etwa halb, Aus 0). */
    fun duration(ms: Int): Int = UiTuning.scaledDuration(Store.motionLevel, ms)

    // ---------- Bausteine ----------

    /** Zeitverlauf je Stufe: Voll wie angegeben, Reduziert etwa halb so lang, Aus springt sofort. */
    fun <T> tween(
        ms: Int,
        easing: Easing = FastOutSlowInEasing,
        delayMs: Int = 0,
    ): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.Full -> composeTween(ms, delayMs, easing)
        MotionLevel.Reduced -> composeTween(duration(ms), duration(delayMs), easing)
        MotionLevel.Off -> snap()
    }

    /** Wie [tween], aber bei „Aus“ ohne Animation (null), zum Beispiel für `animateItem`. */
    fun <T> tweenOrNull(
        ms: Int,
        easing: Easing = FastOutSlowInEasing,
        delayMs: Int = 0,
    ): FiniteAnimationSpec<T>? = if (enabled) tween(ms, easing, delayMs) else null

    /** Feder je Stufe: Voll wie angegeben, Reduziert ohne Überschwingen und etwas straffer, Aus springt sofort. */
    fun <T> spring(dampingRatio: Float, stiffness: Float): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.Full -> composeSpring(dampingRatio = dampingRatio, stiffness = stiffness)
        MotionLevel.Reduced -> composeSpring(dampingRatio = maxOf(dampingRatio, 1f), stiffness = stiffness * 1.5f)
        MotionLevel.Off -> snap()
    }

    /**
     * Scrollen beim Wechseln des Fokus: ohne Nachschwingen und zügig. Eine weichere Feder (Steifigkeit 340) brauchte
     * gut eine Drittelsekunde und wirkte beim schnellen Durchklicken träge, weil die Liste dem Fokus hinterherlief.
     */
    val scroll: AnimationSpec<Float> get() = spring(dampingRatio = 1f, stiffness = 900f)

    /** Auswahl-Vergrößerung: ein kleines Nachfedern lässt Karten lebendig wirken, ohne lange zu wackeln. */
    val focusScale: AnimationSpec<Float> get() = spring(dampingRatio = 0.8f, stiffness = 900f)

    // ---------- Ein- und Ausblenden ----------

    /** Steuerleiste im Player erscheint. */
    fun controlsEnter(): EnterTransition = when (level) {
        MotionLevel.Full ->
            fadeIn(composeTween(240, easing = decelerate)) +
                slideInVertically(composeTween(340, easing = decelerate)) { it / 14 }
        MotionLevel.Reduced -> fadeIn(composeTween(120, easing = decelerate))
        MotionLevel.Off -> EnterTransition.None
    }

    /** Steuerleiste im Player verschwindet. */
    fun controlsExit(): ExitTransition = when (level) {
        MotionLevel.Full ->
            fadeOut(composeTween(200)) +
                slideOutVertically(composeTween(240, easing = accelerate)) { it / 18 }
        MotionLevel.Reduced -> fadeOut(composeTween(100))
        MotionLevel.Off -> ExitTransition.None
    }

    // ---------- Video öffnen und Spulen ----------

    /** Dauer des Einblendens beim Öffnen eines Videos (schwarzer Vorhang über der Liste). */
    const val WATCH_ENTRY_MS = 320

    /** Verlauf des Vorhangs beim Öffnen eines Videos. Bei „Aus“ sofort fertig. */
    fun watchEntry(): FiniteAnimationSpec<Float> = tween(WATCH_ENTRY_MS, decelerate)

    /** So lange bleibt die Liste unter dem Vorhang noch sichtbar, bevor sie ausgeblendet wird. */
    fun watchEntryHoldMs(): Long = duration(WATCH_ENTRY_MS + 60).toLong()

    /** Vorschaubild und Titel beim Laden eines Videos: kommen über den Vorhang, ohne eigene Einblendung. */
    fun loadingEnter(): EnterTransition = EnterTransition.None

    /** Vorschaubild und Titel verschwinden weich, sobald das Video bereit ist. */
    fun loadingExit(): ExitTransition = when (level) {
        MotionLevel.Full -> fadeOut(composeTween(320))
        MotionLevel.Reduced -> fadeOut(composeTween(140))
        MotionLevel.Off -> ExitTransition.None
    }

    /** Lade-Kreisel im Player erscheint. */
    fun spinnerEnter(): EnterTransition = when (level) {
        MotionLevel.Off -> EnterTransition.None
        else -> fadeIn(composeTween(duration(180)))
    }

    /** Lade-Kreisel im Player verschwindet. */
    fun spinnerExit(): ExitTransition = when (level) {
        MotionLevel.Off -> ExitTransition.None
        else -> fadeOut(composeTween(duration(220)))
    }

    /** Vorschaubild über der Suchleiste erscheint beim Spulen. */
    fun previewEnter(): EnterTransition = when (level) {
        MotionLevel.Full ->
            fadeIn(composeTween(170, easing = decelerate)) +
                slideInVertically(composeTween(220, easing = decelerate)) { it / 5 }
        MotionLevel.Reduced -> fadeIn(composeTween(90))
        MotionLevel.Off -> EnterTransition.None
    }

    /** Vorschaubild über der Suchleiste verschwindet nach dem Spulen. */
    fun previewExit(): ExitTransition = when (level) {
        MotionLevel.Full -> fadeOut(composeTween(200))
        MotionLevel.Reduced -> fadeOut(composeTween(90))
        MotionLevel.Off -> ExitTransition.None
    }

    /** Seitenmenü im Player erscheint. */
    fun panelEnter(): EnterTransition = when (level) {
        MotionLevel.Full ->
            slideInHorizontally(composeTween(340, easing = decelerate)) { it / 2 } +
                fadeIn(composeTween(260, easing = decelerate))
        MotionLevel.Reduced -> fadeIn(composeTween(130, easing = decelerate))
        MotionLevel.Off -> EnterTransition.None
    }

    /** Seitenmenü im Player verschwindet. */
    fun panelExit(): ExitTransition = when (level) {
        MotionLevel.Full ->
            slideOutHorizontally(composeTween(240, easing = accelerate)) { it / 2 } +
                fadeOut(composeTween(200))
        MotionLevel.Reduced -> fadeOut(composeTween(100))
        MotionLevel.Off -> ExitTransition.None
    }

    /** Kleiner Hinweis am unteren Rand erscheint. */
    fun hintEnter(): EnterTransition = when (level) {
        MotionLevel.Full ->
            fadeIn(composeTween(220, easing = decelerate)) +
                slideInVertically(composeTween(300, easing = decelerate)) { it / 2 }
        MotionLevel.Reduced -> fadeIn(composeTween(110, easing = decelerate))
        MotionLevel.Off -> EnterTransition.None
    }

    /** Kleiner Hinweis am unteren Rand verschwindet. */
    fun hintExit(): ExitTransition = when (level) {
        MotionLevel.Full -> fadeOut(composeTween(260))
        MotionLevel.Reduced -> fadeOut(composeTween(130))
        MotionLevel.Off -> ExitTransition.None
    }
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
    // Bei „Aus“ springt das Scrollen ohne Animation, bei „Reduziert“ gleitet es straffer.
    val level = Motion.level
    return remember(density.density, lead, peek, level) {
        TvScrollSpec(with(density) { lead.toPx() }, with(density) { peek.toPx() }, Motion.scroll)
    }
}
