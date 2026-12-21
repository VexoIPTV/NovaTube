package app.novatube.data

import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

object Net {
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

    /**
     * YouTube bindet jede Stream-Adresse an die IP, mit der die Videoinfos abgefragt wurden
     * (Parameter `ip=`). Wenn die Abfrage über IPv6 läuft, der Videoabruf aber über IPv4 (oder
     * umgekehrt), lehnt der Server mit 403 ab. Deshalb nutzen Abfrage und Wiedergabe denselben
     * Client, und für Google-Server wird IPv4 bevorzugt (IPv6 bleibt als Rückfall).
     */
    private object GoogleDns : Dns {
        private fun isGoogleHost(host: String): Boolean =
            host.endsWith("googlevideo.com") ||
                host.endsWith("youtube.com") ||
                host.endsWith("googleapis.com") ||
                host.endsWith("ytimg.com")

        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            if (!isGoogleHost(hostname)) return all
            val v4 = all.filterIsInstance<Inet4Address>()
            if (v4.isEmpty()) return all
            return v4 + all.filter { it !is Inet4Address }
        }
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(GoogleDns)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    /** Client für die Videodaten: gleiche Verbindungen, aber kürzere Wartezeiten. */
    val mediaClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Wirft alle geparkten Verbindungen weg. Nach einem WLAN-Aussetzer oder Standby sind sie oft tot
     * und lassen jede neue Anfrage bis zur Zeitgrenze hängen. Alle Clients teilen sich denselben Pool.
     */
    fun resetConnections() {
        client.connectionPool.evictAll()
    }

    /** Client für den Schnelltest der Streams (kurze Gesamtzeit). */
    val probeClient: OkHttpClient by lazy {
        client.newBuilder()
            .callTimeout(6, TimeUnit.SECONDS)
            .build()
    }
}
