package app.novatube.data

import java.net.URLDecoder

/** Internet-Protokoll-Familie einer Adresse. */
enum class IpFamily(val label: String) {
    V4("IPv4"),
    V6("IPv6"),
}

/**
 * Liest aus einer YouTube-Stream-Adresse nur die technischen Angaben aus, die für die Fehlersuche wichtig sind:
 * Ablaufzeit (`expire`), gebundene IP (`ip`), PO-Token (`pot`) und Client (`c`). Persönliche Daten werden nie ausgegeben.
 * Reine Logik ohne Android-Klassen, damit sie sich im Test prüfen lässt.
 */
object StreamUrlInfo {

    /** Wert eines Adress-Parameters (wie `Uri.getQueryParameter`: der erste Treffer, entschlüsselt). */
    fun param(url: String, name: String): String? {
        val withoutFragment = url.substringBefore('#')
        val queryStart = withoutFragment.indexOf('?')
        if (queryStart < 0) return null
        for (pair in withoutFragment.substring(queryStart + 1).split('&')) {
            if (pair.isEmpty()) continue
            val eq = pair.indexOf('=')
            val key = if (eq < 0) pair else pair.substring(0, eq)
            if (decode(key) != name) continue
            return if (eq < 0) "" else decode(pair.substring(eq + 1))
        }
        return null
    }

    private fun decode(text: String): String = try {
        URLDecoder.decode(text, "UTF-8")
    } catch (e: IllegalArgumentException) {
        text
    }

    /** Sekunden bis zum Ablauf (negativ = schon abgelaufen); null, wenn die Adresse keine Ablaufzeit hat. */
    fun expireLeftSeconds(url: String, nowSeconds: Long = System.currentTimeMillis() / 1000L): Long? =
        param(url, "expire")?.toLongOrNull()?.let { it - nowSeconds }

    /** Familie der IP, an die YouTube die Adresse gebunden hat; null, wenn kein `ip=` enthalten ist. */
    fun boundFamily(url: String): IpFamily? {
        val ip = param(url, "ip") ?: return null
        if (ip.isEmpty()) return null
        return if (ip.contains(':')) IpFamily.V6 else IpFamily.V4
    }

    fun hasPoToken(url: String): Boolean = param(url, "pot") != null

    fun client(url: String): String? = param(url, "c")

    /** Web-Clients brauchen ein PO-Token, die App-Clients (Android, iOS, TV) in der Regel nicht. */
    fun clientNeedsPoToken(client: String?): Boolean {
        val c = client?.uppercase() ?: return false
        return c.startsWith("WEB") || c == "MWEB"
    }

    /** Web-Adressen ohne PO-Token lehnt YouTube öfter ab; andere Clients kommen ohne aus. */
    fun poTokenMissing(client: String?, hasPot: Boolean): Boolean = !hasPot && clientNeedsPoToken(client)

    /** Verrät, warum eine Stream-Adresse abgelehnt wird (ohne persönliche Daten): Client, Ablauf, Token, IP-Art. */
    fun describe(url: String, nowSeconds: Long = System.currentTimeMillis() / 1000L): String {
        val left = expireLeftSeconds(url, nowSeconds)
        val validity = when {
            left == null -> "ohne Ablaufzeit"
            left > 0L -> "noch ${left / 60L} min gültig"
            else -> "seit ${-left / 60L} min abgelaufen"
        }
        val ip = param(url, "ip")
        val ipKind = when {
            ip == null -> "IP unbekannt"
            ip.contains(':') -> "an IPv6 gebunden"
            else -> "an IPv4 gebunden"
        }
        val pot = if (param(url, "pot") != null) "mit" else "ohne"
        return "Client ${param(url, "c") ?: "?"}, $validity, $ipKind, $pot PO-Token"
    }
}
