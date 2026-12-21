package app.novatube.data

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException

/**
 * Zählt Videos der Abos, die seit dem letzten Besuch der Abo-Seite erschienen sind.
 * Das ist nur ein Hinweis (Startseite und Seitenleiste), es gibt keine Benachrichtigung außerhalb der App.
 */
object NewSubs {
    var count by mutableIntStateOf(0)
        private set

    private var lastCheck = 0L
    private var lastUrls: List<String> = emptyList()

    /** Fragt die Abo-Feeds ab (höchstens alle 20 Minuten, außer bei geänderten Abos). */
    suspend fun check() {
        val channels = Store.subs.toList()
        if (channels.isEmpty()) {
            count = 0
            return
        }
        // Ohne früheren Besuch der Abo-Seite gibt es keinen Bezugspunkt, dann nichts behaupten.
        val seen = Store.subsSeen
        if (seen <= 0L) {
            count = 0
            return
        }
        val urls = channels.map { it.url }
        val now = SystemClock.elapsedRealtime()
        if (urls == lastUrls && lastCheck != 0L && now - lastCheck < 20 * 60_000L) return
        val list = try {
            YouTubeRepo.subscriptionFeed(channels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        lastUrls = urls
        lastCheck = now
        count = list.count { (YouTubeRepo.publishedAt(it.id) ?: 0L) > seen }
    }

    /** Nach einem Besuch der Abo-Seite gilt alles als gesehen. */
    fun clear() {
        count = 0
    }
}
