package app.novatube.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * „Playlist wiederholen“ gilt nur für die laufende Playlist und wird nicht gespeichert. Der Zustand liegt
 * außerhalb des Players, weil für jedes Video ein neuer Player entsteht.
 */
object PlaylistRepeat {
    var key by mutableStateOf<String?>(null)
        private set

    fun isActive(playlistKey: String?): Boolean = playlistKey != null && key == playlistKey

    fun set(playlistKey: String?) {
        key = playlistKey
    }

    fun clear() {
        key = null
    }
}
