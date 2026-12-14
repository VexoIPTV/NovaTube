package app.novatube.data

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Liest die öffentlichen Kanal-Feeds von YouTube (…/feeds/videos.xml?channel_id=…). Die sind winzig, schnell und
 * brauchen keine Anmeldung. Sie liefern keine Videolänge; Shorts erkennt man an ihrer Adresse.
 */
object Rss {

    class Entry(val video: VideoItem, val publishedMs: Long)

    private val entryRx = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
    private val idRx = Regex("/channel/(UC[A-Za-z0-9_-]{22})")

    fun channelId(url: String): String? = idRx.find(url)?.groupValues?.get(1)

    fun feedUrl(channelId: String): String = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId"

    private fun tag(block: String, name: String): String? =
        Regex("<" + Regex.escape(name) + "(?:\\s[^>]*)?>([^<]*)</" + Regex.escape(name) + ">").find(block)?.groupValues?.get(1)

    private fun attr(block: String, tagName: String, attrName: String): String? =
        Regex("<" + Regex.escape(tagName) + "\\s[^>]*?" + Regex.escape(attrName) + "=\"([^\"]*)\"").find(block)?.groupValues?.get(1)

    fun unescape(s: String): String {
        var out = s
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&apos;", "'").replace("&#39;", "'")
        out = Regex("&#(\\d+);").replace(out) { m -> m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value }
        return out.replace("&amp;", "&")
    }

    /** ISO-Zeit wie 2026-12-07T21:20:28+00:00 (YouTube liefert immer UTC) in Millisekunden. */
    fun parseTime(text: String?): Long {
        if (text == null || text.length < 19) return 0L
        return try {
            val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
            f.timeZone = TimeZone.getTimeZone("UTC")
            f.parse(text.substring(0, 19))?.time ?: 0L
        } catch (e: Exception) {
            0L
        }
    }

    fun parse(xml: String, channelUrl: String): List<Entry> {
        val out = ArrayList<Entry>()
        for (m in entryRx.findAll(xml)) {
            val block = m.groupValues[1]
            val id = tag(block, "yt:videoId") ?: continue
            val title = unescape(tag(block, "title") ?: "")
            val author = unescape(tag(block, "name") ?: "")
            val href = attr(block, "link", "href") ?: ""
            val published = parseTime(tag(block, "published"))
            val views = attr(block, "media:statistics", "views")?.toLongOrNull() ?: -1L
            val thumb = attr(block, "media:thumbnail", "url") ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            val short = href.contains("/shorts/")
            val url = if (short) "https://www.youtube.com/shorts/$id" else "https://www.youtube.com/watch?v=$id"
            out.add(
                Entry(
                    VideoItem(
                        url = url,
                        id = id,
                        title = title,
                        channel = author,
                        channelUrl = channelUrl,
                        thumbnail = thumb,
                        durationSec = 0L,
                        views = views,
                        uploaded = ago(published, System.currentTimeMillis()),
                        isLive = false,
                        isShort = short,
                    ),
                    published,
                ),
            )
        }
        return out
    }

    /** „vor 3 Tagen“ usw. */
    fun ago(publishedMs: Long, nowMs: Long): String? {
        if (publishedMs <= 0L) return null
        val s = ((nowMs - publishedMs) / 1000).coerceAtLeast(0)
        val minutes = s / 60
        val hours = minutes / 60
        val days = hours / 24
        return when {
            minutes < 1 -> "gerade eben"
            minutes < 60 -> "vor $minutes Min."
            hours < 24 -> "vor $hours Std."
            days == 1L -> "vor 1 Tag"
            days < 7 -> "vor $days Tagen"
            days < 14 -> "vor 1 Woche"
            days < 30 -> "vor ${days / 7} Wochen"
            days < 60 -> "vor 1 Monat"
            days < 365 -> "vor ${days / 30} Monaten"
            days < 730 -> "vor 1 Jahr"
            else -> "vor ${days / 365} Jahren"
        }
    }
}
