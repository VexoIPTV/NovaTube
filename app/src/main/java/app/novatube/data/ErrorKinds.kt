package app.novatube.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

/**
 * Ordnet Fehler beim Abrufen von YouTube ein und liefert eine verständliche Meldung dazu.
 * Die Einordnung läuft über die Klassennamen (auch in der Ursachenkette), damit sie ohne Android testbar ist.
 */
object ErrorKinds {

    enum class Kind { AgeRestricted, Geographic, Private, Paid, Blocked, Captcha, Offline, Network, Changed, Other }

    private fun chain(e: Throwable): List<Throwable> {
        val out = ArrayList<Throwable>()
        var current: Throwable? = e
        while (current != null && out.size < 8 && out.none { it === current }) {
            out.add(current)
            current = current.cause
        }
        return out
    }

    fun classify(e: Throwable): Kind {
        val all = chain(e)
        val names = all.map { it.javaClass.simpleName }
        fun has(part: String) = names.any { it.contains(part) }
        return when {
            has("AgeRestricted") -> Kind.AgeRestricted
            has("Geographic") -> Kind.Geographic
            has("Private") -> Kind.Private
            has("Paid") -> Kind.Paid
            has("NotBot") -> Kind.Blocked
            has("ReCaptcha") -> Kind.Captcha
            has("UnknownHost") || has("ConnectException") || has("SocketTimeout") || has("NoRouteToHost") -> Kind.Offline
            all.any { it is IOException } -> Kind.Network
            names.any { it == "ParsingException" || it == "ExtractionException" || it.contains("JsonParser") } -> Kind.Changed
            else -> Kind.Other
        }
    }

    fun message(kind: Kind, e: Throwable): String = when (kind) {
        Kind.AgeRestricted -> "Dieses Video ist altersbeschränkt und lässt sich ohne Anmeldung nicht abspielen."
        Kind.Geographic -> "Dieses Video ist in deiner Region nicht verfügbar."
        Kind.Private -> "Dieses Video ist privat."
        Kind.Paid -> "Dieses Video ist kostenpflichtig."
        Kind.Blocked -> "YouTube blockiert gerade die Verbindung deines Internetanschlusses (IP-Sperre). " +
            "Das liegt nicht an der App. Router kurz vom Strom nehmen, im Handy-Hotspot testen oder später noch einmal versuchen."
        Kind.Captcha -> "YouTube verlangt eine Bestätigung. Bitte später noch einmal versuchen."
        Kind.Offline -> "Keine Internetverbindung."
        Kind.Network -> "Netzwerkfehler. Bitte die Verbindung prüfen."
        Kind.Changed -> "YouTube hat offenbar etwas geändert. VexoTube sucht ein Update. Falls keins da ist, bitte später erneut versuchen."
        Kind.Other -> e.message?.take(160) ?: "Unbekannter Fehler"
    }

    /**
     * Lohnt sich ein sofortiger zweiter Versuch? Ja bei kurzen Verbindungsaussetzern, nein bei Zeitüberschreitung
     * (da hat man schon lange gewartet) und bei der YouTube-Bestätigungsabfrage.
     */
    fun isTransient(e: Throwable): Boolean {
        val all = chain(e)
        val names = all.map { it.javaClass.simpleName }
        if (names.any { it.contains("ReCaptcha") || it.contains("NotBot") }) return false
        if (names.any { it.contains("SocketTimeout") || it.contains("InterruptedIO") }) return false
        return all.any { it is IOException }
    }
}

/** Zählt, wie oft YouTube-Antworten nicht mehr zum Extraktor passten (Hinweis auf eine YouTube-Änderung). */
object Breakage {
    var count by mutableIntStateOf(0)
        private set

    fun note() {
        count += 1
    }
}

/** Erlaubt eine Handlung höchstens alle [gapMs] Millisekunden. */
class CheckCooldown(private val gapMs: Long) {
    private var last = 0L

    @Synchronized
    fun due(now: Long): Boolean {
        if (last != 0L && now - last < gapMs) return false
        last = now
        return true
    }
}
