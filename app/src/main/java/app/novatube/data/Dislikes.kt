package app.novatube.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/** Holt Gefällt-mir- und Gefällt-nicht-Zahlen von returnyoutubedislikeapi.com (YouTube zeigt sie nicht mehr). */
object Dislikes {

    data class Votes(val likes: Long, val dislikes: Long, val rating: Double)

    suspend fun votes(videoId: String): Votes? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        try {
            val request = Request.Builder()
                .url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId")
                .header("User-Agent", "NovaTube/1.0")
                .build()
            val text: String? = Net.client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
            if (text.isNullOrBlank()) {
                null
            } else {
                val o = JSONObject(text)
                Votes(
                    likes = o.optLong("likes", -1L),
                    dislikes = o.optLong("dislikes", -1L),
                    rating = o.optDouble("rating", 0.0),
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}
