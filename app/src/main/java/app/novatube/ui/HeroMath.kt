package app.novatube.ui

/** Wie ein Video geöffnet wird: gar nicht animiert, nur eingeblendet oder von der Karte aus wachsend. */
enum class HeroMode { Off, Fade, Grow }

/** Rechteck in Pixeln (Abstand links und oben, Breite und Höhe). */
data class HeroRect(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Reine Rechenlogik für den Übergang „Karte wächst zum Video“ (ohne Android-Klassen, damit sie sich testen lässt).
 */
object HeroMath {
    /** Mindestens so viel von der Karte muss im Fenster zu sehen sein, sonst gibt es keinen Übergang. */
    const val MIN_VISIBLE_SHARE = 0.5f

    /** Modus je Animations-Stufe: „Aus“ gar nichts, „Reduziert“ nur einblenden, „Voll“ von der Karte aus wachsen. */
    fun mode(motionEnabled: Boolean, motionRise: Boolean): HeroMode = when {
        !motionEnabled -> HeroMode.Off
        motionRise -> HeroMode.Grow
        else -> HeroMode.Fade
    }

    /**
     * Sind die gemerkten Kartengrenzen brauchbar? Nein bei ungültigen Zahlen, leerer Fläche oder wenn
     * weniger als die Hälfte der Karte im Fenster liegt (zum Beispiel halb aus dem Bild gescrollt).
     */
    fun isUsable(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        windowWidth: Float,
        windowHeight: Float,
    ): Boolean {
        val all = floatArrayOf(left, top, width, height, windowWidth, windowHeight)
        for (value in all) {
            if (value.isNaN() || value.isInfinite()) return false
        }
        if (width <= 0f || height <= 0f || windowWidth <= 0f || windowHeight <= 0f) return false
        val visibleWidth = minOf(left + width, windowWidth) - maxOf(left, 0f)
        val visibleHeight = minOf(top + height, windowHeight) - maxOf(top, 0f)
        if (visibleWidth <= 0f || visibleHeight <= 0f) return false
        return visibleWidth * visibleHeight >= MIN_VISIBLE_SHARE * width * height
    }

    /** Das ganze Fenster als Rechteck. */
    fun fullscreen(windowWidth: Float, windowHeight: Float): HeroRect =
        HeroRect(0f, 0f, windowWidth, windowHeight)

    /** Begrenzt [t] auf 0 bis 1 (ungültige Zahl zählt als 0). */
    fun clamp01(t: Float): Float = when {
        t.isNaN() -> 0f
        t < 0f -> 0f
        t > 1f -> 1f
        else -> t
    }

    /** Zahl zwischen [from] und [to] bei Fortschritt [t] (0 bis 1). */
    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * clamp01(t)

    /** Rechteck zwischen [from] und [to] bei Fortschritt [t]: alle vier Kanten laufen gleichmäßig. */
    fun lerp(from: HeroRect, to: HeroRect, t: Float): HeroRect {
        val left = lerp(from.left, to.left, t)
        val top = lerp(from.top, to.top, t)
        val right = lerp(from.right, to.right, t)
        val bottom = lerp(from.bottom, to.bottom, t)
        return HeroRect(left, top, right - left, bottom - top)
    }

    /** Streckung in die Breite, wenn ein Bild in Fenstergröße auf [rect] verkleinert wird. */
    fun scaleX(rect: HeroRect, windowWidth: Float): Float =
        if (windowWidth > 0f) rect.width / windowWidth else 1f

    /** Streckung in die Höhe, wenn ein Bild in Fenstergröße auf [rect] verkleinert wird. */
    fun scaleY(rect: HeroRect, windowHeight: Float): Float =
        if (windowHeight > 0f) rect.height / windowHeight else 1f

    /** Eckenradius in Pixeln: an der Karte [cardRadius], im Vollbild 0. */
    fun cornerRadius(cardRadius: Float, t: Float): Float = cardRadius * (1f - clamp01(t))
}
