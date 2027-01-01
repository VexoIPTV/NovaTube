package app.novatube.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Übergang „Karte wächst zum Video“: Drückt man OK auf einer Videokarte, wächst ihr Vorschaubild weich auf
 * Vollbild und geht dann in den Player über. Dieses Objekt merkt sich nur den Zustand (alles auf dem Hauptthread):
 * [start] beim Klick auf die Karte, [finish] sobald der Player bereit ist, [clear] zum Aufräumen.
 * Gezeichnet wird er von [HeroOverlay].
 */
object HeroTransition {
    /** Dauer des Wachsens von der Karte bis zum Vollbild. */
    const val GROW_MS = 380

    /** Dauer des Einblendens bei „Reduziert“ (ohne Wachsen). */
    const val FADE_IN_MS = 160

    /** Dauer des Ausblendens, wenn der Player bereit ist. */
    const val FADE_OUT_MS = 280

    /** So lange wird höchstens aufs Vorschaubild gewartet (ist es nicht da, gibt es keinen Übergang). */
    const val READY_WAIT_MS = 600L

    /** Spätestens so lange nach dem Klick (ms) bleibt das Vollbild stehen, auch wenn der Player nicht meldet. */
    const val SAFETY_MS = 4000L

    /** Harte Obergrenze für den ganzen Ablauf: danach verschwindet der Übergang in jedem Fall. */
    const val HARD_LIMIT_MS = SAFETY_MS + 2000L

    /** Eckenradius der Karten in dp (wie bei der Videokarte). */
    const val CARD_RADIUS_DP = 12f

    /** Ein laufender Übergang. Alle Maße in Pixeln, Koordinaten relativ zur Wurzel der Oberfläche. */
    data class Hero(
        val id: Long,
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val windowWidth: Float,
        val windowHeight: Float,
        /** Größe des Kartenbildes ohne Fokus-Vergrößerung: so groß hat die Karte das Bild angefragt (Bild-Speicher). */
        val imageWidth: Int,
        val imageHeight: Int,
        val thumbnailUrl: String,
        val mode: HeroMode,
        /** Zeitpunkt des Klicks (SystemClock.uptimeMillis). */
        val startedAt: Long,
    )

    /** Der aktuelle Übergang, oder null. Wer das beim Komponieren liest, passt sich an. */
    var current by mutableStateOf<Hero?>(null)
        private set

    private var finishedId by mutableLongStateOf(-1L)
    private var counter = 0L

    /**
     * Startet den Übergang mit den Grenzen der Karte. Bei „Aus“, ohne Bild oder bei unbrauchbaren Grenzen
     * passiert nichts Sichtbares (ein alter Übergang wird beendet) und das Video öffnet sich wie gewohnt.
     */
    fun start(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        windowWidth: Float,
        windowHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
        thumbnailUrl: String?,
    ) {
        val mode = HeroMath.mode(Motion.enabled, Motion.rise)
        val usable = mode != HeroMode.Off &&
            !thumbnailUrl.isNullOrBlank() &&
            imageWidth > 0 && imageHeight > 0 &&
            HeroMath.isUsable(left, top, width, height, windowWidth, windowHeight)
        if (!usable || thumbnailUrl == null) {
            current = null
            return
        }
        counter += 1L
        current = Hero(
            id = counter,
            left = left,
            top = top,
            width = width,
            height = height,
            windowWidth = windowWidth,
            windowHeight = windowHeight,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            thumbnailUrl = thumbnailUrl,
            mode = mode,
            startedAt = SystemClock.uptimeMillis(),
        )
    }

    /**
     * Startet den Übergang von einer Karte aus: [coordinates] sind die Koordinaten des Kartenbildes
     * (mit Fokus-Vergrößerung gemessen). Fehlen sie oder sind sie nicht mehr im Baum, passiert nichts.
     */
    fun startFrom(coordinates: LayoutCoordinates?, thumbnailUrl: String?) {
        try {
            if (coordinates == null || !coordinates.isAttached) {
                current = null
                return
            }
            val size = coordinates.size
            val root = coordinates.findRootCoordinates().size
            val topLeft = coordinates.localToRoot(Offset.Zero)
            val bottomRight = coordinates.localToRoot(Offset(size.width.toFloat(), size.height.toFloat()))
            start(
                left = topLeft.x,
                top = topLeft.y,
                width = bottomRight.x - topLeft.x,
                height = bottomRight.y - topLeft.y,
                windowWidth = root.width.toFloat(),
                windowHeight = root.height.toFloat(),
                imageWidth = size.width,
                imageHeight = size.height,
                thumbnailUrl = thumbnailUrl,
            )
        } catch (e: Exception) {
            // Ein Fehler beim Messen darf das Öffnen des Videos nie stören.
            current = null
        }
    }

    /** Der Player ist bereit (erstes Bild oder Fehler): Das stehende Vollbild darf ausblenden. */
    fun finish() {
        val hero = current ?: return
        finishedId = hero.id
    }

    /** Wurde für den Übergang [id] schon [finish] gemeldet? */
    fun isFinished(id: Long): Boolean = finishedId == id

    /** Beendet jeden Übergang sofort. */
    fun clear() {
        current = null
    }

    /** Beendet den Übergang [id], falls er noch der aktuelle ist (ein neuerer bleibt unberührt). */
    fun clear(id: Long) {
        if (current?.id == id) current = null
    }
}

/**
 * Zeichnet den Übergang über allen Bildschirmen: Das Vorschaubild wächst von den Kartengrenzen auf Vollbild,
 * bleibt stehen, bis der Player bereit ist, und blendet dann aus. Gehört ganz nach oben in die Oberfläche.
 * [watching] sagt, ob gerade der Player offen ist: Sonst (Zurück gedrückt, Karte öffnete kein Video) gibt es nichts zu zeigen.
 */
@Composable
fun HeroOverlay(watching: Boolean) {
    val hero = HeroTransition.current
    LaunchedEffect(hero?.id, watching) {
        if (hero != null && !watching) HeroTransition.clear(hero.id)
    }
    if (hero != null && watching) {
        key(hero.id) { HeroLayer(hero) }
    }
}

@Composable
private fun HeroLayer(hero: HeroTransition.Hero) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    // Fortschritt: 0 = an der Karte, 1 = Vollbild. Bei „Reduziert“ steht er von Anfang an auf 1.
    val grow = remember { Animatable(if (hero.mode == HeroMode.Grow) 0f else 1f) }
    // Deckkraft: bleibt 0, bis das Bild bereit ist (kein graues Aufblitzen).
    val opacity = remember { Animatable(0f) }
    val from = remember { HeroRect(hero.left, hero.top, hero.width, hero.height) }
    val full = remember { HeroMath.fullscreen(hero.windowWidth, hero.windowHeight) }
    // Gleiche Bild-Adresse und gleiche Anfrage-Größe wie die Karte: Das Bild kommt sofort aus dem Speicher.
    val request = remember {
        ImageRequest.Builder(context)
            .data(hero.thumbnailUrl)
            .size(hero.imageWidth, hero.imageHeight)
            .build()
    }

    LaunchedEffect(Unit) {
        try {
            withTimeoutOrNull(HeroTransition.HARD_LIMIT_MS) {
                playHero(hero, { ready }, grow, opacity)
            }
        } finally {
            HeroTransition.clear(hero.id)
        }
    }

    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { ready = true },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Das Bild ist fensterfüllend und wird auf das aktuelle Rechteck verkleinert und verschoben.
                val t = grow.value
                val rect = HeroMath.lerp(from, full, t)
                val sx = HeroMath.scaleX(rect, hero.windowWidth)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = rect.left
                translationY = rect.top
                scaleX = sx
                scaleY = HeroMath.scaleY(rect, hero.windowHeight)
                alpha = opacity.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
                // Die Ecken runden sich wie bei der Karte und laufen im Vollbild auf eckig aus.
                val radius = HeroMath.cornerRadius(HeroTransition.CARD_RADIUS_DP.dp.toPx(), t)
                shape = RoundedCornerShape(if (sx > 0.001f) radius / sx else 0f)
                clip = true
            },
    )
}

/** Der zeitliche Ablauf: auf das Bild warten, wachsen (oder einblenden), stehen bleiben, ausblenden. */
private suspend fun playHero(
    hero: HeroTransition.Hero,
    isReady: () -> Boolean,
    grow: Animatable<Float, AnimationVector1D>,
    opacity: Animatable<Float, AnimationVector1D>,
) {
    // 1. Aufs Bild warten. Kommt es nicht, gibt es keinen Übergang (die Karte war ja eben noch zu sehen).
    val loaded = withTimeoutOrNull(HeroTransition.READY_WAIT_MS) {
        snapshotFlow { isReady() }.first { it }
    }
    if (loaded == null) return

    // 2. Wachsen (Voll) oder nur einblenden (Reduziert).
    if (hero.mode == HeroMode.Grow) {
        opacity.snapTo(1f)
        grow.animateTo(1f, Motion.tween(HeroTransition.GROW_MS, Motion.decelerate))
    } else {
        grow.snapTo(1f)
        opacity.animateTo(1f, Motion.tween(HeroTransition.FADE_IN_MS))
    }

    // 3. Stehen bleiben, bis der Player bereit ist, höchstens bis zur Sicherheitsfrist nach dem Klick.
    val used = SystemClock.uptimeMillis() - hero.startedAt
    val holdMs = (HeroTransition.SAFETY_MS - used).coerceAtLeast(0L)
    if (holdMs > 0L && !HeroTransition.isFinished(hero.id)) {
        withTimeoutOrNull(holdMs) {
            snapshotFlow { HeroTransition.isFinished(hero.id) }.first { it }
        }
    }

    // 4. Weich ausblenden.
    opacity.animateTo(0f, Motion.tween(HeroTransition.FADE_OUT_MS))
}
