package app.novatube.data

import java.util.Locale

/** Kleine Formatierhelfer (deutsche Schreibweise). */
object Fmt {

    /** 3725 -> "1:02:05", 95 -> "1:35". */
    fun duration(totalSeconds: Long): String {
        if (totalSeconds < 0) return ""
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return if (h > 0) {
            String.format(Locale.GERMANY, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.GERMANY, "%d:%02d", m, s)
        }
    }

    fun clock(ms: Long): String = duration((ms.coerceAtLeast(0)) / 1000)

    /** 1_250_000 -> "1,3 Mio.", 12_400 -> "12 Tsd.". */
    fun count(n: Long): String = when {
        n >= 1_000_000_000L -> compact(n / 1_000_000_000.0, "Mrd.")
        n >= 1_000_000L -> compact(n / 1_000_000.0, "Mio.")
        n >= 10_000L -> "${n / 1000} Tsd."
        n >= 1_000L -> compact(n / 1000.0, "Tsd.")
        else -> n.toString()
    }

    private fun compact(value: Double, unit: String): String {
        val s = String.format(Locale.GERMANY, "%.1f", value)
        val trimmed = if (s.endsWith(",0")) s.dropLast(2) else s
        return "$trimmed $unit"
    }

    fun views(n: Long): String? = if (n < 0) null else "${count(n)} Aufrufe"

    fun subscribers(n: Long): String? = if (n < 0) null else "${count(n)} Abonnenten"

    /** "Kanal • 1,2 Mio. Aufrufe • vor 3 Tagen". */
    fun videoMeta(v: VideoItem): String {
        val parts = ArrayList<String>(3)
        if (v.channel.isNotBlank()) parts.add(v.channel)
        if (!v.isLive) {
            views(v.views)?.let { parts.add(it) }
            v.uploaded?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
        } else {
            parts.add("Live")
        }
        return parts.joinToString(" • ")
    }
}
