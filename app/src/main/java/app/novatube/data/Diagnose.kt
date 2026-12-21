package app.novatube.data

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Display
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import app.novatube.player.DeviceCodecs
import app.novatube.player.StreamProbe
import app.novatube.player.Streams
import app.novatube.player.YoutubeDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * „Verbindung testen“: prüft in wenigen Sekunden, ob Videos auf diesem Gerät und in diesem Netz zuverlässig laufen.
 * Geprüft werden Netzwerk, Namensauflösung, die Stream-Adresse (Ablauf, IP-Bindung, PO-Token), das Tempo,
 * eine Wiederholung nach kurzer Pause (erkennt „403 nach einer Weile“) und das Gerät (Decoder, Bildschirm, Speicher).
 *
 * Jede Prüfung ist einzeln abgesichert (Fehler und Zeitüberschreitung): Ein Fehler in einer Prüfung wird als Zeile
 * gemeldet und lässt die App nie abstürzen. Die Bewertungen selbst stehen in [DiagRules].
 */
object Diagnose {

    private const val DNS_HOST = "www.youtube.com"
    private const val SPEED_BYTES = 2_500_000L
    private const val REPEAT_BYTES = 400_000L
    private const val PAUSE_MS = 2_000L

    /** Blockierende Aufrufe laufen hier, damit eine Zeitüberschreitung sofort greift (der Aufruf selbst läuft dann ins Leere aus). */
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Führt alle Prüfungen nacheinander aus. [onStep] meldet, was gerade geprüft wird (Text, Fortschritt 0 bis 1),
     * [onLine] bekommt jede fertige Zeile. Am Ende wird das vollständige Ergebnis ins Fehlerprotokoll geschrieben.
     */
    suspend fun run(
        context: Context,
        onStep: (String, Float) -> Unit,
        onLine: suspend (DiagLine) -> Unit,
    ): DiagSummary {
        val app = context.applicationContext
        val lines = ArrayList<DiagLine>()
        val facts = DiagFacts()
        val add: suspend (DiagLine) -> Unit = { line ->
            lines.add(line)
            onLine(line)
        }
        facts.codecPref = try {
            Store.codecPreference
        } catch (e: Throwable) {
            0
        }

        onStep("Netzwerk prüfen …", 0.02f)
        guarded("Netzwerk", 6_000L, add) {
            for (line in blocking(5_000L) { networkLines(app, facts) }) add(line)
        }

        if (facts.online == false) {
            add(DiagLine("Stream-Test", "übersprungen, weil keine Verbindung besteht", Light.Hint))
        } else {
            onStep("Namensauflösung prüfen …", 0.12f)
            guarded("Namensauflösung YouTube", 12_000L, add) { dnsCheck(facts, add) }

            if (facts.dnsOk == false) {
                add(DiagLine("Stream-Test", "übersprungen, weil YouTube nicht gefunden wurde", Light.Hint))
            } else {
                guarded("Stream-Test", 150_000L, add) { streamChecks(facts, add, onStep) }
            }
        }

        onStep("Gerät prüfen …", 0.92f)
        guarded("Gerät", 8_000L, add) {
            for (line in blocking(7_000L) { deviceLines(app, facts) }) add(line)
        }

        val summary = DiagRules.summarize(lines, facts)
        onStep("Fertig", 1f)
        try {
            val text = DiagRules.reportText(lines, summary)
            withContext(Dispatchers.IO) { CrashLog.note("Verbindungstest: " + summary.light.label, text) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // das Protokoll ist nur eine Zugabe
        }
        return summary
    }

    // ---------- Hilfen ----------

    /** Führt eine Prüfung aus; Fehler und Zeitüberschreitung werden zu einer Zeile, nur ein echter Abbruch geht weiter. */
    private suspend fun guarded(
        title: String,
        timeoutMs: Long,
        add: suspend (DiagLine) -> Unit,
        block: suspend () -> Unit,
    ) {
        try {
            withTimeout(timeoutMs) { block() }
        } catch (e: TimeoutCancellationException) {
            add(DiagLine(title, "Zeitüberschreitung nach ${timeoutMs / 1000L} s", Light.Hint))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            add(DiagLine(title, "Prüfung nicht möglich (${e.javaClass.simpleName})", Light.Hint))
        }
    }

    /** Führt blockierenden Code im Hintergrund aus und gibt nach [timeoutMs] auf (ohne den Aufruf zu unterbrechen). */
    private suspend fun <T> blocking(timeoutMs: Long, block: () -> T): T {
        val job = ioScope.async { block() }
        try {
            return withTimeout(timeoutMs) { job.await() }
        } catch (e: CancellationException) {
            job.cancel()
            throw e
        }
    }

    private fun seconds(ms: Long): String = String.format(Locale.GERMANY, "%.1f s", ms / 1000.0)

    private fun familiesText(addresses: List<InetAddress>): String {
        val v4 = addresses.any { DiagRules.familyOf(it) == IpFamily.V4 }
        val v6 = addresses.any { DiagRules.familyOf(it) == IpFamily.V6 }
        return when {
            v4 && v6 -> "IPv4 und IPv6"
            v4 -> "nur IPv4"
            v6 -> "nur IPv6"
            else -> "keine Adresse"
        }
    }

    // ---------- Netzwerk ----------

    private fun networkLines(context: Context, f: DiagFacts): List<DiagLine> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return listOf(DiagLine("Verbindung", "Netzwerkdienst von Android nicht erreichbar", Light.Hint))
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null
        if (network == null || caps == null) {
            f.online = false
            return listOf(DiagLine("Verbindung", "Keine aktive Verbindung: WLAN oder Kabel prüfen", Light.Problem))
        }
        f.online = true

        val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        f.vpn = vpn
        val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        f.notValidated = !validated

        var value = DiagRules.transportLabel(
            wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
            cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            bluetooth = caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH),
            vpn = vpn,
        )
        val kbps = caps.linkDownstreamBandwidthKbps
        if (kbps > 0) value += " · laut Android bis ${kbps / 1000} Mbit/s"
        var light = Light.Ok
        if (vpn) {
            value += " · ein VPN kann Stream-Adressen an eine andere IP binden"
            light = Light.Hint
        }
        if (!validated) {
            value += " · Android sieht keinen Internetzugang"
            light = Light.Hint
        }
        val out = ArrayList<DiagLine>(2)
        out.add(DiagLine("Verbindung", value, light))

        val addresses = cm.getLinkProperties(network)?.linkAddresses?.map { it.address } ?: emptyList()
        val v4 = addresses.any { DiagRules.usableV4(it) }
        val v6 = addresses.any { DiagRules.usableV6(it) }
        f.hasV4 = v4
        f.hasV6 = v6
        out.add(
            when {
                v4 && v6 -> DiagLine("Internetprotokolle", "IPv4 und IPv6 sind vorhanden", Light.Ok)
                v4 -> DiagLine("Internetprotokolle", "nur IPv4", Light.Ok)
                v6 -> DiagLine("Internetprotokolle", "nur IPv6 (ohne IPv4 klappen manche Server nicht)", Light.Hint)
                else -> DiagLine("Internetprotokolle", "keine nutzbare Adresse im Netz", Light.Problem)
            },
        )
        return out
    }

    // ---------- Namensauflösung ----------

    private suspend fun dnsCheck(f: DiagFacts, add: suspend (DiagLine) -> Unit) {
        val title = "Namensauflösung YouTube"
        val started = SystemClock.elapsedRealtime()
        try {
            val addresses = blocking(8_000L) { InetAddress.getAllByName(DNS_HOST).toList() }
            val ms = SystemClock.elapsedRealtime() - started
            f.dnsOk = true
            f.dnsMs = ms
            add(DiagLine(title, "$ms ms · ${familiesText(addresses)}", DiagRules.rateDns(ms)))
        } catch (e: TimeoutCancellationException) {
            f.dnsOk = false
            add(DiagLine(title, "keine Antwort vom DNS-Server nach 8 s", Light.Problem))
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            f.dnsOk = false
            add(DiagLine(title, "YouTube wurde nicht gefunden (DNS-Server prüfen)", Light.Problem))
        }
    }

    // ---------- Stream, Tempo, Wiederholung ----------

    /** Das Ergebnis einer Datenanfrage an den Videoserver. */
    private class Fetch(
        val code: Int,
        val bytes: Long,
        val firstByteMs: Long,
        val transferMs: Long,
        val bytesAfterFirst: Long,
        val family: IpFamily?,
        val error: String?,
    )

    private suspend fun streamChecks(
        f: DiagFacts,
        add: suspend (DiagLine) -> Unit,
        onStep: (String, Float) -> Unit,
    ) {
        // 1. Videoinfos holen: bevorzugt das zuletzt gesehene Video, sonst ein bekanntes öffentliches.
        onStep("Videoinfos von YouTube holen …", 0.22f)
        val historyUrl = DiagRules.pickTestVideoUrl(Store.history.toList())
        var usedFallback = historyUrl == DiagRules.FALLBACK_VIDEO
        val started = SystemClock.elapsedRealtime()
        var info: StreamInfo? = null
        var failure: Throwable? = null
        try {
            info = withTimeout(25_000L) { YouTubeRepo.streamInfo(historyUrl, fresh = true) }
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            failure = e
        } catch (e: Exception) {
            failure = e
        }
        if (info == null && !usedFallback && failure !is IOException && failure !is TimeoutCancellationException) {
            // Das Verlaufs-Video ist nicht abrufbar (z. B. gesperrt): mit dem Testvideo noch einmal versuchen.
            usedFallback = true
            try {
                info = withTimeout(25_000L) { YouTubeRepo.streamInfo(DiagRules.FALLBACK_VIDEO, fresh = true) }
                failure = null
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                failure = e
            } catch (e: Exception) {
                failure = e
            }
        }
        val infoMs = SystemClock.elapsedRealtime() - started
        if (info == null) {
            val why = if (failure is TimeoutCancellationException) {
                "Zeitüberschreitung"
            } else {
                failure?.let { YouTubeRepo.friendlyError(it).trimEnd('.') } ?: "unbekannter Fehler"
            }
            f.infoOk = false
            f.infoError = why
            add(DiagLine("Videoinfos holen", "fehlgeschlagen: $why", Light.Problem))
            return
        }
        f.infoOk = true
        add(
            DiagLine(
                "Videoinfos holen",
                seconds(infoMs) + if (usedFallback && historyUrl != DiagRules.FALLBACK_VIDEO) " · Testvideo statt Verlauf" else "",
                DiagRules.rateInfoTime(infoMs),
            ),
        )

        // 2. Stream wählen wie der Player (Standardqualität und Gerätefähigkeiten).
        val streamInfo: StreamInfo = info
        val plan = blocking(10_000L) { Streams.plan(streamInfo) }
        val quality = Streams.pickQuality(plan, Store.maxHeight)
        val url: String
        val streamName: String
        val need: Double
        when {
            quality != null -> {
                url = quality.stream.content
                streamName = quality.label
                need = DiagRules.needMbit(quality.stream.bitrate.toLong(), quality.height)
            }
            plan.muxed != null -> {
                url = plan.muxed.content
                streamName = "${plan.muxed.height}p mit Ton"
                need = DiagRules.needMbit(plan.muxed.bitrate.toLong(), plan.muxed.height)
            }
            plan.audio != null -> {
                url = plan.audio.content
                streamName = "nur Ton"
                need = 0.5
            }
            else -> {
                f.infoOk = false
                f.infoError = "kein abspielbarer Stream"
                add(DiagLine("Test-Stream", "YouTube liefert keinen abspielbaren Stream", Light.Problem))
                return
            }
        }
        f.needMbit = need
        val client = StreamUrlInfo.client(url)
        f.client = client
        add(DiagLine("Test-Stream", streamName + " · Client ${client ?: "unbekannt"}", Light.Ok))

        // 3. Die Stream-Adresse lesen: Ablauf, PO-Token, gebundene IP.
        val left = StreamUrlInfo.expireLeftSeconds(url)
        f.expireLeft = left
        add(
            DiagLine(
                "Gültigkeit der Adresse",
                DiagRules.expireText(left) + if (DiagRules.clockSuspect(left)) " · die Uhr des Geräts geht wohl falsch" else "",
                DiagRules.rateExpire(left),
            ),
        )
        val hasPot = StreamUrlInfo.hasPoToken(url)
        f.hasPot = hasPot
        add(
            when {
                hasPot -> DiagLine("PO-Token", "vorhanden", Light.Ok)
                StreamUrlInfo.poTokenMissing(client, false) ->
                    DiagLine("PO-Token", "fehlt (Web-Adresse: YouTube kann sie später ablehnen)", Light.Hint)
                else -> DiagLine("PO-Token", "nicht nötig für diesen Client", Light.Ok)
            },
        )
        val bound = StreamUrlInfo.boundFamily(url)
        f.boundFamily = bound

        // 4. Videoserver: Namensauflösung und Anfragearten.
        onStep("Videoserver prüfen …", 0.45f)
        val host = try {
            Uri.parse(url).host
        } catch (e: Exception) {
            null
        }
        if (host != null) {
            val t0 = SystemClock.elapsedRealtime()
            try {
                val addresses = blocking(8_000L) { InetAddress.getAllByName(host).toList() }
                val ms = SystemClock.elapsedRealtime() - t0
                add(DiagLine("Namensauflösung Videoserver", "$ms ms · ${familiesText(addresses)}", DiagRules.rateDns(ms)))
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                add(DiagLine("Namensauflösung Videoserver", "keine Antwort nach 8 s", Light.Problem))
            } catch (e: UnknownHostException) {
                add(DiagLine("Namensauflösung Videoserver", "Videoserver wurde nicht gefunden", Light.Problem))
            }
        }

        // Wie beim Start eines Videos: welche Anfrageart nimmt YouTube an?
        val modes = YoutubeDataSource.modesFor(url)
        val probes = try {
            withTimeout(10_000L) { StreamProbe.probeAll(url, modes) }
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            emptyList<StreamProbe.ProbeResult>()
        }
        var chosen = modes.first()
        if (probes.isNotEmpty()) {
            val working = probes.firstOrNull { it.ok }
            if (working != null) chosen = working.mode
            val text = probes.joinToString(" · ") { it.text }
            add(
                when {
                    working == null -> DiagLine("Anfragearten", "$text: alle abgelehnt", Light.Problem)
                    working.mode != modes.first() -> {
                        f.fallbackMode = working.mode.label
                        DiagLine("Anfragearten", "$text: weicht auf „${working.mode.label}“ aus", Light.Hint)
                    }
                    else -> DiagLine("Anfragearten", text, Light.Ok)
                },
            )
        }

        // 5. Tempo: 2,5 MB mit der gewählten Anfrageart laden.
        onStep("Tempo messen …", 0.6f)
        val first = fetch(buildRequest(url, chosen, SPEED_BYTES), SPEED_BYTES, 20_000L)
        f.firstCode = first.code
        f.connFamily = first.family
        val ok = first.code == 200 || first.code == 206
        add(
            when {
                ok -> DiagLine(
                    "Antwort des Videoservers",
                    "HTTP ${first.code} · erstes Byte nach ${first.firstByteMs} ms",
                    if (first.firstByteMs > 2_000L) Light.Hint else Light.Ok,
                )
                first.code == 403 || first.code == 410 ->
                    DiagLine("Antwort des Videoservers", "HTTP ${first.code}: YouTube lehnt die Adresse ab", Light.Problem)
                first.code > 0 -> DiagLine("Antwort des Videoservers", "HTTP ${first.code}", Light.Problem)
                else -> DiagLine("Antwort des Videoservers", "keine Antwort (${first.error ?: "Zeitüberschreitung"})", Light.Problem)
            },
        )
        if (ok) {
            if (first.bytesAfterFirst >= 800_000L) {
                val mbit = DiagRules.mbitPerSecond(first.bytesAfterFirst, first.transferMs)
                val light = DiagRules.rateSpeed(mbit, need)
                f.speedMbit = mbit
                f.speedLight = light
                val shown = String.format(Locale.GERMANY, "%.0f", mbit)
                val mb = String.format(Locale.GERMANY, "%.1f", first.bytes / 1_000_000.0)
                val needed = String.format(Locale.GERMANY, "%.0f", need)
                add(
                    DiagLine(
                        "Tempo",
                        "$shown Mbit/s ($mb MB in ${seconds(first.transferMs)}) · diese Qualität braucht etwa $needed Mbit/s",
                        light,
                    ),
                )
            } else if (first.error != null) {
                add(DiagLine("Tempo", "Übertragung abgebrochen (${first.error})", Light.Problem))
            } else {
                add(DiagLine("Tempo", "zu wenig Daten für eine genaue Messung (${first.bytes / 1024} KB)", Light.Ok))
            }
        }

        // 6. Passt die IP-Bindung der Adresse zur Verbindung, über die der Abruf lief?
        val conn = first.family
        add(
            when {
                bound == null -> DiagLine("Bindung an die IP", "Adresse ist nicht an eine IP gebunden", Light.Ok)
                conn == null -> DiagLine("Bindung an die IP", "an ${bound.label} gebunden", Light.Ok)
                conn != bound -> DiagLine(
                    "Bindung an die IP",
                    "an ${bound.label} gebunden, der Abruf lief aber über ${conn.label}: das löst HTTP 403 aus",
                    Light.Problem,
                )
                f.hasV6 == true && bound == IpFamily.V4 -> DiagLine(
                    "Bindung an die IP",
                    "an IPv4 gebunden, Abruf über IPv4: passt (das Netz hat auch IPv6, VexoTube nutzt für YouTube IPv4)",
                    Light.Ok,
                )
                else -> DiagLine("Bindung an die IP", "an ${bound.label} gebunden, Abruf über ${conn.label}: passt", Light.Ok)
            },
        )

        // 7. Dieselbe Anfrage nach kurzer Pause: erkennt „403 nach einer Weile“.
        if (ok) {
            onStep("Wiederholung nach 2 Sekunden …", 0.8f)
            delay(PAUSE_MS)
            val again = fetch(buildRequest(url, chosen, SPEED_BYTES), REPEAT_BYTES, 15_000L)
            f.repeatCode = again.code
            add(
                when {
                    again.code == 200 || again.code == 206 ->
                        DiagLine("Wiederholung nach 2 s", "HTTP ${again.code}: die Adresse gilt weiter", Light.Ok)
                    again.code == 403 || again.code == 410 ->
                        DiagLine("Wiederholung nach 2 s", "HTTP ${again.code}: die Adresse wird nach kurzer Zeit abgelehnt", Light.Problem)
                    again.code > 0 -> DiagLine("Wiederholung nach 2 s", "HTTP ${again.code}", Light.Problem)
                    else -> DiagLine("Wiederholung nach 2 s", "keine Antwort (${again.error ?: "Zeitüberschreitung"})", Light.Problem)
                },
            )
        }
    }

    /**
     * Baut dieselbe Anfrage, die der Player für diese Stream-Adresse und Anfrageart stellt
     * (wie in [StreamProbe], nur mit größerem Bereich).
     */
    private fun buildRequest(url: String, mode: YoutubeDataSource.Mode, length: Long): Request {
        val spec = DataSpec.Builder()
            .setUri(Uri.parse(url))
            .setPosition(0L)
            .setLength(length)
            .build()
        val resolved = YoutubeDataSource.resolve(spec, mode)
        val builder = Request.Builder().url(resolved.uri.toString())
        for ((name, value) in resolved.httpRequestHeaders) builder.header(name, value)
        builder.header("Accept-Encoding", "identity")
        if (resolved.position != 0L || resolved.length != C.LENGTH_UNSET.toLong()) {
            val end = if (resolved.length != C.LENGTH_UNSET.toLong()) {
                (resolved.position + resolved.length - 1).toString()
            } else {
                ""
            }
            builder.header("Range", "bytes=${resolved.position}-$end")
        }
        builder.method(resolved.httpMethodString, resolved.httpBody?.toRequestBody(null))
        return builder.build()
    }

    private suspend fun fetch(request: Request, maxBytes: Long, timeoutMs: Long): Fetch {
        val family = AtomicReference<IpFamily?>(null)
        val client = Net.mediaClient.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .addNetworkInterceptor(
                Interceptor { chain ->
                    // Merkt sich, über welche Verbindung (IPv4 oder IPv6) der Abruf wirklich läuft.
                    family.set(DiagRules.familyOf(chain.connection()?.socket()?.inetAddress))
                    chain.proceed(chain.request())
                },
            )
            .build()
        val call = client.newCall(request)
        val job = ioScope.async { readCall(call, maxBytes, family) }
        try {
            return job.await()
        } catch (e: CancellationException) {
            call.cancel()
            job.cancel()
            throw e
        }
    }

    /** Blockierend: führt die Anfrage aus und liest bis zu [maxBytes] des Inhalts; misst Zeiten. */
    private fun readCall(call: Call, maxBytes: Long, family: AtomicReference<IpFamily?>): Fetch {
        val started = SystemClock.elapsedRealtime()
        var code = -1
        var firstByteMs = -1L
        var total = 0L
        var afterFirst = 0L
        var firstReadAt = 0L
        var error: String? = null
        try {
            call.execute().use { response ->
                code = response.code
                firstByteMs = SystemClock.elapsedRealtime() - started
                val stream = if (response.isSuccessful) response.body?.byteStream() else null
                if (stream != null) {
                    val buffer = ByteArray(64 * 1024)
                    while (total < maxBytes) {
                        val want = minOf(buffer.size.toLong(), maxBytes - total).toInt()
                        val n = stream.read(buffer, 0, want)
                        if (n < 0) break
                        if (firstReadAt == 0L) {
                            firstReadAt = SystemClock.elapsedRealtime()
                        } else {
                            afterFirst += n
                        }
                        total += n
                    }
                }
            }
        } catch (e: IOException) {
            error = e.javaClass.simpleName
        } catch (e: IllegalArgumentException) {
            error = e.javaClass.simpleName
        }
        val transferMs = if (firstReadAt != 0L) SystemClock.elapsedRealtime() - firstReadAt else 0L
        return Fetch(code, total, firstByteMs, transferMs, afterFirst, family.get(), error)
    }

    // ---------- Gerät ----------

    private val ladder = listOf(
        7680 to 4320,
        3840 to 2160,
        2560 to 1440,
        1920 to 1080,
        1280 to 720,
        854 to 480,
        640 to 360,
    )

    private fun decoderLine(codec: String, mime: String, probeCodec: String, preferred: Boolean): Triple<DiagLine, Boolean, Boolean> {
        val matching = DeviceCodecs.decoders.filter { info -> info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
        val hardware = matching.any { DeviceCodecs.isHardware(it) }
        val software = matching.any { !DeviceCodecs.isHardware(it) }
        var maxHeight = 0
        if (hardware || (codec == "H.264" && software)) {
            for ((w, h) in ladder) {
                if (DeviceCodecs.supports(probeCodec, w, h)) {
                    maxHeight = h
                    break
                }
            }
        }
        val line = DiagLine(
            "Decoder $codec",
            DiagRules.decoderText(codec, hardware, software, maxHeight),
            DiagRules.rateDecoder(codec, hardware, software, preferred),
        )
        return Triple(line, hardware, hardware || software)
    }

    private fun deviceLines(context: Context, f: DiagFacts): List<DiagLine> {
        val out = ArrayList<DiagLine>(8)
        out.add(
            DiagLine(
                "Gerät",
                "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                Light.Ok,
            ),
        )

        try {
            val h264 = decoderLine("H.264", "video/avc", "avc1", f.codecPref == 0)
            val vp9 = decoderLine("VP9", "video/x-vnd.on2.vp9", "vp09", f.codecPref == 1)
            val av1 = decoderLine("AV1", "video/av01", "av01", f.codecPref == 2)
            f.h264Hw = h264.second
            f.h264Any = h264.third
            f.vp9Hw = vp9.second
            f.av1Hw = av1.second
            out.add(h264.first)
            out.add(vp9.first)
            out.add(av1.first)
        } catch (e: Throwable) {
            out.add(DiagLine("Decoder", "nicht abfragbar (${e.javaClass.simpleName})", Light.Hint))
        }

        try {
            out.add(displayLine(context))
        } catch (e: Throwable) {
            out.add(DiagLine("Bildschirm", "nicht abfragbar (${e.javaClass.simpleName})", Light.Hint))
        }

        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            val availMb = info.availMem / (1024L * 1024L)
            val light = DiagRules.rateMemory(availMb, info.lowMemory, am.isLowRamDevice)
            f.memLight = light
            val low = if (am.isLowRamDevice) " · Gerät mit wenig Speicher" else ""
            out.add(
                DiagLine(
                    "Arbeitsspeicher",
                    DiagRules.sizeText(info.availMem) + " frei von " + DiagRules.sizeText(info.totalMem) + low,
                    light,
                ),
            )
        } catch (e: Throwable) {
            out.add(DiagLine("Arbeitsspeicher", "nicht abfragbar (${e.javaClass.simpleName})", Light.Hint))
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun displayLine(context: Context): DiagLine {
        val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = manager?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return DiagLine("Bildschirm", "nicht abfragbar", Light.Hint)
        val mode = display.mode
        val rates = display.supportedModes
            .filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
            .map { it.refreshRate.roundToInt() }
            .distinct()
            .sorted()
        val types: IntArray = when {
            Build.VERSION.SDK_INT >= 34 -> mode.supportedHdrTypes
            Build.VERSION.SDK_INT >= 24 -> display.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
            else -> IntArray(0)
        }
        val hdr = DiagRules.hdrNames(types)
        val text = buildString {
            append(mode.physicalWidth).append('×').append(mode.physicalHeight)
            append(" bei ").append(mode.refreshRate.roundToInt()).append(" Hz")
            append(" · HDR: ").append(if (hdr.isEmpty()) "nicht gemeldet" else hdr.joinToString(", "))
            if (rates.size > 1) {
                append(" · Bildrate umschaltbar: ").append(rates.joinToString(", ")).append(" Hz")
            } else {
                append(" · Bildrate nicht umschaltbar")
            }
        }
        return DiagLine("Bildschirm", text, Light.Ok)
    }
}
