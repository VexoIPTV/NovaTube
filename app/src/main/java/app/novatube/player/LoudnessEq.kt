package app.novatube.player

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Merkt sich, ob die Lautstärke-Angleichung auf diesem Gerät überhaupt geht. Schlägt das Erzeugen des
 * Effekts einmal fehl (auf manchen Boxen geht das nicht), wird die Funktion still abgeschaltet und
 * nirgends mehr angeboten.
 */
object LoudnessSupport {
    var failed by mutableStateOf(false)

    /** Der Effekt (DynamicsProcessing) braucht Android 9 (API 28) oder neuer. */
    val supported: Boolean get() = Build.VERSION.SDK_INT >= 28 && !failed
}

/**
 * Gleicht die Lautstärke an: ein Kompressor dämpft laute Stellen und hebt dafür den ganzen Ton etwas an,
 * ein Begrenzer verhindert Übersteuern. Sitzt als Audio-Effekt auf der Tonsitzung des Players.
 * Nicht am Gerät hörbar geprüft: die Werte sind vorsichtig gewählt.
 */
class LoudnessEq {

    private var effect: AudioEffect? = null
    private var session = 0

    /** Schaltet den Effekt ein oder aus. [audioSessionId] ist die Tonsitzung des ExoPlayers (0 = noch keine). */
    fun update(on: Boolean, audioSessionId: Int) {
        if (!on || !LoudnessSupport.supported || audioSessionId == 0) {
            release()
            return
        }
        if (effect != null && session == audioSessionId) return
        release()
        try {
            effect = Dynamics.create(audioSessionId)
            session = audioSessionId
        } catch (e: Throwable) {
            // Der Effekt lässt sich auf diesem Gerät nicht erzeugen: ausschalten und nicht mehr anbieten.
            release()
            LoudnessSupport.failed = true
            app.novatube.data.Store.setLoudnessEq(false)
        }
    }

    fun release() {
        val current = effect
        effect = null
        session = 0
        if (current != null) {
            try {
                current.setEnabled(false)
            } catch (e: Throwable) {
                // egal
            }
            try {
                current.release()
            } catch (e: Throwable) {
                // egal
            }
        }
    }

    @RequiresApi(28)
    private object Dynamics {
        fun create(audioSessionId: Int): AudioEffect {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION,
                2,      // Kanäle (Stereo)
                false, 0, // vorgeschalteter Equalizer: nicht genutzt
                true, 1,  // Mehrband-Kompressor mit einem Band (also über den ganzen Bereich)
                false, 0, // nachgeschalteter Equalizer: nicht genutzt
                true,     // Begrenzer
            ).build()
            val dp = DynamicsProcessing(0, audioSessionId, config)
            try {
                // Die Kompressor-Stufe ausdrücklich einschalten (ein Band).
                dp.setMbcAllChannelsTo(DynamicsProcessing.Mbc(true, true, 1))
                // Ab -24 dB wird im Verhältnis 2,5 zu 1 gedämpft; danach +6 dB für den ganzen Ton.
                val band = DynamicsProcessing.MbcBand(
                    true,     // an
                    20000f,   // obere Grenze des Bands in Hz
                    20f,      // Einschwingzeit in ms
                    300f,     // Ausklingzeit in ms
                    2.5f,     // Verhältnis
                    -24f,     // Schwelle in dB
                    6f,       // Übergangsbreite in dB
                    -80f,     // Rauschtor in dB
                    1f,       // Expander aus
                    0f,       // Vorverstärkung in dB
                    6f,       // Nachverstärkung in dB
                )
                dp.setMbcBandAllChannelsTo(0, band)
                // Begrenzer knapp unter Vollaussteuerung, damit die Anhebung nichts übersteuert.
                val limiter = DynamicsProcessing.Limiter(
                    true, true,
                    0,      // Kanalgruppe
                    1f,     // Einschwingzeit in ms
                    60f,    // Ausklingzeit in ms
                    10f,    // Verhältnis
                    -2f,    // Schwelle in dB
                    0f,     // Nachverstärkung in dB
                )
                dp.setLimiterAllChannelsTo(limiter)
                val status = dp.setEnabled(true)
                if (status != AudioEffect.SUCCESS) throw IllegalStateException("Effekt lässt sich nicht einschalten ($status)")
            } catch (e: Throwable) {
                try {
                    dp.release()
                } catch (ignored: Throwable) {
                    // egal
                }
                throw e
            }
            return dp
        }
    }
}
