package app.novatube.data

import androidx.compose.runtime.mutableStateListOf

/**
 * Warteschlange „Als Nächstes abspielen“: Videos, die nach dem aktuellen Video vor allem anderen laufen.
 * Bleibt nur im Speicher (sie ist für den Fernsehabend gedacht, nicht zum Aufbewahren – dafür gibt es Playlists).
 */
object PlayQueue {
    val items = mutableStateListOf<VideoItem>()

    fun contains(videoId: String): Boolean = items.any { it.id == videoId }

    /** Direkt als Nächstes (vor allen anderen). */
    fun addNext(video: VideoItem) {
        items.removeAll { it.id == video.id }
        items.add(0, video)
    }

    /** Ans Ende der Schlange. */
    fun addLast(video: VideoItem) {
        if (!contains(video.id)) items.add(video)
    }

    fun remove(videoId: String) {
        items.removeAll { it.id == videoId }
    }

    fun clear() {
        items.clear()
    }
}
