package app.novatube.player

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import java.util.Locale

/**
 * Prüft, welche Videoformate das Gerät in der nötigen Größe abspielen kann.
 * Damit werden z. B. 4K-Streams nicht angeboten, die der Fernseher gar nicht decodieren kann.
 */
object DeviceCodecs {

    internal val decoders: List<MediaCodecInfo> by lazy {
        try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { !it.isEncoder }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun mimeOf(codec: String?): String? {
        val c = codec?.lowercase(Locale.ROOT) ?: return null
        return when {
            c.startsWith("avc1") -> "video/avc"
            c.startsWith("vp9") || c.startsWith("vp09") -> "video/x-vnd.on2.vp9"
            c.startsWith("av01") || c.startsWith("av1") -> "video/av01"
            else -> null
        }
    }

    internal fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            val n = info.name.lowercase(Locale.ROOT)
            !n.startsWith("omx.google.") && !n.startsWith("c2.android.")
        }

    /**
     * Kann das Gerät dieses Format in dieser Größe flüssig abspielen?
     * H.264 darf auch per Software laufen; VP9 und AV1 nur mit Hardware-Decoder.
     */
    fun supports(codec: String?, width: Int, height: Int): Boolean {
        val mime = mimeOf(codec) ?: return true
        val needHardware = mime != "video/avc"
        val candidates = decoders.filter { info ->
            info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                (!needHardware || isHardware(info))
        }
        if (candidates.isEmpty()) return false
        if (width <= 0 || height <= 0) return true
        return candidates.any { info ->
            try {
                val video = info.getCapabilitiesForType(mime).videoCapabilities
                video == null || video.isSizeSupported(width, height) || video.isSizeSupported(height, width)
            } catch (e: Exception) {
                true
            }
        }
    }

    /**
     * Kann das Gerät dieses HDR-Format (VP9 Profil 2 oder AV1 10 Bit) mit einem Hardware-Decoder abspielen?
     * Im Zweifel (kein Profil gemeldet, Fehler) lautet die Antwort „nein“, dann bleibt es bei SDR.
     */
    fun supportsHdr(codec: String?, width: Int, height: Int): Boolean {
        val mime = mimeOf(codec) ?: return false
        val wanted = HdrLogic.decoderProfiles(codec)
        if (wanted.isEmpty()) return false
        return decoders.any { info ->
            if (!info.supportedTypes.any { it.equals(mime, ignoreCase = true) } || !isHardware(info)) {
                false
            } else {
                try {
                    val caps = info.getCapabilitiesForType(mime)
                    val profileOk = caps.profileLevels.any { it.profile in wanted }
                    val video = caps.videoCapabilities
                    val sizeOk = width <= 0 || height <= 0 || video == null ||
                        video.isSizeSupported(width, height) || video.isSizeSupported(height, width)
                    profileOk && sizeOk
                } catch (e: Exception) {
                    false
                }
            }
        }
    }
}
