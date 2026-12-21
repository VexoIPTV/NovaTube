package app.novatube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Die Regeln des sicheren Starts, ohne Android-Klassen, damit sie testbar sind. */
object StartGuardRules {
    /** So lange muss die App laufen, bis ein Start als gelungen gilt. */
    const val STABLE_AFTER_MS = 20_000L

    /** Nach so vielen misslungenen Starts in Folge startet die App mit sicheren Einstellungen. */
    const val SAFE_AFTER = 2

    /** Zähler der misslungenen Starts in Folge: wächst, wenn der Start davor nie „gelungen“ wurde. */
    fun nextEarly(previousStartUnstable: Boolean, early: Int): Int =
        if (previousStartUnstable) early + 1 else 0

    fun safeMode(early: Int): Boolean = early >= SAFE_AFTER
}

/**
 * Schutz vor Absturzschleifen. Die Einstellungen der Version 2.0 (Größe der Oberfläche, Bildrand, Animationen, HDR,
 * Lautstärke angleichen, Einrichtungs-Assistent) waren nie auf einem echten Fernseher im Einsatz. Stürzt die App zweimal
 * hintereinander gleich nach dem Start ab, setzt sie diese Werte zurück, damit man nicht aus einer Schleife
 * herauskommt. Außerdem merkt sie sich einen Absturz für einen Hinweis beim nächsten Start.
 */
object StartGuard {
    /** Hinweis, der kurz auf dem Bildschirm gezeigt wird (leer = keiner). */
    var notice by mutableStateOf<String?>(null)

    var safeMode = false
        private set

    private var lastRunCrashed = false
    private var sp: SharedPreferences? = null

    /** Ganz am Anfang von onCreate der App, vor dem Laden der Einstellungen. */
    fun begin(context: Context) {
        try {
            val prefs = context.applicationContext.getSharedPreferences("novatube_guard", Context.MODE_PRIVATE)
            sp = prefs
            val early = StartGuardRules.nextEarly(prefs.getBoolean("unstable", false), prefs.getInt("early", 0))
            safeMode = StartGuardRules.safeMode(early)
            lastRunCrashed = prefs.getBoolean("crashed", false)
            prefs.edit()
                .putBoolean("unstable", true)
                .putInt("early", if (safeMode) 0 else early)
                .putBoolean("crashed", false)
                .commit()
        } catch (e: Exception) {
            // Der Schutz darf den Start nicht verhindern.
        }
    }

    /** Nach dem Laden der Einstellungen: im sicheren Start die riskanten Werte zurücksetzen und den Hinweis vorbereiten. */
    fun applySafeModeAndNotice() {
        try {
            if (safeMode) {
                Store.setUiScalePercent(100)
                Store.setOverscanDp(0)
                Store.setMotionLevel(2)
                Store.setPreferHdr(false)
                Store.setLoudnessEq(false)
                Store.setOnboardingDone(true)
                CrashLog.note(
                    "Sicherer Start",
                    "Die App ist zweimal kurz nach dem Start abgestürzt. Größe der Oberfläche, Bildrand, Animationen, HDR, " +
                        "Lautstärke angleichen und der Einrichtungs-Assistent wurden zurückgesetzt.",
                )
                notice = "Sicherer Start: Größe, Bildrand, Animationen, HDR und Lautstärke-Angleichung wurden zurückgesetzt."
            } else if (lastRunCrashed) {
                notice = "VexoTube ist beim letzten Mal abgestürzt. Das Fehlerprotokoll in den Einstellungen zeigt Einzelheiten."
            }
        } catch (e: Exception) {
            // egal
        }
    }

    /** Der Start gilt als gelungen: nach 20 Sekunden oder wenn die App normal in den Hintergrund geht. */
    fun markStable() {
        try {
            sp?.edit()?.putBoolean("unstable", false)?.putInt("early", 0)?.apply()
        } catch (e: Exception) {
            // egal
        }
    }

    /** Vom Absturz-Handler aufgerufen; schreibt sofort, weil der Prozess gleich endet. */
    fun noteCrash() {
        try {
            sp?.edit()?.putBoolean("crashed", true)?.commit()
        } catch (e: Throwable) {
            // egal
        }
    }
}
