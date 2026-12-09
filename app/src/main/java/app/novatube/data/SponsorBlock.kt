package app.novatube.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray

/** Holt die Community-Markierungen (Sponsor, Intro, Outro ...) von sponsor.ajay.app. */
object SponsorBlock {

    data class Segment(val startMs: Long, val endMs: Long, val category: String)

    /** Alle Kategorien, die VexoTube kennt, in der Reihenfolge der Einstellungen. */
    val allCategories = listOf("sponsor", "selfpromo", "interaction", "intro", "outro", "preview", "music_offtopic")

    fun label(category: String): String = when (category) {
        "sponsor" -> "Sponsorenblock"
        "selfpromo" -> "Eigenwerbung"
        "interaction" -> "Abo-Erinnerung"
        "intro" -> "Intro"
        "outro" -> "Abspann"
        "preview" -> "Vorschau"
        "music_offtopic" -> "Nicht-Musik-Teil"
        else -> "Abschnitt"
    }

    suspend fun segments(videoId: String): List<Segment> = withContext(Dispatchers.IO) {
        val categories = allCategories.filter { it in Store.sponsorCategories() }
        if (categories.isEmpty()) return@withContext emptyList<Segment>()
        try {
            val url = "https://sponsor.ajay.app/api/skipSegments".toHttpUrl().newBuilder()
                .addQueryParameter("videoID", videoId)
                .addQueryParameter("categories", JSONArray(categories).toString())
                .addQueryParameter("actionTypes", "[\"skip\"]")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "VexoTube/1.0")
                .build()
            val text: String? = Net.client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
            if (text.isNullOrBlank()) {
                emptyList<Segment>()
            } else {
                val arr = JSONArray(text)
                val out = ArrayList<Segment>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val range = o.getJSONArray("segment")
                    val start = (range.getDouble(0) * 1000.0).toLong()
                    val end = (range.getDouble(1) * 1000.0).toLong()
                    if (end - start >= 500) {
                        out.add(Segment(start, end, o.optString("category", "sponsor")))
                    }
                }
                out.sortedBy { it.startMs }
            }
        } catch (e: Exception) {
            emptyList<Segment>()
        }
    }
}
