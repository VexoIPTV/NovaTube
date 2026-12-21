package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FmtTest {

    private fun video(
        channel: String = "Kanal",
        views: Long = 1_500L,
        uploaded: String? = "vor 3 Tagen",
        isLive: Boolean = false,
    ) = VideoItem(
        url = "https://www.youtube.com/watch?v=abc",
        id = "abc",
        title = "Titel",
        channel = channel,
        channelUrl = null,
        thumbnail = null,
        durationSec = 100L,
        views = views,
        uploaded = uploaded,
        isLive = isLive,
        isShort = false,
    )

    @Test
    fun duration_ohneStunden() {
        assertEquals("1:35", Fmt.duration(95))
        assertEquals("0:00", Fmt.duration(0))
        assertEquals("59:59", Fmt.duration(3599))
    }

    @Test
    fun duration_mitStunden() {
        assertEquals("1:02:05", Fmt.duration(3725))
        assertEquals("1:00:00", Fmt.duration(3600))
    }

    @Test
    fun duration_negativ_istLeer() {
        assertEquals("", Fmt.duration(-1))
    }

    @Test
    fun clock_rechnetMillisekundenUm_undKappt_negatives() {
        assertEquals("1:01", Fmt.clock(61_000))
        assertEquals("0:00", Fmt.clock(-500))
    }

    @Test
    fun count_kleineZahlen_bleibenUnveraendert() {
        assertEquals("0", Fmt.count(0))
        assertEquals("999", Fmt.count(999))
    }

    @Test
    fun count_tausender() {
        assertEquals("1 Tsd.", Fmt.count(1_000))
        assertEquals("1,5 Tsd.", Fmt.count(1_500))
        assertEquals("10 Tsd.", Fmt.count(10_000))
        assertEquals("12 Tsd.", Fmt.count(12_400))
    }

    @Test
    fun count_millionenUndMilliarden() {
        assertEquals("1,3 Mio.", Fmt.count(1_250_000))
        assertEquals("2 Mio.", Fmt.count(2_000_000))
        assertEquals("3,4 Mrd.", Fmt.count(3_400_000_000L))
    }

    @Test
    fun viewsUndSubscribers_negativ_istNull() {
        assertNull(Fmt.views(-1))
        assertNull(Fmt.subscribers(-1))
    }

    @Test
    fun viewsUndSubscribers_haengenDasWortAn() {
        assertEquals("5 Aufrufe", Fmt.views(5))
        assertEquals("1,5 Tsd. Aufrufe", Fmt.views(1_500))
        assertEquals("2 Mio. Abonnenten", Fmt.subscribers(2_000_000))
    }

    @Test
    fun videoMeta_normalesVideo() {
        assertEquals("Kanal • 1,5 Tsd. Aufrufe • vor 3 Tagen", Fmt.videoMeta(video()))
    }

    @Test
    fun videoMeta_live_zeigtLiveStattAufrufe() {
        assertEquals("Kanal • Live", Fmt.videoMeta(video(isLive = true)))
    }

    @Test
    fun videoMeta_ohneKanalUndDatum_laesstLueckenWeg() {
        assertEquals("0 Aufrufe", Fmt.videoMeta(video(channel = "", views = 0L, uploaded = " ")))
    }
}
