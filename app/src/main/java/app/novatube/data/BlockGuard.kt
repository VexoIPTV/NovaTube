package app.novatube.data

import java.net.Inet4Address
import java.net.InetAddress

/**
 * Merkt sich, ob YouTube die Verbindung gerade sperrt (Meldung „Anmelden, um zu bestätigen, dass du kein Bot bist“).
 * Solange die Sperre frisch ist, lädt die App nichts mehr auf Verdacht vor: Jede weitere Anfrage macht eine
 * auffällige Adresse nur noch auffälliger. Reine Logik ohne Android, damit sie sich testen lässt.
 */
class BlockTracker(private val coolDownMs: Long = 10 * 60_000L) {
    private var blockedAt = 0L
    private var strikeCount = 0

    @Synchronized
    fun noteBlocked(now: Long) {
        blockedAt = now
        strikeCount += 1
    }

    @Synchronized
    fun noteSuccess() {
        blockedAt = 0L
        strikeCount = 0
    }

    @Synchronized
    fun isBlocked(now: Long): Boolean = blockedAt != 0L && now - blockedAt < coolDownMs

    /** Wie oft YouTube seit dem letzten Erfolg abgelehnt hat. */
    @Synchronized
    fun strikes(): Int = strikeCount
}

/** Lässt höchstens [limit] Vorladevorgänge gleichzeitig laufen und keinen, solange gesperrt ist. */
class PrefetchGate(private val limit: Int = 1) {
    private var running = 0

    @Synchronized
    fun tryStart(blocked: Boolean): Boolean {
        if (blocked || running >= limit) return false
        running += 1
        return true
    }

    @Synchronized
    fun finish() {
        if (running > 0) running -= 1
    }
}

/** Reihenfolge der Adressen für Google-Server: gewünschte Familie zuerst, die andere bleibt als Rückfall. */
object AddressOrder {
    fun order(all: List<InetAddress>, ipv6First: Boolean): List<InetAddress> {
        val v4 = all.filterIsInstance<Inet4Address>()
        val other = all.filter { it !is Inet4Address }
        if (v4.isEmpty() || other.isEmpty()) return all
        return if (ipv6First) other + v4 else v4 + other
    }

    fun hasIpv6(all: List<InetAddress>): Boolean = all.any { it !is Inet4Address }

    /** Einstellung: 0 Automatisch, 1 IPv6 zuerst, 2 IPv4 zuerst. [autoV6] gilt nur bei „Automatisch“. */
    fun ipv6First(mode: Int, autoV6: Boolean): Boolean = when (mode) {
        1 -> true
        2 -> false
        else -> autoV6
    }

    fun modeLabel(mode: Int): String = when (mode) {
        1 -> "IPv6 zuerst"
        2 -> "IPv4 zuerst"
        else -> "Automatisch"
    }

    fun nextMode(mode: Int): Int = (mode + 1) % 3
}
