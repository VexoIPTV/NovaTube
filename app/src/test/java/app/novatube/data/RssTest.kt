package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RssTest {

    private val id = "UC" + "x".repeat(22)

    @Test
    fun channelId_ausKanaladresse() {
        assertEquals(id, Rss.channelId("https://www.youtube.com/channel/$id"))
        assertEquals(id, Rss.channelId("https://www.youtube.com/channel/$id/videos"))
    }

    @Test
    fun channelId_ohneIdInDerAdresse_istNull() {
        assertNull(Rss.channelId("https://www.youtube.com/@name"))
        assertNull(Rss.channelId("https://www.youtube.com/channel/UCkurz"))
    }

    @Test
    fun feedUrl_nenntDieKanalId() {
        assertEquals("https://www.youtube.com/feeds/videos.xml?channel_id=$id", Rss.feedUrl(id))
    }

    @Test
    fun unescape_ersetztHtmlZeichen() {
        assertEquals(
            "Tom & Jerry <3 \"hi\" 'x' A",
            Rss.unescape("Tom &amp; Jerry &lt;3 &quot;hi&quot; &#39;x&#39; &#65;"),
        )
    }

    @Test
    fun unescape_ampersandZuletzt_keineDoppelteUmwandlung() {
        assertEquals("&lt;", Rss.unescape("&amp;lt;"))
    }

    @Test
    fun parseTime_liestUtcZeit() {
        assertEquals(86_400_000L, Rss.parseTime("1970-01-02T00:00:00+00:00"))
        val diff = Rss.parseTime("2026-12-07T21:20:28+00:00") - Rss.parseTime("2026-12-07T21:20:00+00:00")
        assertEquals(28_000L, diff)
    }

    @Test
    fun parseTime_ungueltig_istNull() {
        assertEquals(0L, Rss.parseTime(null))
        assertEquals(0L, Rss.parseTime("kurz"))
        assertEquals(0L, Rss.parseTime("keine Zeitangabe hier"))
    }

    private val now = 100_000_000_000_000L
    private fun ago(msBefore: Long) = Rss.ago(now - msBefore, now)
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Test
    fun ago_ohneZeit_istNull() {
        assertNull(Rss.ago(0L, now))
        assertNull(Rss.ago(-5L, now))
    }

    @Test
    fun ago_kurzeZeiten() {
        assertEquals("gerade eben", ago(30_000L))
        assertEquals("vor 5 Min.", ago(5 * minute))
        assertEquals("vor 3 Std.", ago(3 * hour))
    }

    @Test
    fun ago_tageUndWochen() {
        assertEquals("vor 1 Tag", ago(day))
        assertEquals("vor 3 Tagen", ago(3 * day))
        assertEquals("vor 1 Woche", ago(10 * day))
        assertEquals("vor 3 Wochen", ago(21 * day))
    }

    @Test
    fun ago_monateUndJahre() {
        assertEquals("vor 1 Monat", ago(45 * day))
        assertEquals("vor 3 Monaten", ago(90 * day))
        assertEquals("vor 1 Jahr", ago(400 * day))
        assertEquals("vor 2 Jahren", ago(800 * day))
    }

    @Test
    fun ago_zukunft_giltAlsGerade() {
        assertEquals("gerade eben", Rss.ago(now + hour, now))
    }

    @Test
    fun parse_liestVideosShortsUndUeberspringtEintraegeOhneId() {
        val xml = """
            <feed>
            <entry>
              <yt:videoId>abc123</yt:videoId>
              <title>Hallo &amp; Welt</title>
              <link rel="alternate" href="https://www.youtube.com/watch?v=abc123"/>
              <author><name>Kanal X</name></author>
              <published>2026-12-07T21:20:28+00:00</published>
              <media:group>
                <media:thumbnail url="https://i.ytimg.com/vi/abc123/hqdefault.jpg" width="480" height="360"/>
                <media:community><media:statistics views="1234"/></media:community>
              </media:group>
            </entry>
            <entry>
              <yt:videoId>sh0rt1</yt:videoId>
              <title>Kurz</title>
              <link rel="alternate" href="https://www.youtube.com/shorts/sh0rt1"/>
              <author><name>Kanal X</name></author>
              <published>2026-12-07T21:20:28+00:00</published>
            </entry>
            <entry><title>Ohne ID</title></entry>
            </feed>
        """.trimIndent()
        val entries = Rss.parse(xml, "https://www.youtube.com/channel/$id")
        assertEquals(2, entries.size)

        val video = entries[0].video
        assertEquals("abc123", video.id)
        assertEquals("Hallo & Welt", video.title)
        assertEquals("Kanal X", video.channel)
        assertEquals("https://www.youtube.com/watch?v=abc123", video.url)
        assertEquals("https://i.ytimg.com/vi/abc123/hqdefault.jpg", video.thumbnail)
        assertEquals(1234L, video.views)
        assertEquals("https://www.youtube.com/channel/$id", video.channelUrl)
        assertFalse(video.isShort)
        assertEquals(Rss.parseTime("2026-12-07T21:20:28+00:00"), entries[0].publishedMs)
        assertNotNull(video.uploaded)

        val short = entries[1].video
        assertTrue(short.isShort)
        assertEquals("https://www.youtube.com/shorts/sh0rt1", short.url)
        assertEquals(-1L, short.views)
        assertEquals("https://i.ytimg.com/vi/sh0rt1/hqdefault.jpg", short.thumbnail)
    }

    @Test
    fun parse_leererText_ergibtLeereListe() {
        assertTrue(Rss.parse("", "https://www.youtube.com/channel/$id").isEmpty())
    }
}
