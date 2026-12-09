package app.novatube.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * DeArrow (dearrow.ajay.app): Die Community ersetzt reißerische Titel und Vorschaubilder durch
 * sachliche. Nur aktiv, wenn die Einstellung eingeschaltet ist; bei jedem Fehler bleibt das Original.
 */
object DeArrow {

    data class Branding(val title: String?, val thumbnail: String?)

    private val none = Branding(null, null)
    private val cache = ConcurrentHashMap<String, Branding>()
    private val gate = Semaphore(4)

    fun cached(videoId: String): Branding? = cache[videoId]

    suspend fun branding(videoId: String): Branding = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext none
        cache[videoId]?.let { return@withContext it }
        val result = gate.withPermit {
            try {
                val request = Request.Builder()
                    .url("https://sponsor.ajay.app/api/branding?videoID=$videoId")
                    .header("User-Agent", "VexoTube/1.0")
                    .build()
                val text: String? = Net.client.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> response.body?.string()
                        response.code == 404 -> "{}"
                        else -> null
                    }
                }
                if (text == null) null else parse(videoId, text)
            } catch (e: Exception) {
                null
            }
        }
        // Fehler werden nicht gemerkt, damit später ein neuer Versuch möglich ist.
        if (result != null) cache[videoId] = result
        result ?: none
    }

    private fun parse(videoId: String, text: String): Branding {
        val o = JSONObject(text)

        var title: String? = null
        val titles = o.optJSONArray("titles")
        if (titles != null && titles.length() > 0) {
            val first = titles.getJSONObject(0)
            if (!first.optBoolean("original", false) && (first.optInt("votes", 0) >= 0 || first.optBoolean("locked", false))) {
                // Ein „>“ vor einem Wort bedeutet: Schreibweise unverändert lassen. Hier einfach entfernen.
                title = first.optString("title").replace(">", "").trim().ifBlank { null }
            }
        }

        var thumbnail: String? = null
        val thumbs = o.optJSONArray("thumbnails")
        if (thumbs != null && thumbs.length() > 0) {
            val first = thumbs.getJSONObject(0)
            if (!first.optBoolean("original", false) &&
                !first.isNull("timestamp") &&
                (first.optInt("votes", 0) >= 0 || first.optBoolean("locked", false))
            ) {
                val time = first.optDouble("timestamp")
                thumbnail = "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=$videoId&time=$time"
            }
        }
        return Branding(title, thumbnail)
    }
}

/** Titel und Bild eines Videos, ggf. von DeArrow ersetzt. Bis zur Antwort gilt das Original. */
class Shown(val title: String, val thumbnail: String?)

@Composable
fun rememberShown(video: VideoItem): Shown {
    val mode = Store.deArrow
    var branding by remember(video.id, mode) {
        mutableStateOf(if (mode == 0) null else DeArrow.cached(video.id))
    }
    if (mode != 0) {
        LaunchedEffect(video.id, mode) {
            if (branding == null) branding = DeArrow.branding(video.id)
        }
    }
    val b = branding
    return Shown(
        title = if (mode >= 1 && b?.title != null) b.title else video.title,
        thumbnail = if (mode >= 2 && b?.thumbnail != null) b.thumbnail else video.thumbnail,
    )
}
