package app.novatube.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Nach einem Import kennen wir von den Kanälen oft nur die ID. Name und Bild werden hier im Hintergrund
 * nachgeladen, ein paar Kanäle gleichzeitig; schlägt einer fehl, bleibt er einfach so, wie er ist.
 */
object SubsEnrich {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(3)

    @Volatile
    var running = 0
        private set

    fun start(channels: List<ChannelItem>) {
        val todo = channels.filter { it.avatar == null || it.name == "Neuer Kanal" || it.name.isBlank() }
        if (todo.isEmpty()) return
        running += todo.size
        for (channel in todo) {
            scope.launch {
                try {
                    gate.withPermit {
                        val full = try {
                            YouTubeRepo.channelLite(channel.url)
                        } catch (e: Exception) {
                            null
                        }
                        if (full != null && full.name.isNotBlank()) {
                            withContext(Dispatchers.Main) { Store.updateSubscription(full) }
                        }
                    }
                } finally {
                    running -= 1
                }
            }
        }
    }
}
