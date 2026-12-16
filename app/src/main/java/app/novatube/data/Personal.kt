package app.novatube.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Baut die Startseite aus dem eigenen Verlauf: Ähnliches zu dem, was zuletzt und oft geschaut wurde, und Neues von
 * Kanälen, die man häufig sieht. Alles passiert auf dem Gerät. Es werden nur öffentliche Videoseiten und Kanal-Feeds
 * abgerufen, der Verlauf selbst verlässt das Gerät nicht.
 */
object Personal {

    class Row(val id: String, val title: String, val items: List<VideoItem>)

    private class Seed(val entry: HistoryEntry, val weight: Float)

    private const val MAX_SEEDS = 6

    /** Wie stark ein angesehenes Video zählt: ganz gesehen viel, sofort abgebrochen wenig, die neuesten am meisten. */
    private fun seeds(history: List<HistoryEntry>): List<Seed> {
        val out = ArrayList<Seed>()
        val seen = HashSet<String>()
        for (e in history) {
            val v = e.video
            if (v.isShort || v.id.isBlank() || !seen.add(v.id)) continue
            if (Store.isHidden(v.channelUrl)) continue
            val engagement = when {
                e.watched -> 1f
                e.progress >= 0.3f -> 0.9f
                e.durationMs <= 0L && e.positionMs > 60_000L -> 0.8f
                e.progress >= 0.1f -> 0.6f
                else -> 0.35f
            }
            var recency = 1f
            repeat(out.size) { recency *= 0.85f }
            out.add(Seed(e, engagement * recency))
            if (out.size >= MAX_SEEDS) break
        }
        return out
    }

    /** Eine Kennung der Grundlage; ändert sie sich nicht, muss nichts neu geladen werden. */
    fun signature(history: List<HistoryEntry>): String =
        seeds(history).joinToString(",") { it.entry.video.id } + "|" + channelWeights(history).keys.take(6).joinToString(",")

    private fun channelWeights(history: List<HistoryEntry>): LinkedHashMap<String, Pair<String, Float>> {
        val sums = LinkedHashMap<String, Pair<String, Float>>()
        for (e in history.take(60)) {
            val url = e.video.channelUrl ?: continue
            if (Rss.channelId(url) == null || Store.isHidden(url)) continue
            val w = when {
                e.watched -> 1f
                e.progress >= 0.3f -> 0.8f
                else -> 0.3f
            }
            val old = sums[url]
            sums[url] = Pair(old?.first ?: e.video.channel, (old?.second ?: 0f) + w)
        }
        // Nur Kanäle, die man wirklich öfter schaut, nicht den, bei dem man einmal hängengeblieben ist.
        val sorted = sums.entries.filter { it.value.second >= 1.2f }.sortedByDescending { it.value.second }
        val out = LinkedHashMap<String, Pair<String, Float>>()
        sorted.forEach { out[it.key] = it.value }
        return out
    }

    private fun short(text: String, max: Int): String =
        if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"

    suspend fun build(history: List<HistoryEntry>): List<Row> = coroutineScope {
        val seeds = seeds(history)
        if (seeds.isEmpty()) return@coroutineScope emptyList()

        // Was schon (fast) ganz gesehen wurde, kommt nicht noch einmal vor.
        val known = HashSet<String>()
        history.forEach { if (it.watched || it.progress >= 0.5f) known.add(it.video.id) }
        seeds.forEach { known.add(it.entry.video.id) }

        val gate = Semaphore(3)
        val relatedAsync = seeds.map { s ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    try {
                        YouTubeRepo.related(YouTubeRepo.streamInfo(s.entry.video.url))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emptyList<VideoItem>()
                    }
                }
            }
        }
        val channelsAsync = async(Dispatchers.IO) {
            try {
                val top = channelWeights(history).entries.take(6)
                if (top.isEmpty()) {
                    emptyList<VideoItem>()
                } else {
                    YouTubeRepo.subscriptionFeed(top.map { ChannelItem(it.key, it.value.first, null, 0L, null) })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList<VideoItem>()
            }
        }
        val relatedLists = relatedAsync.awaitAll()
        val channelFeed = channelsAsync.await()

        val rows = ArrayList<Row>()
        val used = HashSet<String>()

        // „Für dich“: Videos, die zu mehreren der letzten Videos passen, ganz oben.
        val score = HashMap<String, Float>()
        val byId = LinkedHashMap<String, VideoItem>()
        seeds.forEachIndexed { i, s ->
            val list = relatedLists[i]
            list.forEachIndexed { rank, v ->
                if (v.id in known || v.isShort || v.id.isBlank()) return@forEachIndexed
                byId.putIfAbsent(v.id, v)
                val position = 1f + 0.5f * (1f - rank / list.size.toFloat())
                score[v.id] = (score[v.id] ?: 0f) + s.weight * position
            }
        }
        val perChannel = HashMap<String, Int>()
        val forYou = ArrayList<VideoItem>()
        for (v in byId.values.sortedByDescending { score[it.id] ?: 0f }) {
            val key = v.channelUrl ?: v.channel
            val n = perChannel[key] ?: 0
            if (n >= 3) continue
            perChannel[key] = n + 1
            forYou.add(v)
            if (forYou.size >= 24) break
        }
        if (forYou.size >= 6) {
            rows.add(Row("p-foryou", "Für dich", forYou))
            forYou.forEach { used.add(it.id) }
        }

        // Neues von Kanälen, die man oft schaut.
        val perChannelFeed = HashMap<String, Int>()
        val fromChannels = ArrayList<VideoItem>()
        for (v in channelFeed) {
            if (v.id in known || v.id in used || v.isShort) continue
            val key = v.channelUrl ?: v.channel
            val n = perChannelFeed[key] ?: 0
            if (n >= 4) continue
            perChannelFeed[key] = n + 1
            fromChannels.add(v)
            if (fromChannels.size >= 20) break
        }
        if (fromChannels.size >= 3) {
            rows.add(Row("p-channels", "Neu von Kanälen, die du oft schaust", fromChannels))
            fromChannels.forEach { used.add(it.id) }
        }

        // „Weil du … geschaut hast“: das, was zu den letzten Videos passt und noch nicht oben gelandet ist.
        var because = 0
        val becauseChannels = HashSet<String>()
        seeds.forEachIndexed { i, s ->
            if (because >= 2 || s.weight < 0.3f) return@forEachIndexed
            val channelKey = s.entry.video.channelUrl ?: s.entry.video.channel
            if (!becauseChannels.add(channelKey)) return@forEachIndexed
            val items = relatedLists[i]
                .filter { it.id !in known && it.id !in used && !it.isShort }
                .distinctBy { it.id }
                .take(16)
            if (items.size >= 4) {
                rows.add(Row("p-because-${s.entry.video.id}", "Weil du „" + short(s.entry.video.title, 38) + "“ geschaut hast", items))
                items.forEach { used.add(it.id) }
                because += 1
            }
        }
        rows
    }
}
