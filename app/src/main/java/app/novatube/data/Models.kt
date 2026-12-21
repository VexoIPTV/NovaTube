package app.novatube.data

import org.schabi.newpipe.extractor.Page

/** Gemeinsame Basis für Suchtreffer (Videos und Kanäle). */
sealed interface Entry

data class VideoItem(
    val url: String,
    val id: String,
    val title: String,
    val channel: String,
    val channelUrl: String?,
    val thumbnail: String?,
    val durationSec: Long,
    val views: Long,
    val uploaded: String?,
    val isLive: Boolean,
    val isShort: Boolean,
    /** Kanalbild, wenn die Quelle es mitliefert (Suche und Empfehlungen ja, RSS nein). */
    val channelAvatar: String? = null,
) : Entry

data class ChannelItem(
    val url: String,
    val name: String,
    val avatar: String?,
    val subscribers: Long,
    val description: String?,
) : Entry

/** Eine YouTube-Playlist in Suchergebnissen oder auf Kanälen. */
data class PlaylistItem(
    val url: String,
    val name: String,
    val thumbnail: String?,
    val uploader: String?,
    val count: Long,
) : Entry

/** Eine selbst angelegte Playlist (auch „Später ansehen“). */
data class LocalPlaylist(val id: String, val name: String, val videos: List<VideoItem>)

/** Ein Reiter auf einer Kanalseite. */
data class ChannelTab(val label: String, val handler: org.schabi.newpipe.extractor.linkhandler.ListLinkHandler, val key: String)

/** Eine Seite von Ergebnissen plus Verweis auf die nächste Seite (falls vorhanden). */
data class Paged<T>(val items: List<T>, val next: Page?)

data class HistoryEntry(
    val video: VideoItem,
    val positionMs: Long,
    val durationMs: Long,
    val timestamp: Long,
) {
    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val canResume: Boolean
        get() = positionMs > 15_000 && (durationMs <= 0 || positionMs < durationMs - 30_000)

    /** Bis auf den Abspann gesehen (oder von Hand als gesehen markiert). */
    val watched: Boolean
        get() = durationMs > 0 && (positionMs >= durationMs - 30_000 || progress >= 0.92f)
}

/** Ein Kommentar unter einem Video. */
data class CommentItem(
    val id: String,
    val author: String,
    val avatar: String?,
    val text: String,
    val likes: String,
    val date: String,
    val replies: Int,
    val pinned: Boolean,
    val byOwner: Boolean,
    val hearted: Boolean,
)

/** Eine Seite Kommentare plus Verweis auf die nächste. */
data class CommentPage(val items: List<CommentItem>, val next: Page?, val disabled: Boolean, val total: Int)
