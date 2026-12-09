package app.novatube.remote

import app.novatube.player.PlayerController
import kotlinx.coroutines.flow.MutableSharedFlow

/** Verbindung zwischen dem kleinen Webserver (Handy-Fernbedienung) und der Oberfläche. */
object RemoteBus {

    sealed interface Command {
        data class Open(val videoId: String) : Command
        data class Search(val query: String) : Command
    }

    val commands = MutableSharedFlow<Command>(extraBufferCapacity = 8)

    /** Der gerade aktive Player (nur gesetzt, solange die Wiedergabe-Ansicht offen ist). */
    @Volatile
    var player: PlayerController? = null
}
