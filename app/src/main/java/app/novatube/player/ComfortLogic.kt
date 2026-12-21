package app.novatube.player

import java.util.Locale

/*
 * Reine Logik für die Player-Funktionen (Wiederholen, Untertitel-Stil, Tonspur, HDR).
 * Hier steht bewusst nichts von Android oder NewPipe, damit sich alles als normaler Test prüfen lässt.
 */

// ---------- Wiederholen ----------

enum class RepeatKind { OFF, ONE, PLAYLIST }

object RepeatLogic {

    fun label(kind: RepeatKind): String = when (kind) {
        RepeatKind.OFF -> "Aus"
        RepeatKind.ONE -> "Dieses Video"
        RepeatKind.PLAYLIST -> "Playlist"
    }

    /** Nächste Stufe: Aus, Dieses Video, Playlist, wieder Aus. Nicht mögliche Stufen werden übersprungen. */
    fun next(current: RepeatKind, canOne: Boolean, canPlaylist: Boolean): RepeatKind {
        val order = listOf(RepeatKind.OFF, RepeatKind.ONE, RepeatKind.PLAYLIST)
        var index = order.indexOf(current)
        repeat(order.size) {
            index = (index + 1) % order.size
            val kind = order[index]
            if (kind == RepeatKind.OFF) return kind
            if (kind == RepeatKind.ONE && canOne) return kind
            if (kind == RepeatKind.PLAYLIST && canPlaylist) return kind
        }
        return RepeatKind.OFF
    }

    /** Kennung einer Playlist: gleiche Videos in gleicher Reihenfolge ergeben dieselbe Kennung. */
    fun playlistKey(ids: List<String>): String =
        ids.size.toString() + ":" + ids.firstOrNull().orEmpty() + ":" + ids.joinToString(",").hashCode()
}

// ---------- Untertitel-Stil ----------

object SubtitleStyleLogic {
    /** Textgröße in Prozent (100 = normal), passend zu [sizeNames]. */
    val sizes = listOf(75, 100, 135, 180)
    val sizeNames = listOf("Klein", "Normal", "Groß", "Sehr groß")
    val backgroundNames = listOf("Keiner", "Halbtransparent", "Schwarz")
    val colorNames = listOf("Weiß", "Gelb")

    /** Älter gespeicherte Werte (z. B. 125 oder 150) werden der nächstliegenden Stufe zugeordnet. */
    fun sizeIndex(scale: Int): Int {
        var best = 0
        for (i in sizes.indices) {
            if (kotlin.math.abs(sizes[i] - scale) < kotlin.math.abs(sizes[best] - scale)) best = i
        }
        return best
    }

    fun sizeName(scale: Int): String = sizeNames[sizeIndex(scale)]

    fun nextSize(scale: Int): Int = sizes[(sizeIndex(scale) + 1) % sizes.size]

    fun nextIndex(value: Int, count: Int): Int = (value.coerceIn(0, count - 1) + 1) % count

    fun backgroundName(value: Int): String = backgroundNames[value.coerceIn(0, backgroundNames.size - 1)]

    fun colorName(value: Int): String = colorNames[value.coerceIn(0, colorNames.size - 1)]
}

// ---------- Tonspur ----------

/** Eine Tonspur-Datei eines Videos (so viel, wie die Auswahl braucht). */
data class AudioCandidate(
    val index: Int,
    val trackId: String?,
    /** Sprachcode, z. B. "de" (oder null). */
    val language: String?,
    /** Volle Sprachkennung, z. B. "pt-BR" (oder null). */
    val languageTag: String?,
    /** ORIGINAL, DUBBED, DESCRIPTIVE, SECONDARY oder null. */
    val type: String?,
    val name: String?,
    val bitrate: Int,
)

/** Eine wählbare Tonspur für das Menü. [index] zeigt auf die beste Datei dieser Spur. */
data class AudioTrackChoice(val id: String, val label: String, val index: Int)

object AudioTrackLogic {

    private fun isOriginal(type: String?): Boolean = type == null || type == "ORIGINAL"

    fun typeLabel(type: String?): String? = when (type) {
        "ORIGINAL" -> "Original"
        "DUBBED" -> "Synchronisiert"
        "DESCRIPTIVE" -> "Audiodeskription"
        "SECONDARY" -> "Zweite Tonspur"
        else -> null
    }

    /**
     * Welche Datei wird abgespielt? Reihenfolge: Wahl im Menü, dann die Einstellung
     * (0 = Original, 1 = Gerätesprache), sonst wie bisher die beste Originalspur.
     */
    fun choose(
        candidates: List<AudioCandidate>,
        preference: Int,
        deviceLanguage: String,
        pickedTrackId: String?,
    ): Int? {
        if (candidates.isEmpty()) return null
        if (pickedTrackId != null) {
            val picked = candidates.filter { it.trackId == pickedTrackId }.maxByOrNull { it.bitrate }
            if (picked != null) return picked.index
        }
        if (preference == 1 && deviceLanguage.isNotBlank()) {
            val inLanguage = candidates.filter {
                it.language.equals(deviceLanguage, ignoreCase = true) && (isOriginal(it.type) || it.type == "DUBBED")
            }
            if (inLanguage.isNotEmpty()) {
                val originals = inLanguage.filter { isOriginal(it.type) }
                return (if (originals.isNotEmpty()) originals else inLanguage).maxByOrNull { it.bitrate }?.index
            }
        }
        val originals = candidates.filter { isOriginal(it.type) }
        return (if (originals.isNotEmpty()) originals else candidates).maxByOrNull { it.bitrate }?.index
    }

    private fun languageName(candidate: AudioCandidate, full: Boolean): String {
        val tag = candidate.languageTag ?: candidate.language
        if (!tag.isNullOrBlank()) {
            val locale = Locale.forLanguageTag(tag)
            val text = if (full) locale.getDisplayName(Locale.GERMAN) else locale.getDisplayLanguage(Locale.GERMAN)
            if (text.isNotBlank() && !text.equals(tag, ignoreCase = true)) return text
        }
        val name = candidate.name
        if (!name.isNullOrBlank()) return name
        return tag ?: "Unbekannt"
    }

    /**
     * Die wählbaren Tonspuren. Gibt es nur eine (oder keine Kennung), ist die Liste leer:
     * dann wird im Menü auch nichts angeboten.
     */
    fun tracks(candidates: List<AudioCandidate>): List<AudioTrackChoice> {
        val groups = LinkedHashMap<String, MutableList<AudioCandidate>>()
        for (c in candidates) {
            val key = c.trackId?.takeIf { it.isNotBlank() } ?: continue
            groups.getOrPut(key) { ArrayList() }.add(c)
        }
        if (groups.size < 2) return emptyList()
        data class Entry(val id: String, val best: AudioCandidate, val type: String?)
        val entries = groups.map { (id, list) ->
            val best = list.maxByOrNull { it.bitrate }!!
            Entry(id, best, list.firstOrNull { it.type != null }?.type)
        }
        fun label(entry: Entry, full: Boolean): String {
            val language = languageName(entry.best, full)
            val type = typeLabel(entry.type)
            return if (type == null) language else "$language · $type"
        }
        val short = entries.map { label(it, false) }
        val labels = entries.mapIndexed { i, entry ->
            if (short.count { it == short[i] } > 1) label(entry, true) else short[i]
        }
        // Bei immer noch gleichen Namen wird gezählt, damit sich die Einträge unterscheiden.
        val used = HashMap<String, Int>()
        val finalLabels = labels.map { text ->
            val n = (used[text] ?: 0) + 1
            used[text] = n
            if (labels.count { it == text } > 1) "$text ($n)" else text
        }
        fun rank(type: String?): Int = when (type) {
            null, "ORIGINAL" -> 0
            "DUBBED" -> 1
            "SECONDARY" -> 2
            else -> 3
        }
        return entries.indices
            .sortedWith(compareBy<Int> { rank(entries[it].type) }.thenBy { finalLabels[it] })
            .map { AudioTrackChoice(entries[it].id, finalLabels[it], entries[it].best.index) }
    }
}

// ---------- HDR ----------

object HdrLogic {
    /** HDR gibt es nur ab dieser Höhe; darunter bleibt es bei SDR. */
    const val MIN_HEIGHT = 1080

    // Werte von Display.HdrCapabilities
    const val TYPE_DOLBY_VISION = 1
    const val TYPE_HDR10 = 2
    const val TYPE_HLG = 3
    const val TYPE_HDR10_PLUS = 4

    /** Bekannte YouTube-HDR-Formate: 330 bis 337 (VP9 Profil 2) und 694 bis 702 (AV1, 10 Bit). */
    fun isHdrItag(itag: Int): Boolean = itag in 330..337 || itag in 694..702

    private fun parts(codec: String?): List<String> = codec?.lowercase(Locale.ROOT)?.split('.') ?: emptyList()

    private fun isVp9(codec: String?): Boolean {
        val c = codec?.lowercase(Locale.ROOT) ?: return false
        return c.startsWith("vp09") || c.startsWith("vp9")
    }

    private fun isAv1(codec: String?): Boolean {
        val c = codec?.lowercase(Locale.ROOT) ?: return false
        return c.startsWith("av01") || c.startsWith("av1")
    }

    /**
     * Übertragungsfunktion aus dem Codec-Text: 16 = PQ (HDR10), 18 = HLG, sonst -1 (unbekannt oder SDR).
     * VP9: vp09.PP.LL.BB.CC.cp.tc.mc.FF, AV1: av01.P.LLT.BB.M.CCC.cp.tc.mc.F.
     */
    fun transfer(codec: String?): Int {
        val p = parts(codec)
        val value = when {
            isVp9(codec) -> p.getOrNull(6)
            isAv1(codec) -> p.getOrNull(7)
            else -> null
        } ?: return -1
        return value.toIntOrNull() ?: -1
    }

    /** Ist das ein HDR-Stream? Erkennung über die itag-Nummer oder die Farbangaben im Codec-Text. */
    fun isHdr(itag: Int, codec: String?): Boolean {
        if (isHdrItag(itag)) return true
        val t = transfer(codec)
        return t == 16 || t == 18
    }

    /** Codec-Text für die Prüfung; fehlt er, wird er aus der itag-Nummer abgeleitet. */
    fun effectiveCodec(itag: Int, codec: String?): String? {
        if (!codec.isNullOrBlank()) return codec
        return when {
            itag in 330..337 -> "vp09.02.51.10.01.09.16.09.00"
            itag in 694..702 -> "av01.0.12M.10.0.110.09.16.09.0"
            else -> null
        }
    }

    /**
     * Meldet der Bildschirm das passende HDR? HLG-Videos brauchen HLG; sonst (PQ, auch im Zweifel)
     * muss HDR10 oder HDR10+ gemeldet werden.
     */
    fun displayOk(types: Set<Int>, codec: String?): Boolean {
        if (types.isEmpty()) return false
        return if (transfer(codec) == 18) {
            TYPE_HLG in types
        } else {
            TYPE_HDR10 in types || TYPE_HDR10_PLUS in types
        }
    }

    /**
     * Profile (Werte von MediaCodecInfo.CodecProfileLevel), die ein Decoder für dieses HDR-Format melden muss.
     * VP9: Profil 2 (4), VP9Profile2HDR (0x1000), HDR10Plus (0x4000). AV1: Main10 (2), Main10HDR10 (0x1000), HDR10Plus (0x2000).
     */
    fun decoderProfiles(codec: String?): Set<Int> = when {
        isVp9(codec) -> setOf(4, 0x1000, 0x4000)
        isAv1(codec) -> setOf(2, 0x1000, 0x2000)
        else -> emptySet()
    }
}
