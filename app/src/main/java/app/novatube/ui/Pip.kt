package app.novatube.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Ob die App gerade als kleines Bild-im-Bild-Fenster läuft (wird von der Activity gesetzt). */
object PipState {
    var active by mutableStateOf(false)
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Bild-im-Bild gibt es erst ab Android 8 und nicht auf jedem Gerät (Fire TV zum Beispiel nicht). */
fun pipSupported(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 26) return false
    return context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
}

/** Verkleinert das laufende Video in ein Fenster am Rand. Gibt false zurück, wenn das Gerät es nicht kann. */
fun enterPip(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 26) return false
    if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return false
    val activity = context.findActivity() ?: return false
    return try {
        activity.enterPictureInPictureMode(
            PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
        )
    } catch (e: Exception) {
        false
    }
}
