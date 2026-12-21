package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {

    private fun entry(positionMs: Long, durationMs: Long) = HistoryEntry(
        video = VideoItem(
            url = "https://www.youtube.com/watch?v=abc",
            id = "abc",
            title = "Titel",
            channel = "Kanal",
            channelUrl = null,
            thumbnail = null,
            durationSec = durationMs / 1000L,
            views = 0L,
            uploaded = null,
            isLive = false,
            isShort = false,
        ),
        positionMs = positionMs,
        durationMs = durationMs,
        timestamp = 0L,
    )

    @Test
    fun progress_istAnteilDerGesehenenZeit() {
        assertEquals(0.25f, entry(30_000, 120_000).progress, 0.0001f)
    }

    @Test
    fun progress_ohneLaenge_istNull_undWirdBegrenzt() {
        assertEquals(0f, entry(30_000, 0).progress, 0.0001f)
        assertEquals(1f, entry(200_000, 100_000).progress, 0.0001f)
    }

    @Test
    fun canResume_erstNachFuenfzehnSekunden() {
        assertTrue(entry(20_000, 600_000).canResume)
        assertFalse(entry(10_000, 600_000).canResume)
    }

    @Test
    fun canResume_nichtImAbspann() {
        assertFalse(entry(590_000, 600_000).canResume)
    }

    @Test
    fun canResume_unbekannteLaenge_reichtDieStelle() {
        assertTrue(entry(20_000, 0).canResume)
    }

    @Test
    fun watched_amEndeOderBeiNeunzigProzentPlus() {
        assertTrue(entry(575_000, 600_000).watched)
        assertTrue(entry(556_000, 600_000).watched)
    }

    @Test
    fun watched_mittendrin_nicht() {
        assertFalse(entry(300_000, 600_000).watched)
        assertFalse(entry(540_000, 600_000).watched)
    }

    @Test
    fun watched_ohneLaenge_nie() {
        assertFalse(entry(500_000, 0).watched)
    }
}
