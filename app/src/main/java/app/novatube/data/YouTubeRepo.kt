package app.novatube.data

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import androidx.core.text.HtmlCompat
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.stream.Description
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

enum class SearchKind(val filter: String, val label: String) {
    VIDEOS("videos", "Videos"),
    CHANNELS("channels", "Kanäle"),
    PLAYLISTS("playlists", "Playlists"),
}

data class ChannelPage(
    val channel: ChannelItem,
    val banner: String?,
    val tabs: List<ChannelTab>,
    val entries: List<Entry>,
    val next: Page?,
)

data class PlaylistPage(
    val name: String,
    val uploader: String?,
    val videos: List<VideoItem>,
    val next: Page?,
)

/**
 * Alle Abfragen an YouTube (über NewPipeExtractor). Die Aufrufe blockieren und laufen deshalb im IO-Thread.
 */
object YouTubeRepo {

    private val service get() = ServiceList.YouTube

    // ---------- Umwandlung ----------

    fun videoIdOf(url: String): String {
        val v = Uri.parse(url).getQueryParameter("v")
        if (!v.isNullOrBlank()) return v
        return url.substringAfterLast('/').substringBefore('?')
    }

    /** Wählt aus einer Bilderliste das kleinste Bild, das mindestens [minWidth] breit ist. */
    private fun List<Image>.pick(minWidth: Int): String? {
        if (isEmpty()) return null
        val known = filter { it.width > 0 }
        if (known.isEmpty()) {
            return (maxByOrNull { it.height } ?: last()).url
        }
        val enough = known.filter { it.width >= minWidth }.minByOrNull { it.width }
        return (enough ?: known.maxByOrNull { it.width })?.url
    }

    /** Kanalbilder, die beim Laden von Listen aufgefallen sind; füllt Karten, deren Quelle keins liefert. */
    val avatarCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    private fun StreamInfoItem.toVideo(): VideoItem {
        val avatar = uploaderAvatars.pick(64)
        val channel = uploaderUrl
        if (avatar != null && channel != null) avatarCache[channel] = avatar
        return toVideo(avatar)
    }

    private fun StreamInfoItem.toVideo(avatar: String?): VideoItem = VideoItem(
        url = url,
        id = videoIdOf(url),
        title = name ?: "",
        channel = uploaderName ?: "",
        channelUrl = uploaderUrl,
        thumbnail = thumbnails.pick(480),
        durationSec = duration,
        views = viewCount,
        uploaded = textualUploadDate,
        isLive = streamType == StreamType.LIVE_STREAM,
        isShort = isShortFormContent,
        channelAvatar = avatar,
    )

    private fun ChannelInfoItem.toChannel(): ChannelItem = ChannelItem(
        url = url,
        name = name ?: "",
        avatar = thumbnails.pick(160),
        subscribers = subscriberCount,
        description = description,
    )

    private fun PlaylistInfoItem.toPlaylist(): PlaylistItem = PlaylistItem(
        url = url,
        name = name ?: "",
        thumbnail = thumbnails.pick(480),
        uploader = uploaderName,
        count = streamCount,
    )

    /** [ownChannel]: Videos auf der Seite des Kanals selbst; dort zählt „ausgeblendet“ nicht, sonst wäre die Seite leer. */
    private fun shown(video: VideoItem, ownChannel: Boolean = false): Boolean =
        !(Store.hideShorts && video.isShort) && (ownChannel || !Store.isHidden(video.channelUrl))

    private fun toEntry(item: InfoItem): Entry? = when (item) {
        is StreamInfoItem -> item.toVideo().takeIf { shown(it) }
        is ChannelInfoItem -> item.toChannel()
        is PlaylistInfoItem -> item.toPlaylist()
        else -> null
    }

    private fun mapItems(items: List<InfoItem>): List<Entry> = items.mapNotNull { toEntry(it) }

    private fun nextOf(has: Boolean, page: Page?): Page? = if (has) page else null

    /**
     * Wie `withContext(Dispatchers.IO)`, wiederholt aber bei einem kurzen Verbindungsaussetzer einmal (mit
     * frischen Verbindungen), statt gleich einen Fehler zu zeigen.
     */
    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!ErrorKinds.isTransient(e)) throw e
            Net.resetConnections()
            delay(700L)
            block()
        }
    }

    // ---------- Suche ----------

    suspend fun search(query: String, kind: SearchKind): Paged<Entry> = io {
        val handler = service.searchQHFactory.fromQuery(query, listOf(kind.filter), "")
        val info = SearchInfo.getInfo(service, handler)
        Paged(mapItems(info.relatedItems), nextOf(info.hasNextPage(), info.nextPage))
    }

    suspend fun searchMore(query: String, kind: SearchKind, page: Page): Paged<Entry> =
        io {
            val handler = service.searchQHFactory.fromQuery(query, listOf(kind.filter), "")
            val result = SearchInfo.getMoreItems(service, handler, page)
            Paged(mapItems(result.items), nextOf(result.hasNextPage(), result.nextPage))
        }

    suspend fun searchVideos(query: String): List<VideoItem> =
        search(query, SearchKind.VIDEOS).items.filterIsInstance<VideoItem>()

    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        try {
            service.suggestionExtractor.suggestionList(query).take(8)
        } catch (e: Exception) {
            emptyList<String>()
        }
    }

    // ---------- Startseite (Kioske) ----------

    suspend fun kiosk(kioskId: String): List<VideoItem> = io {
        val extractor = service.kioskList.getExtractorById(kioskId, null)
        extractor.fetchPage()
        extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .map { it.toVideo() }
    }

    // ---------- Video ----------

    // Videoinfos werden kurz zwischengespeichert. Wer ein Video fokussiert, löst das Laden schon
    // vorab aus (prefetch); öffnet er es dann, ist die Antwort meist schon da.
    private class CachedInfo(val deferred: Deferred<StreamInfo>, val createdAt: Long)

    // Das Laden der Videoinfos rechnet viel (großes JSON, Entschlüsselung) und läuft mit etwas niedrigerer Priorität als
    // die Oberfläche. Sonst bremst das Vorladen im Hintergrund das Scrollen auf schwachen Boxen.
    private val infoDispatcher = Executors.newFixedThreadPool(3, ThreadFactory { task ->
        Thread(
            Runnable {
                try {
                    android.os.Process.setThreadPriority(5)
                } catch (e: Exception) {
                    // ohne Prioritätswechsel läuft es eben mit normaler Priorität
                }
                task.run()
            },
            "vexotube-info",
        ).apply { isDaemon = true }
    }).asCoroutineDispatcher()

    private val infoScope = CoroutineScope(SupervisorJob() + infoDispatcher)
    private val infoCache = LinkedHashMap<String, CachedInfo>()
    private const val INFO_TTL_MS = 15 * 60 * 1000L
    private const val INFO_MAX = 16

    private val block = BlockTracker()
    private val prefetchGate = PrefetchGate()
    private val switchLock = Mutex()

    /**
     * Holt die Videoinfos. Bei kurzen Verbindungsaussetzern gibt es einen zweiten Versuch. Bei der YouTube-Sperre
     * („kein Bot“) probiert die App im Automatik-Modus einmal die andere Adressart (IPv6): Viele Anschlüsse teilen sich
     * eine IPv4-Adresse mit Nachbarn, und dann trifft die Sperre alle, während die eigene IPv6-Adresse frei ist.
     */
    private suspend fun fetchInfo(url: String): StreamInfo {
        val startedV6 = Net.ipv6First()
        try {
            val info = infoOnce(url)
            block.noteSuccess()
            return info
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (ErrorKinds.classify(e) != ErrorKinds.Kind.Blocked) throw e
            block.noteBlocked(System.currentTimeMillis())
            // Mehrere Abrufe können gleichzeitig scheitern: nur der erste stellt um, die anderen probieren es
            // einfach mit der neuen Einstellung noch einmal.
            val mayRetry = switchLock.withLock {
                if (Net.ipv6First() != startedV6) true else Net.switchAutoIpv6(!startedV6)
            }
            if (!mayRetry) throw e
            // Gespeicherte Infos hängen an der alten Adresse und taugen nicht mehr (außer dem laufenden Abruf selbst).
            val key = videoIdOf(url)
            synchronized(infoCache) { infoCache.keys.retainAll { it == key } }
            val family = if (startedV6) "IPv4" else "IPv6"
            CrashLog.note("YouTube-Sperre", "Zweiter Versuch über $family")
            try {
                val info = infoOnce(url)
                block.noteSuccess()
                CrashLog.note("YouTube-Sperre umgangen", "Läuft jetzt über $family")
                return info
            } catch (e2: CancellationException) {
                throw e2
            } catch (e2: Exception) {
                // Auch die andere Adressart hilft nicht: zurückstellen, damit nichts halb umgestellt bleibt.
                switchLock.withLock { if (Net.ipv6First() != startedV6) Net.switchAutoIpv6(startedV6) }
                throw e2
            }
        }
    }

    private suspend fun infoOnce(url: String): StreamInfo =
        try {
            StreamInfo.getInfo(service, url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!ErrorKinds.isTransient(e)) throw e
            Net.resetConnections()
            delay(700L)
            StreamInfo.getInfo(service, url)
        }

    private fun infoFor(url: String, fresh: Boolean): Deferred<StreamInfo> {
        val key = videoIdOf(url)
        val now = System.currentTimeMillis()
        synchronized(infoCache) {
            val hit = infoCache[key]
            if (!fresh && hit != null && now - hit.createdAt < INFO_TTL_MS && !hit.deferred.isCancelled) {
                return hit.deferred
            }
            val job = infoScope.async { fetchInfo(url) }
            job.invokeOnCompletion { error ->
                if (error != null) {
                    synchronized(infoCache) {
                        if (infoCache[key]?.deferred === job) infoCache.remove(key)
                    }
                }
            }
            infoCache.remove(key)
            infoCache[key] = CachedInfo(job, now)
            while (infoCache.size > INFO_MAX) {
                val oldest = infoCache.keys.first()
                infoCache.remove(oldest)
            }
            return job
        }
    }

    suspend fun streamInfo(url: String, fresh: Boolean = false): StreamInfo =
        infoFor(url, fresh).await()

    /**
     * Lädt die Videoinfos schon im Hintergrund vor (Fehler werden ignoriert). Es läuft immer nur ein Vorladen zugleich,
     * und bei einer YouTube-Sperre gar keins: Wer schnell durch die Karten läuft, soll YouTube nicht mit Anfragen für
     * Videos überschütten, die er nie öffnet. Das macht eine Adresse sonst schneller auffällig.
     */
    fun prefetch(url: String) {
        if (url.isBlank()) return
        val key = videoIdOf(url)
        val now = System.currentTimeMillis()
        synchronized(infoCache) {
            val hit = infoCache[key]
            if (hit != null && now - hit.createdAt < INFO_TTL_MS && !hit.deferred.isCancelled) return
        }
        if (!prefetchGate.tryStart(block.isBlocked(now))) return
        infoFor(url, false).invokeOnCompletion { prefetchGate.finish() }
    }

    /** Ist YouTube gerade dabei, diese Verbindung zu sperren? (Für Hinweise in der Oberfläche.) */
    fun blocked(): Boolean = block.isBlocked(System.currentTimeMillis())

    /** Baut aus den Videoinfos einen Eintrag (z. B. für Videos, die per Handy-Link geöffnet werden). */
    fun videoFromInfo(info: StreamInfo): VideoItem {
        val url = info.url ?: ""
        return VideoItem(
            url = url,
            id = videoIdOf(url),
            title = info.name ?: "",
            channel = info.uploaderName ?: "",
            channelUrl = info.uploaderUrl,
            thumbnail = info.thumbnails.pick(480),
            durationSec = info.duration,
            views = info.viewCount,
            uploaded = null,
            isLive = info.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM,
            isShort = false,
        )
    }

    /** Verwirft alle gespeicherten Infos (z. B. nach dem Wechsel der Adressart, denn Stream-Adressen hängen an der IP). */
    fun forgetAll() {
        synchronized(infoCache) { infoCache.clear() }
    }

    /** Verwirft gespeicherte Infos, z. B. wenn die Stream-Adressen nicht mehr gehen. */
    fun forget(url: String) {
        synchronized(infoCache) { infoCache.remove(videoIdOf(url)) }
    }

    fun related(info: StreamInfo): List<VideoItem> =
        info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .map { it.toVideo() }
            .filter { shown(it) }

    // ---------- Kanal ----------

    private val tabLabels = linkedMapOf(
        "videos" to "Videos",
        "livestreams" to "Live",
        "playlists" to "Playlists",
        "shorts" to "Shorts",
    )

    private fun tabsOf(info: ChannelInfo): List<ChannelTab> {
        val out = ArrayList<ChannelTab>()
        for ((key, label) in tabLabels) {
            if (key == "shorts" && Store.hideShorts) continue
            val handler = info.tabs.firstOrNull { it.contentFilters.contains(key) } ?: continue
            out.add(ChannelTab(label, handler, key))
        }
        if (out.isEmpty()) {
            info.tabs.firstOrNull()?.let { out.add(ChannelTab("Videos", it, "videos")) }
        }
        return out
    }

    private fun entriesOf(items: List<InfoItem>): List<Entry> = items.mapNotNull { item ->
        when (item) {
            is StreamInfoItem -> item.toVideo().takeIf { shown(it, ownChannel = true) }
            is PlaylistInfoItem -> item.toPlaylist()
            else -> null
        }
    }

    suspend fun channel(url: String): ChannelPage = io {
        val info = ChannelInfo.getInfo(service, url)
        val tabs = tabsOf(info)

        var entries: List<Entry> = emptyList()
        var next: Page? = null
        val first = tabs.firstOrNull()
        if (first != null) {
            val tabInfo = ChannelTabInfo.getInfo(service, first.handler)
            entries = entriesOf(tabInfo.relatedItems)
            next = nextOf(tabInfo.hasNextPage(), tabInfo.nextPage)
        }

        ChannelPage(
            channel = ChannelItem(
                url = info.url,
                name = info.name ?: "",
                avatar = info.avatars.pick(240),
                subscribers = info.subscriberCount,
                description = info.description,
            ),
            banner = info.banners.pick(1000),
            tabs = tabs,
            entries = entries,
            next = next,
        )
    }

    suspend fun channelTab(tab: ChannelTab): Paged<Entry> = io {
        val tabInfo = ChannelTabInfo.getInfo(service, tab.handler)
        Paged(entriesOf(tabInfo.relatedItems), nextOf(tabInfo.hasNextPage(), tabInfo.nextPage))
    }

    suspend fun channelMore(tab: ChannelTab, page: Page): Paged<Entry> =
        io {
            val result = ChannelTabInfo.getMoreItems(service, tab.handler, page)
            Paged(entriesOf(result.items), nextOf(result.hasNextPage(), result.nextPage))
        }

    // ---------- YouTube-Playlists ----------

    suspend fun playlist(url: String): PlaylistPage = io {
        val info = PlaylistInfo.getInfo(service, url)
        PlaylistPage(
            name = info.name ?: "",
            uploader = info.uploaderName,
            videos = info.relatedItems.filterIsInstance<StreamInfoItem>().map { it.toVideo() },
            next = nextOf(info.hasNextPage(), info.nextPage),
        )
    }

    suspend fun playlistMore(url: String, page: Page): Paged<VideoItem> =
        io {
            val result = PlaylistInfo.getMoreItems(service, url, page)
            Paged(
                result.items.filterIsInstance<StreamInfoItem>().map { it.toVideo() },
                nextOf(result.hasNextPage(), result.nextPage),
            )
        }

    // ---------- Abo-Feed über die Kanal-Feeds von YouTube ----------

    private val publishedAtMap = ConcurrentHashMap<String, Long>()

    /** Veröffentlichungszeit eines Videos aus dem Abo-Feed (Millisekunden), falls bekannt. */
    fun publishedAt(videoId: String): Long? = publishedAtMap[videoId]

    private fun rssEntries(channel: ChannelItem): List<Rss.Entry>? {
        val id = Rss.channelId(channel.url) ?: return null
        return try {
            val request = Request.Builder()
                .url(Rss.feedUrl(id))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0")
                .build()
            Net.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                Rss.parse(response.body?.string() ?: "", channel.url).take(12)
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Neueste Videos aller Abos, nach Datum sortiert. Nutzt die kleinen Kanal-Feeds (acht gleichzeitig), das geht für
     * hunderte Kanäle in wenigen Sekunden. Nur wenn kein einziger Feed erreichbar ist, greift die langsame Ersatzlösung.
     */
    suspend fun subscriptionFeed(channels: List<ChannelItem>): List<VideoItem> = coroutineScope {
        val gate = Semaphore(8)
        val results = channels.map { ch ->
            async(Dispatchers.IO) { gate.withPermit { rssEntries(ch) } }
        }.awaitAll()
        if (results.none { it != null }) return@coroutineScope subscriptionFeedSlow(channels)
        val sorted = results.filterNotNull().flatten()
            .sortedByDescending { it.publishedMs }
            .filter { shown(it.video) }
            .distinctBy { it.video.id }
            .take(300)
        sorted.forEach { publishedAtMap[it.video.id] = it.publishedMs }
        sorted.map { it.video }
    }

    /** Name, Bild und Abonnentenzahl eines Kanals (leichter als die ganze Kanalseite). */
    suspend fun channelLite(url: String): ChannelItem = io {
        val info = ChannelInfo.getInfo(service, url)
        ChannelItem(
            url = url,
            name = info.name ?: "",
            avatar = info.avatars.pick(240),
            subscribers = info.subscriberCount,
            description = info.description,
        )
    }

    // ---------- Kommentare ----------

    private fun CommentsInfoItem.toComment(): CommentItem {
        val description = commentText
        val raw = description?.content ?: ""
        val text = if (description != null && description.type == Description.Type.HTML) {
            HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim()
        } else {
            raw.trim()
        }
        val likes = textualLikeCount?.takeIf { it.isNotBlank() }
            ?: if (likeCount >= 0) likeCount.toString() else ""
        return CommentItem(
            id = commentId ?: "",
            author = (uploaderName ?: "").removePrefix("@"),
            avatar = uploaderAvatars.pick(64),
            text = text,
            likes = likes,
            date = textualUploadDate ?: "",
            replies = if (replyCount >= 0) replyCount else 0,
            pinned = isPinned,
            byOwner = isChannelOwner,
            hearted = isHeartedByUploader,
        )
    }

    suspend fun comments(url: String): CommentPage = io {
        val info = CommentsInfo.getInfo(service, url)
        CommentPage(
            items = info.relatedItems.map { it.toComment() },
            next = nextOf(info.hasNextPage(), info.nextPage),
            disabled = info.isCommentsDisabled,
            total = info.commentsCount,
        )
    }

    suspend fun moreComments(url: String, page: Page): CommentPage = io {
        val result = CommentsInfo.getMoreItems(service, url, page)
        CommentPage(
            items = result.items.map { it.toComment() },
            next = nextOf(result.hasNextPage(), result.nextPage),
            disabled = false,
            total = 0,
        )
    }

    /** Langsame Ersatzlösung über den Extractor (nur die ersten 12 Kanäle), falls die Feeds nicht erreichbar sind. */
    private suspend fun subscriptionFeedSlow(channels: List<ChannelItem>): List<VideoItem> = coroutineScope {
        val lists: List<List<VideoItem>> = channels.take(12).map { ch ->
            async {
                try {
                    channel(ch.url).entries.filterIsInstance<VideoItem>().take(8)
                } catch (e: Exception) {
                    emptyList<VideoItem>()
                }
            }
        }.awaitAll()

        val out = ArrayList<VideoItem>()
        var index = 0
        while (true) {
            var added = false
            for (list in lists) {
                if (index < list.size) {
                    out.add(list[index])
                    added = true
                }
            }
            if (!added) break
            index++
        }
        out.distinctBy { it.id }
    }

    // ---------- Fehlertexte ----------

    fun friendlyError(e: Throwable): String {
        val kind = ErrorKinds.classify(e)
        if (kind == ErrorKinds.Kind.Changed) Breakage.note()
        return ErrorKinds.message(kind, e)
    }
}
