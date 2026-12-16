package app.novatube.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram

/**
 * „Weiterschauen“ auf dem Startbildschirm von Android TV / Google TV: angefangene Videos aus dem Verlauf werden
 * dort als Karten gezeigt; ein Klick öffnet das Video direkt in der App und setzt an der Stelle fort.
 *
 * Läuft ohne Rückmeldung: Geräte ohne diese Funktion (z. B. Fire TV) oder ohne Berechtigung werden still übergangen.
 * Hinweis: Google TV zeigt Einträge nicht zertifizierter Apps unter Umständen nicht an; das lässt sich nur am Gerät prüfen.
 */
object WatchNext {
    private const val MAX = 6

    fun deepLink(videoId: String): Uri = Uri.parse("vexotube://watch?v=$videoId")

    /** Gleicht die Karten auf dem Startbildschirm mit dem Verlauf ab (im Hintergrund-Thread aufrufen). */
    fun sync(context: Context, history: List<HistoryEntry>, enabled: Boolean) {
        try {
            val resolver = context.contentResolver
            val wanted = if (enabled) {
                history
                    .filter { it.canResume && it.durationMs > 0 && !it.video.isLive && it.video.id.isNotBlank() }
                    .sortedByDescending { it.timestamp }
                    .take(MAX)
            } else {
                emptyList()
            }

            val existing = HashMap<String, WatchNextProgram>()
            resolver.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                WatchNextProgram.PROJECTION,
                null,
                null,
                null,
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val program = WatchNextProgram.fromCursor(cursor)
                    val key = program.internalProviderId
                    if (key == null) {
                        resolver.delete(TvContractCompat.buildWatchNextProgramUri(program.id), null, null)
                    } else {
                        existing[key] = program
                    }
                }
            } ?: return

            val keep = wanted.map { it.video.id }.toHashSet()
            for ((key, program) in existing) {
                if (key !in keep) {
                    resolver.delete(TvContractCompat.buildWatchNextProgramUri(program.id), null, null)
                }
            }

            for (entry in wanted) {
                val video = entry.video
                val intent = Intent(Intent.ACTION_VIEW, deepLink(video.id)).setPackage(context.packageName)
                val builder = WatchNextProgram.Builder()
                builder.setType(TvContractCompat.WatchNextPrograms.TYPE_CLIP)
                    .setWatchNextType(TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                    .setLastEngagementTimeUtcMillis(entry.timestamp)
                    .setLastPlaybackPositionMillis(entry.positionMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    .setDurationMillis(entry.durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    .setTitle(video.title)
                    .setDescription(video.channel)
                    .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9)
                    .setIntentUri(Uri.parse(intent.toUri(Intent.URI_INTENT_SCHEME)))
                    .setInternalProviderId(video.id)
                val poster = video.thumbnail ?: ("https://i.ytimg.com/vi/" + video.id + "/hqdefault.jpg")
                builder.setPosterArtUri(Uri.parse(poster))

                val program = builder.build()
                val old = existing[video.id]
                if (old != null) {
                    resolver.update(
                        TvContractCompat.buildWatchNextProgramUri(old.id),
                        program.toContentValues(),
                        null,
                        null,
                    )
                } else {
                    resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, program.toContentValues())
                }
            }
        } catch (e: Exception) {
            // Gerät ohne Startbildschirm-Anbindung oder ohne Berechtigung: dann gibt es die Funktion dort eben nicht.
        }
    }
}
