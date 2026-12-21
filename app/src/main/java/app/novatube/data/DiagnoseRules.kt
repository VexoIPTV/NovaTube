package app.novatube.data

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.Locale

/** Die Ampel eines Prüfpunkts: in Ordnung, Hinweis oder Problem. */
enum class Light(val label: String) {
    Ok("In Ordnung"),
    Hint("Hinweis"),
    Problem("Problem"),
    ;

    /** Die schlechtere von beiden Ampeln. */
    fun worse(other: Light): Light = if (other.ordinal > ordinal) other else this
}

/** Eine Zeile im Testergebnis. */
data class DiagLine(val title: String, val value: String, val light: Light)

/** Gesamtergebnis: Ampel plus kurze Empfehlung in einfachem Deutsch. */
data class DiagSummary(val light: Light, val text: String)

/** Alles, was die Prüfungen herausgefunden haben und was in die Empfehlung einfließt (null = nicht ermittelt). */
class DiagFacts {
    var online: Boolean? = null
    var notValidated = false
    var vpn = false
    var hasV4: Boolean? = null
    var hasV6: Boolean? = null
    var dnsOk: Boolean? = null
    var dnsMs: Long? = null
    var infoOk: Boolean? = null
    var infoError: String? = null
    var client: String? = null
    var hasPot = false
    var expireLeft: Long? = null
    var boundFamily: IpFamily? = null
    var connFamily: IpFamily? = null

    /** HTTP-Antwort der ersten Anfrage; -1 = keine Antwort (Verbindungsfehler). */
    var firstCode: Int? = null

    /** HTTP-Antwort der Wiederholung nach der Pause. */
    var repeatCode: Int? = null

    /** Name der Anfrageart, auf die ausgewichen wurde, weil die bevorzugte abgelehnt wird (sonst null). */
    var fallbackMode: String? = null
    var speedMbit: Double? = null
    var needMbit: Double = 6.0
    var speedLight: Light = Light.Ok
    var h264Hw: Boolean? = null
    var h264Any: Boolean? = null
    var vp9Hw: Boolean? = null
    var av1Hw: Boolean? = null

    /** 0 = H.264 zuerst, 1 = VP9 zuerst, 2 = AV1 zuerst (wie in den Einstellungen). */
    var codecPref: Int = 0
    var memLight: Light = Light.Ok
}

/**
 * Bewertungs- und Auswertungsregeln für den Verbindungstest. Reine Logik ohne Android-Klassen,
 * damit sie sich im Build automatisch prüfen lässt.
 */
object DiagRules {

    /** Das Video, mit dem getestet wird, wenn der Verlauf nichts Passendes hat (öffentlich, lang genug für die Messung). */
    const val FALLBACK_VIDEO = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    // ---------- Adressen ----------

    fun familyOf(address: InetAddress?): IpFamily? = when (address) {
        is Inet4Address -> IpFamily.V4
        is Inet6Address -> IpFamily.V6
        else -> null
    }

    /** Eine IPv4-Adresse, mit der man ins Internet kommen kann (auch private Adressen hinter dem Router). */
    fun usableV4(address: InetAddress): Boolean =
        address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
            !address.isAnyLocalAddress && !address.isMulticastAddress

    /** Eine öffentliche IPv6-Adresse (keine lokale, keine Link-Local- und keine Unique-Local-Adresse fc00::/7). */
    fun usableV6(address: InetAddress): Boolean {
        if (address !is Inet6Address) return false
        if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isAnyLocalAddress) return false
        if (address.isMulticastAddress || address.isSiteLocalAddress) return false
        val first = address.address[0].toInt()
        return (first and 0xFE) != 0xFC
    }

    // ---------- Texte ----------

    fun transportLabel(wifi: Boolean, ethernet: Boolean, cellular: Boolean, bluetooth: Boolean, vpn: Boolean): String {
        val parts = ArrayList<String>(3)
        if (wifi) parts.add("WLAN")
        if (ethernet) parts.add("Kabel (Ethernet)")
        if (cellular) parts.add("Mobilfunk")
        if (bluetooth) parts.add("Bluetooth")
        if (vpn) parts.add("VPN")
        return if (parts.isEmpty()) "Unbekannte Verbindungsart" else parts.joinToString(" + ")
    }

    fun resolutionLabel(height: Int): String = when {
        height <= 0 -> "–"
        height >= 4320 -> "8K"
        height >= 2160 -> "4K"
        else -> "${height}p"
    }

    /** Android-Kennungen der HDR-Arten in lesbare Namen (1 Dolby Vision, 2 HDR10, 3 HLG, 4 HDR10+). */
    fun hdrNames(types: IntArray): List<String> {
        val out = ArrayList<String>(4)
        for (t in types) {
            val name = when (t) {
                1 -> "Dolby Vision"
                2 -> "HDR10"
                3 -> "HLG"
                4 -> "HDR10+"
                else -> null
            }
            if (name != null && name !in out) out.add(name)
        }
        return out
    }

    /** 812 MB, 2,1 GB (deutsche Schreibweise). */
    fun sizeText(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.GERMANY, "%.1f GB", mb / 1024.0)
        } else {
            String.format(Locale.GERMANY, "%d MB", mb.toLong())
        }
    }

    /** 21540 -> "5 h 59 min", 600 -> "10 min", 45 -> "45 s". */
    fun durationText(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        return when {
            s >= 3600L -> "${s / 3600L} h ${(s % 3600L) / 60L} min"
            s >= 60L -> "${s / 60L} min"
            else -> "$s s"
        }
    }

    fun expireText(leftSeconds: Long?): String = when {
        leftSeconds == null -> "keine Ablaufzeit in der Adresse"
        leftSeconds > 0L -> "noch ${durationText(leftSeconds)} gültig"
        else -> "seit ${durationText(-leftSeconds)} abgelaufen"
    }

    fun codecPrefName(pref: Int): String = when (pref) {
        1 -> "VP9"
        2 -> "AV1"
        else -> "H.264"
    }

    // ---------- Messwerte ----------

    /** Megabit pro Sekunde aus Bytes und Millisekunden (sehr kurze Zeiten werden auf 30 ms angehoben). */
    fun mbitPerSecond(bytes: Long, millis: Long): Double {
        if (bytes <= 0L) return 0.0
        val seconds = millis.coerceAtLeast(30L) / 1000.0
        return bytes * 8.0 / 1_000_000.0 / seconds
    }

    /** Wie viele Mbit/s die gewählte Qualität mindestens braucht (Bitrate plus Ton, sonst Schätzung nach Höhe). */
    fun needMbit(bitrateBps: Long, height: Int): Double = when {
        bitrateBps > 0L -> bitrateBps / 1_000_000.0 + 0.25
        height >= 2160 -> 22.0
        height >= 1440 -> 12.0
        height >= 1080 -> 6.0
        height >= 720 -> 3.5
        else -> 1.5
    }

    /** Wie lange das Laden der Videoinfos dauern darf (der erste Aufruf braucht länger als spätere). */
    fun rateInfoTime(ms: Long): Light = when {
        ms < 8_000L -> Light.Ok
        ms < 20_000L -> Light.Hint
        else -> Light.Problem
    }

    fun rateDns(ms: Long): Light = when {
        ms < 300L -> Light.Ok
        ms < 1500L -> Light.Hint
        else -> Light.Problem
    }

    /** Doppelte Bitrate als Reserve = in Ordnung, ab 1,2-fach knapp, darunter zu langsam. */
    fun rateSpeed(mbit: Double, needMbit: Double): Light {
        val need = needMbit.coerceAtLeast(2.0)
        return when {
            mbit >= need * 2.0 -> Light.Ok
            mbit >= need * 1.2 -> Light.Hint
            else -> Light.Problem
        }
    }

    /** Stream-Adressen gelten rund 6 Stunden. Abgelaufen oder viel zu lang gültig deutet auf eine falsche Geräteuhr. */
    fun clockSuspect(leftSeconds: Long?): Boolean =
        leftSeconds != null && (leftSeconds <= 0L || leftSeconds > 8L * 3600L)

    fun rateExpire(leftSeconds: Long?): Light = when {
        leftSeconds == null -> Light.Hint
        leftSeconds <= 0L -> Light.Problem
        clockSuspect(leftSeconds) -> Light.Hint
        leftSeconds < 600L -> Light.Hint
        else -> Light.Ok
    }

    fun rateMemory(availMb: Long, lowMemory: Boolean, lowRamDevice: Boolean): Light = when {
        lowMemory -> Light.Problem
        availMb < 300L -> Light.Hint
        lowRamDevice && availMb < 700L -> Light.Hint
        else -> Light.Ok
    }

    /**
     * H.264 ist die Grundlage und sollte per Hardware laufen. VP9 und AV1 sind nur ein Problem,
     * wenn der Nutzer sie als bevorzugtes Format gewählt hat, das Gerät sie aber nicht in Hardware kann.
     */
    fun rateDecoder(codec: String, hasHardware: Boolean, hasSoftware: Boolean, preferred: Boolean): Light = when {
        codec == "H.264" -> when {
            hasHardware -> Light.Ok
            hasSoftware -> Light.Hint
            else -> Light.Problem
        }
        hasHardware -> Light.Ok
        preferred -> Light.Hint
        else -> Light.Ok
    }

    fun decoderText(codec: String, hasHardware: Boolean, hasSoftware: Boolean, maxHeight: Int): String = when {
        hasHardware -> "Hardware-Decoder, bis ${resolutionLabel(maxHeight)}"
        hasSoftware && codec == "H.264" -> "nur Software, bis ${resolutionLabel(maxHeight)} (kann ruckeln)"
        hasSoftware -> "nur Software (wird von VexoTube nicht genutzt)"
        else -> "nicht vorhanden"
    }

    // ---------- Testvideo ----------

    /** Das zuletzt gesehene normale Video (kein Live, kein Short, nicht zu kurz für die Messung), sonst [fallback]. */
    fun pickTestVideoUrl(history: List<HistoryEntry>, fallback: String = FALLBACK_VIDEO): String {
        for (e in history) {
            val v = e.video
            if (v.isLive || v.isShort || v.url.isBlank()) continue
            val seconds = if (v.durationSec > 0L) v.durationSec else e.durationMs / 1000L
            if (seconds in 1L..89L) continue
            return v.url
        }
        return fallback
    }

    // ---------- Empfehlung ----------

    /**
     * Fasst alle Ergebnisse zu einer Ampel und höchstens drei Sätzen zusammen. Die wichtigste Ursache steht zuerst:
     * kein Netz, dann DNS, Videoinfos, IP-Bindung, Ablehnung (403), Tempo, Gerät.
     */
    fun summarize(lines: List<DiagLine>, f: DiagFacts): DiagSummary {
        val found = ArrayList<Pair<Light, String>>()

        if (f.online == false) {
            found.add(Light.Problem to "Das Gerät hat keine Internetverbindung: Prüfe WLAN oder Netzwerkkabel und den Router.")
            return finish(lines, found)
        }
        if (f.dnsOk == false) {
            found.add(
                Light.Problem to "YouTube lässt sich im Netz nicht finden (DNS): Prüfe den DNS-Server im Router, " +
                    "vielleicht blockiert ein Werbefilter YouTube.",
            )
        }
        if (f.infoOk == false) {
            val why = f.infoError?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            found.add(
                Light.Problem to "Die Videoinfos von YouTube ließen sich nicht laden$why: " +
                    "Das liegt am Netz oder an YouTube, versuche es später noch einmal.",
            )
        }

        val bound = f.boundFamily
        val conn = f.connFamily
        val first = f.firstCode
        val rejected = first == 403 || first == 410
        if (bound != null && conn != null && bound != conn) {
            found.add(
                Light.Problem to "Die Stream-Adresse ist an ${bound.label} gebunden, der Abruf lief aber über ${conn.label}: " +
                    "Das löst HTTP 403 aus, schalte IPv6 am Router aus.",
            )
        } else if (rejected) {
            val cause = when {
                f.vpn -> "ein VPN ist aktiv, schalte es für den Test aus"
                clockSuspect(f.expireLeft) -> "die Uhrzeit des Geräts stimmt wohl nicht, stelle in den Android-Einstellungen die automatische Uhrzeit ein"
                f.hasV6 == true && bound == IpFamily.V4 ->
                    "das Netz hat IPv6, die Stream-Adresse ist aber an IPv4 gebunden, das kann 403 auslösen"
                StreamUrlInfo.poTokenMissing(f.client, f.hasPot) ->
                    "die Adresse hat kein PO-Token, das verlangt YouTube bei Web-Adressen oft"
                else -> "das passiert bei wechselnder Internet-Adresse (VPN, Proxy) oder wenn YouTube die Adresse sperrt, versuche es später noch einmal"
            }
            found.add(Light.Problem to "YouTube hat den Videoabruf abgelehnt (HTTP $first): $cause.")
        } else if (first != null && first != 200 && first != 206 && f.infoOk != false) {
            if (first < 0) {
                found.add(
                    Light.Problem to "Zum Videoserver ließ sich keine Verbindung aufbauen: " +
                        "Prüfe Netz und Router (Firewall, Werbefilter).",
                )
            } else {
                found.add(Light.Problem to "Der Videoserver hat unerwartet geantwortet (HTTP $first): Versuche es später noch einmal.")
            }
        }

        val again = f.repeatCode
        val firstOk = first == 200 || first == 206
        if (firstOk && again != null && again != 200 && again != 206) {
            if (again == 403 || again == 410) {
                val extra = if (f.vpn) " (ein VPN ist aktiv)" else ""
                found.add(
                    Light.Problem to "Die erste Anfrage ging durch, die Wiederholung nach 2 Sekunden wurde mit HTTP $again abgelehnt$extra: " +
                        "So entsteht der Abbruch mitten im Video, meist durch VPN, Proxy oder wechselnde Adresse (IPv4/IPv6).",
                )
            } else {
                found.add(
                    Light.Problem to "Die Wiederholung nach 2 Sekunden ist fehlgeschlagen (${if (again < 0) "keine Antwort" else "HTTP $again"}): " +
                        "Die Verbindung ist unstabil, prüfe WLAN-Empfang oder nutze ein Kabel.",
                )
            }
        }

        if (!rejected && clockSuspect(f.expireLeft)) {
            found.add(
                Light.Hint to "Die Uhr des Geräts geht vermutlich falsch (die Ablaufzeit der Adresse passt nicht): " +
                    "Stelle in den Android-Einstellungen die automatische Uhrzeit ein.",
            )
        }

        val mode = f.fallbackMode
        if (mode != null && firstOk) {
            found.add(
                Light.Hint to "YouTube lehnt die bevorzugte Anfrageart ab, VexoTube weicht automatisch auf „$mode“ aus: " +
                    "Das ist normal, der Videostart dauert nur etwas länger.",
            )
        }

        val speed = f.speedMbit
        if (speed != null && firstOk) {
            val shown = String.format(Locale.GERMANY, "%.0f", speed)
            when (f.speedLight) {
                Light.Problem -> found.add(
                    Light.Problem to "Das Netz ist für diese Qualität zu langsam ($shown Mbit/s): " +
                        "Wähle in den Einstellungen eine niedrigere Standardqualität oder nutze ein Kabel statt WLAN.",
                )
                Light.Hint -> found.add(
                    Light.Hint to "Das Netz reicht nur knapp ($shown Mbit/s): " +
                        "Bei hoher Auflösung kann das Bild stocken, eine niedrigere Standardqualität ist sicherer.",
                )
                Light.Ok -> Unit
            }
        }

        if (f.dnsOk == true) {
            val ms = f.dnsMs
            if (ms != null && rateDns(ms) != Light.Ok) {
                found.add(
                    rateDns(ms) to "Die Namensauflösung ist langsam ($ms ms): " +
                        "Videos starten zäh, ein anderer DNS-Server im Router (z. B. 1.1.1.1) hilft oft.",
                )
            }
        }
        if (f.vpn && !rejected && !(again == 403 || again == 410)) {
            found.add(
                Light.Hint to "Ein VPN ist aktiv: Es kann Stream-Adressen an eine andere IP binden und HTTP 403 auslösen.",
            )
        }
        if (StreamUrlInfo.poTokenMissing(f.client, f.hasPot) && !rejected) {
            found.add(
                Light.Hint to "Die Stream-Adresse hat kein PO-Token: Bei Web-Adressen lehnt YouTube sie manchmal nach einer Weile ab.",
            )
        }
        if (f.h264Any == false) {
            found.add(Light.Problem to "Das Gerät hat keinen H.264-Decoder: Videos lassen sich vermutlich nicht abspielen.")
        } else if (f.codecPref == 1 && f.vp9Hw == false) {
            found.add(
                Light.Hint to "Das bevorzugte Format VP9 hat auf diesem Gerät keinen Hardware-Decoder: " +
                    "Stelle in den Einstellungen „Videoformat“ auf H.264, sonst droht Krisselbild oder Ruckeln.",
            )
        } else if (f.codecPref == 2 && f.av1Hw == false) {
            found.add(
                Light.Hint to "Das bevorzugte Format AV1 hat auf diesem Gerät keinen Hardware-Decoder: " +
                    "Stelle in den Einstellungen „Videoformat“ auf H.264.",
            )
        }
        if (f.memLight != Light.Ok) {
            found.add(f.memLight to "Der freie Speicher ist knapp: Schließe andere Apps oder wähle eine niedrigere Qualität.")
        }
        if (f.notValidated && found.isNotEmpty()) {
            found.add(
                Light.Hint to "Android meldet für diese Verbindung keinen Internetzugang: Prüfe Router und Internetanbieter.",
            )
        }
        return finish(lines, found)
    }

    private fun finish(lines: List<DiagLine>, found: List<Pair<Light, String>>): DiagSummary {
        var light = Light.Ok
        for (l in lines) light = light.worse(l.light)
        for (p in found) light = light.worse(p.first)
        val text = when {
            found.isNotEmpty() -> found.take(3).joinToString(" ") { it.second }
            light == Light.Ok -> "Alles in Ordnung: Netz, Stream-Adresse und Gerät passen zusammen, die Wiedergabe sollte zuverlässig laufen."
            else -> "Einzelne Punkte sind auffällig, sie sind in der Liste markiert."
        }
        return DiagSummary(light, text)
    }

    /** Das vollständige Ergebnis als Text für das Fehlerprotokoll. */
    fun reportText(lines: List<DiagLine>, summary: DiagSummary): String = buildString {
        append("Gesamt: ").append(summary.light.label).append('\n')
        append(summary.text).append('\n')
        for (l in lines) {
            val tag = when (l.light) {
                Light.Ok -> "OK"
                Light.Hint -> "HINWEIS"
                Light.Problem -> "PROBLEM"
            }
            append('[').append(tag).append("] ").append(l.title).append(": ").append(l.value).append('\n')
        }
    }.trimEnd()
}
