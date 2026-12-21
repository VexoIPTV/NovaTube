package app.novatube.player

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.services.youtube.ItagItem

/**
 * HDR-Prüfung: Meldet der Bildschirm HDR und gibt es einen passenden Hardware-Decoder?
 * Nur dann darf ein HDR-Stream gewählt werden; sonst läuft alles wie bisher in SDR.
 */
object HdrSupport {

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    /** HDR-Arten, die der angeschlossene Bildschirm meldet (leer = keine oder unbekannt). */
    fun displayTypes(): Set<Int> {
        val context = appContext ?: return emptySet()
        if (Build.VERSION.SDK_INT < 24) return emptySet()
        return try {
            val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return emptySet()
            val display = manager.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptySet()
            @Suppress("DEPRECATION")
            val capabilities = display.hdrCapabilities ?: return emptySet()
            @Suppress("DEPRECATION")
            capabilities.supportedHdrTypes.toSet()
        } catch (e: Exception) {
            emptySet()
        }
    }

    /** Meldet der Bildschirm überhaupt HDR? */
    fun displayCapable(): Boolean = displayTypes().isNotEmpty()

    /** Können Bildschirm und Hardware-Decoder diesen HDR-Stream? Bei jedem Fehler: nein. */
    fun canPlay(itag: Int, codec: String?, width: Int, height: Int): Boolean = try {
        val effective = HdrLogic.effectiveCodec(itag, codec)
        effective != null &&
            HdrLogic.displayOk(displayTypes(), effective) &&
            DeviceCodecs.supportsHdr(effective, width, height)
    } catch (e: Exception) {
        false
    }
}

/**
 * NewPipeExtractor 0.27.1 kennt die HDR-Formate von YouTube nicht (itag 330 bis 337 und 694 bis 702) und wirft
 * solche Streams beim Lesen weg. Hier werden sie der Formatliste des Extraktors hinzugefügt, damit sie überhaupt
 * ankommen. Geht das schief (z. B. weil der Extraktor anders aufgebaut ist), bleibt alles wie bisher: dann gibt es
 * eben keine HDR-Streams. Ob ein HDR-Stream am Ende gespielt wird, entscheidet [HdrSupport] in Streams.plan.
 */
object HdrItags {

    @Volatile
    private var done = false

    fun register(context: Context) {
        HdrSupport.init(context)
        if (done) return
        done = true
        try {
            val field = ItagItem::class.java.getDeclaredField("ITAG_LIST")
            field.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            val old = field.get(null) as Array<ItagItem>
            val known = old.map { it.id }.toHashSet()
            val extra = ArrayList<ItagItem>()
            // VP9 Profil 2 (HDR), WebM
            val vp9 = listOf(330 to "144p", 331 to "240p", 332 to "360p", 333 to "480p", 334 to "720p", 335 to "1080p", 336 to "1440p", 337 to "2160p")
            for ((id, resolution) in vp9) {
                if (id !in known) extra.add(ItagItem(id, ItagItem.ItagType.VIDEO_ONLY, MediaFormat.WEBM, "$resolution HDR"))
            }
            // AV1 10 Bit (HDR), MP4
            val av1 = listOf(
                694 to "144p", 695 to "240p", 696 to "360p", 697 to "480p", 698 to "720p",
                699 to "1080p", 700 to "1440p", 701 to "2160p", 702 to "4320p",
            )
            for ((id, resolution) in av1) {
                if (id !in known) extra.add(ItagItem(id, ItagItem.ItagType.VIDEO_ONLY, MediaFormat.MPEG_4, "$resolution HDR"))
            }
            if (extra.isEmpty()) return
            field.set(null, old + extra)
        } catch (e: Throwable) {
            // Wie bisher: keine HDR-Streams.
        }
    }
}
