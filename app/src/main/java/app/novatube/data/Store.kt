package app.novatube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lokaler Speicher: Verlauf, Abos, letzte Suchen und Einstellungen.
 * Alles liegt in SharedPreferences, die Listen sind Compose-State und aktualisieren die Oberfläche selbst.
 */
object Store {
    private lateinit var prefs: SharedPreferences

    val history = mutableStateListOf<HistoryEntry>()
    val subs = mutableStateListOf<ChannelItem>()
    val recentSearches = mutableStateListOf<String>()

    private val maxHeightState = mutableIntStateOf(1080)
    private val sponsorState = mutableStateOf(true)
    private val autoplayState = mutableStateOf(true)
    private val subtitlesState = mutableStateOf(false)
    private val subtitleScaleState = mutableIntStateOf(100)
    private val dislikesState = mutableStateOf(true)

    val maxHeight: Int get() = maxHeightState.intValue
    val sponsorBlock: Boolean get() = sponsorState.value
    val autoplay: Boolean get() = autoplayState.value
    val autoSubtitles: Boolean get() = subtitlesState.value

    /** Untertitelgröße in Prozent (100 = normal). */
    val subtitleScale: Int get() = subtitleScaleState.intValue
    val showDislikes: Boolean get() = dislikesState.value

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences("novatube", Context.MODE_PRIVATE)
        maxHeightState.intValue = prefs.getInt("maxHeight", 1080)
        sponsorState.value = prefs.getBoolean("sponsorBlock", true)
        autoplayState.value = prefs.getBoolean("autoplay", true)
        subtitlesState.value = prefs.getBoolean("autoSubtitles", false)
        subtitleScaleState.intValue = prefs.getInt("subtitleScale", 100)
        dislikesState.value = prefs.getBoolean("showDislikes", true)

        history.clear()
        history.addAll(readHistory())
        subs.clear()
        subs.addAll(readSubs())
        recentSearches.clear()
        recentSearches.addAll(readStrings("recentSearches"))
    }

    // ---------- Einstellungen ----------

    fun setMaxHeight(value: Int) {
        maxHeightState.intValue = value
        prefs.edit().putInt("maxHeight", value).apply()
    }

    fun setSponsorBlock(value: Boolean) {
        sponsorState.value = value
        prefs.edit().putBoolean("sponsorBlock", value).apply()
    }

    fun setAutoplay(value: Boolean) {
        autoplayState.value = value
        prefs.edit().putBoolean("autoplay", value).apply()
    }

    fun setAutoSubtitles(value: Boolean) {
        subtitlesState.value = value
        prefs.edit().putBoolean("autoSubtitles", value).apply()
    }

    fun setSubtitleScale(value: Int) {
        subtitleScaleState.intValue = value
        prefs.edit().putInt("subtitleScale", value).apply()
    }

    fun setShowDislikes(value: Boolean) {
        dislikesState.value = value
        prefs.edit().putBoolean("showDislikes", value).apply()
    }

    // ---------- Verlauf ----------

    fun progressFor(videoId: String): HistoryEntry? = history.firstOrNull { it.video.id == videoId }

    fun touchHistory(video: VideoItem, positionMs: Long, durationMs: Long) {
        val index = history.indexOfFirst { it.video.id == video.id }
        if (index >= 0) history.removeAt(index)
        history.add(0, HistoryEntry(video, positionMs, durationMs, System.currentTimeMillis()))
        while (history.size > 120) history.removeAt(history.lastIndex)
        persistHistory()
    }

    fun clearHistory() {
        history.clear()
        persistHistory()
    }

    // ---------- Abos ----------

    fun isSubscribed(channelUrl: String?): Boolean =
        channelUrl != null && subs.any { it.url == channelUrl }

    fun toggleSubscription(channel: ChannelItem) {
        val index = subs.indexOfFirst { it.url == channel.url }
        if (index >= 0) subs.removeAt(index) else subs.add(0, channel)
        persistSubs()
    }

    // ---------- Letzte Suchen ----------

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        recentSearches.remove(q)
        recentSearches.add(0, q)
        while (recentSearches.size > 12) recentSearches.removeAt(recentSearches.lastIndex)
        prefs.edit().putString("recentSearches", JSONArray(recentSearches.toList()).toString()).apply()
    }

    fun clearSearches() {
        recentSearches.clear()
        prefs.edit().remove("recentSearches").apply()
    }

    // ---------- Persistenz ----------

    private fun persistHistory() {
        val arr = JSONArray()
        history.forEach { e ->
            val o = JSONObject()
            o.put("video", videoToJson(e.video))
            o.put("pos", e.positionMs)
            o.put("dur", e.durationMs)
            o.put("ts", e.timestamp)
            arr.put(o)
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun persistSubs() {
        val arr = JSONArray()
        subs.forEach { c ->
            val o = JSONObject()
            o.put("url", c.url)
            o.put("name", c.name)
            o.put("avatar", c.avatar ?: "")
            o.put("subs", c.subscribers)
            o.put("desc", c.description ?: "")
            arr.put(o)
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    private fun readHistory(): List<HistoryEntry> = try {
        val arr = JSONArray(prefs.getString("history", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            HistoryEntry(
                video = jsonToVideo(o.getJSONObject("video")),
                positionMs = o.optLong("pos", 0),
                durationMs = o.optLong("dur", 0),
                timestamp = o.optLong("ts", 0),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun readSubs(): List<ChannelItem> = try {
        val arr = JSONArray(prefs.getString("subs", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ChannelItem(
                url = o.getString("url"),
                name = o.optString("name"),
                avatar = o.optString("avatar").ifBlank { null },
                subscribers = o.optLong("subs", -1),
                description = o.optString("desc").ifBlank { null },
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    private fun readStrings(key: String): List<String> = try {
        val arr = JSONArray(prefs.getString(key, "[]") ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun videoToJson(v: VideoItem): JSONObject {
        val o = JSONObject()
        o.put("url", v.url)
        o.put("id", v.id)
        o.put("title", v.title)
        o.put("channel", v.channel)
        o.put("channelUrl", v.channelUrl ?: "")
        o.put("thumb", v.thumbnail ?: "")
        o.put("dur", v.durationSec)
        o.put("views", v.views)
        o.put("up", v.uploaded ?: "")
        o.put("live", v.isLive)
        o.put("short", v.isShort)
        return o
    }

    private fun jsonToVideo(o: JSONObject): VideoItem = VideoItem(
        url = o.getString("url"),
        id = o.getString("id"),
        title = o.optString("title"),
        channel = o.optString("channel"),
        channelUrl = o.optString("channelUrl").ifBlank { null },
        thumbnail = o.optString("thumb").ifBlank { null },
        durationSec = o.optLong("dur", 0),
        views = o.optLong("views", -1),
        uploaded = o.optString("up").ifBlank { null },
        isLive = o.optBoolean("live", false),
        isShort = o.optBoolean("short", false),
    )
}
