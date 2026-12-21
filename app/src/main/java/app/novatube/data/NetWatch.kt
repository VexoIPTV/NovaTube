package app.novatube.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** Merkt sich, ob nach einem Ausfall wieder ein Netz da ist. Ohne Android-Klassen, damit testbar. */
class OutageTracker {
    private val active = HashSet<Any>()
    private var hadOutage = false

    /** Meldet ein verfügbares Netz. Liefert true, wenn es nach einem kompletten Ausfall wieder Netz gibt. */
    @Synchronized
    fun available(id: Any): Boolean {
        val wasEmpty = active.isEmpty()
        active.add(id)
        val back = wasEmpty && hadOutage
        if (back) hadOutage = false
        return back
    }

    @Synchronized
    fun lost(id: Any) {
        active.remove(id)
        if (active.isEmpty()) hadOutage = true
    }
}

/**
 * Beobachtet das Netz. Kommt es nach einem Ausfall zurück, steigt [returns]: Fehlerseiten laden dann von selbst
 * neu, und alte, vermutlich tote Verbindungen werden verworfen.
 */
object NetWatch {
    var returns by mutableIntStateOf(0)
        private set

    private val tracker = OutageTracker()
    private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            val main = Handler(Looper.getMainLooper())
            cm.registerNetworkCallback(
                request,
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        if (tracker.available(network)) {
                            Net.resetConnections()
                            main.post { returns += 1 }
                        }
                    }

                    override fun onLost(network: Network) {
                        tracker.lost(network)
                    }
                },
            )
        } catch (e: Exception) {
            // Ohne Netzüberwachung läuft die App wie bisher; die Erholung geschieht dann nur per Knopf.
        }
    }
}
