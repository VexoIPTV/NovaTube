package app.novatube.player

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Passt die Bildwiederholrate des Fernsehers an die Bildrate des Videos an (z. B. 24 oder 50 Hz statt
 * immer 60 Hz), damit Schwenks ruckelfrei laufen. Dabei kann der Bildschirm kurz schwarz werden.
 */
object FrameRate {

    private fun display(activity: Activity): Display? =
        if (Build.VERSION.SDK_INT >= 30) activity.display else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay
        }

    /** Wie weit liegt [rate] vom nächsten ganzzahligen Vielfachen von [fps] entfernt? */
    private fun distance(rate: Float, fps: Float): Float {
        val multiple = max(1, (rate / fps).roundToInt())
        return abs(rate - multiple * fps)
    }

    fun apply(activity: Activity?, fps: Float) {
        if (activity == null || fps < 10f || Build.VERSION.SDK_INT < 23) return
        try {
            val display = display(activity) ?: return
            val current = display.mode
            val candidates = display.supportedModes.filter {
                it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
            }
            if (candidates.size < 2) return
            // Gibt es schon einen passenden Modus, ist nichts zu tun.
            if (distance(current.refreshRate, fps) < 0.1f) return
            val best = candidates
                .filter { distance(it.refreshRate, fps) < 0.1f }
                .minByOrNull { it.refreshRate } ?: return
            val params = activity.window.attributes
            params.preferredDisplayModeId = best.modeId
            activity.window.attributes = params
        } catch (e: Exception) {
            // Bildwiederholrate lässt sich auf diesem Gerät nicht steuern
        }
    }

    fun reset(activity: Activity?) {
        if (activity == null || Build.VERSION.SDK_INT < 23) return
        try {
            val params = activity.window.attributes
            if (params.preferredDisplayModeId != 0) {
                params.preferredDisplayModeId = 0
                activity.window.attributes = params
            }
        } catch (e: Exception) {
            // nichts zu tun
        }
    }
}
