package app.novatube.data

import okhttp3.Dns
import okhttp3.OkHttpClient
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
            if (AddressOrder.hasIpv6(all)) Net.ipv6Seen = true
            return AddressOrder.order(all, Net.ipv6First())
        }
    }

    /** Steht in dieser Sitzung IPv6 zur Verfügung? Wird beim Auflösen von Google-Adressen gemerkt. */
    @Volatile
    var ipv6Seen: Boolean = false
        private set

    /** Nach einer erfolgreichen IPv6-Abfrage bleibt IPv6 in dieser Sitzung vorn (nur bei „Automatisch“). */
    @Volatile
    private var autoIpv6: Boolean = false

    fun ipv6First(): Boolean = AddressOrder.ipv6First(Store.ipMode, autoIpv6)

    /**
     * Stellt im Automatik-Modus auf IPv6 um (oder zurück). Gibt false zurück, wenn nichts zu ändern ist, weil die
     * Reihenfolge fest eingestellt ist oder schon so steht. Alte Verbindungen werden verworfen, denn YouTube bindet
     * Stream-Adressen an die Adresse, mit der sie abgefragt wurden.
     */
    fun switchAutoIpv6(on: Boolean): Boolean {
        if (Store.ipMode != 0 || autoIpv6 == on) return false
        if (on && !ipv6Seen) return false
        autoIpv6 = on
        resetConnections()
        return true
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
