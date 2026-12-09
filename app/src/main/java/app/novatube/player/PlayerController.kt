package app.novatube.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import app.novatube.data.SponsorBlock
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Locale

/**
 * Steuert den ExoPlayer für genau ein Video. Die Oberfläche liest nur die State-Felder
 * (isPlaying, positionMs, error ...) und ruft die kleinen Funktionen darunter auf.
 *
 * Ablauf: Streams laden -> Liste von Abspiel-Versuchen bauen (gewählte Qualität, dann niedrigere,
 * dann Video mit Ton, dann HLS) -> bei einem Fehler automatisch den nächsten Versuch starten.
 */
class PlayerController(context: Context) {

    private class Attempt(
        val description: String,
        val quality: QualityOption?,
        val build: () -> MediaSource,
    )

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(25_000, 80_000, 2_000, 4_000)
                .build(),
        )
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    // ---------- Zustand für die Oberfläche ----------

    var loading by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var wantsPlay by mutableStateOf(true)
        private set
    var state by mutableIntStateOf(Player.STATE_IDLE)
        private set
    var ended by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var plan by mutableStateOf<PlaybackPlan?>(null)
        private set
    var quality by mutableStateOf<QualityOption?>(null)
        private set
    var qualityNote by mutableStateOf("")
        private set
    var subtitleLabel by mutableStateOf<String?>(null)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var segments by mutableStateOf<List<SponsorBlock.Segment>>(emptyList())
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    val isLive: Boolean get() = plan?.isLive == true
    val isBuffering: Boolean
        get() = loading || (error == null && !ended && state == Player.STATE_BUFFERING)

    // ---------- Intern ----------

    private var video: VideoItem? = null
    private var attempts: List<Attempt> = emptyList()
    private var attemptIndex = 0
    private var startPositionMs = 0L
    private var pendingSubtitle: String? = null
    private val skipped = HashSet<Long>()
    private var noticeUntil = 0L
    private var released = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerController.isPlaying = isPlaying
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            wantsPlay = playWhenReady
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            state = playbackState
            ended = playbackState == Player.STATE_ENDED
            if (playbackState == Player.STATE_READY) applyPendingSubtitle()
        }

        override fun onTracksChanged(tracks: Tracks) {
            applyPendingSubtitle()
        }

        override fun onPlayerError(error: PlaybackException) {
            handleError(error)
        }
    }

    init {
        player.addListener(listener)
        // Untertitel sind zunächst aus; sie werden erst auf Wunsch eingeschaltet.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    // ---------- Laden ----------

    suspend fun load(item: VideoItem) {
        video = item
        loading = true
        error = null
        val info = try {
            YouTubeRepo.streamInfo(item.url)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loading = false
            error = YouTubeRepo.friendlyError(e)
            return
        }

        val p = Streams.plan(info)
        plan = p
        loading = false

        val preferred = Streams.pickQuality(p, Store.maxHeight)
        attempts = buildAttempts(p, preferred)
        if (attempts.isEmpty()) {
            error = "Für dieses Video gibt es keinen abspielbaren Stream."
            return
        }

        val id = item.id.ifBlank { YouTubeRepo.videoIdOf(item.url) }
        val resume = if (p.isLive) {
            0L
        } else {
            Store.progressFor(id)?.takeIf { it.canResume }?.positionMs ?: 0L
        }

        if (Store.autoSubtitles) {
            val deviceLanguage = Locale.getDefault().language
            val first = p.subtitles.firstOrNull()
            if (first != null && first.stream.languageTag.startsWith(deviceLanguage)) {
                subtitleLabel = first.label
                pendingSubtitle = first.label
            }
        }

        attemptIndex = 0
        startPositionMs = resume
        startAttempt(resume)

        if (Store.sponsorBlock && !p.isLive) {
            segments = SponsorBlock.segments(id)
        }
    }

    // ---------- Abspiel-Versuche ----------

    private fun modesFor(url: String): List<YoutubeDataSource.Mode> =
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            listOf(YoutubeDataSource.Mode.RangeParam, YoutubeDataSource.Mode.RangeHeader)
        } else {
            listOf(YoutubeDataSource.Mode.RangeHeader)
        }

    private fun progressive(url: String, mode: YoutubeDataSource.Mode): MediaSource =
        ProgressiveMediaSource.Factory(YoutubeDataSource.factory(mode))
            .createMediaSource(MediaItem.fromUri(url))

    private fun subtitleSources(p: PlaybackPlan): List<MediaSource> {
        if (p.subtitles.isEmpty()) return emptyList()
        val factory = SingleSampleMediaSource.Factory(YoutubeDataSource.factory(YoutubeDataSource.Mode.Plain))
            .setTreatLoadErrorsAsEndOfStream(true)
        val result = ArrayList<MediaSource>()
        for (option in p.subtitles) {
            val mime = Streams.subtitleMime(option.stream) ?: continue
            val config = MediaItem.SubtitleConfiguration.Builder(Uri.parse(option.stream.content))
                .setMimeType(mime)
                .setLanguage(option.stream.languageTag)
                .setLabel(option.label)
                .setSelectionFlags(0)
                .build()
            result.add(factory.createMediaSource(config, C.TIME_UNSET))
        }
        return result
    }

    private fun buildAttempts(p: PlaybackPlan, preferred: QualityOption?): List<Attempt> {
        val list = ArrayList<Attempt>()

        if (!p.isLive) {
            val audio = p.audio
            if (audio != null && preferred != null) {
                val start = p.qualities.indexOf(preferred).coerceAtLeast(0)
                val ladder = p.qualities.drop(start).take(3)
                for (q in ladder) {
                    for (mode in modesFor(q.stream.content)) {
                        list.add(
                            Attempt(q.label, q) {
                                val picture = progressive(q.stream.content, mode)
                                val sound = progressive(audio.content, mode)
                                val all = ArrayList<MediaSource>()
                                all.add(picture)
                                all.add(sound)
                                all.addAll(subtitleSources(p))
                                MergingMediaSource(*all.toTypedArray())
                            },
                        )
                    }
                }
            }

            val muxed: VideoStream? = p.muxed
            if (muxed != null) {
                for (mode in modesFor(muxed.content)) {
                    list.add(
                        Attempt("${muxed.height}p (Video mit Ton)", null) {
                            val main = progressive(muxed.content, mode)
                            val subs = subtitleSources(p)
                            if (subs.isEmpty()) {
                                main
                            } else {
                                val all = ArrayList<MediaSource>()
                                all.add(main)
                                all.addAll(subs)
                                MergingMediaSource(*all.toTypedArray())
                            }
                        },
                    )
                }
            }
        }

        val hls = p.hlsUrl
        if (hls != null) {
            list.add(
                Attempt("Automatisch (HLS)", null) {
                    HlsMediaSource.Factory(YoutubeDataSource.factory(YoutubeDataSource.Mode.Plain))
                        .createMediaSource(MediaItem.fromUri(hls))
                },
            )
        }
        return list
    }

    private fun startAttempt(startMs: Long) {
        if (released) return
        val attempt = attempts.getOrNull(attemptIndex) ?: return
        quality = attempt.quality
        qualityNote = attempt.description
        error = null
        ended = false
        if (subtitleLabel != null) pendingSubtitle = subtitleLabel
        try {
            val source = attempt.build()
            if (isLive) {
                player.setMediaSource(source)
            } else {
                player.setMediaSource(source, startMs.coerceAtLeast(0L))
            }
            player.prepare()
            player.playWhenReady = true
        } catch (e: Exception) {
            advanceOrFail(startMs, e.message)
        }
    }

    private fun handleError(e: PlaybackException) {
        val position = if (player.currentPosition > 0) player.currentPosition else startPositionMs
        if (attemptIndex + 1 < attempts.size) {
            attemptIndex += 1
            startAttempt(position)
        } else {
            error = describe(e)
        }
    }

    private fun advanceOrFail(position: Long, message: String?) {
        if (attemptIndex + 1 < attempts.size) {
            attemptIndex += 1
            startAttempt(position)
        } else {
            error = "Das Video lässt sich nicht abspielen." + if (message.isNullOrBlank()) "" else " ($message)"
        }
    }

    private fun describe(e: PlaybackException): String {
        val http = e.cause as? HttpDataSource.InvalidResponseCodeException
        return when {
            http != null ->
                "YouTube hat den Stream abgelehnt (HTTP ${http.responseCode}). Bitte später erneut versuchen."
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Keine Verbindung zum Videoserver."
            else -> "Das Video lässt sich nicht abspielen (${e.errorCodeName})."
        }
    }

    /** Startet die Wiedergabe nach einem Fehler neu, wieder bei der besten Qualität. */
    fun restartPlayback() {
        val p = plan ?: return
        val position = if (player.currentPosition > 0) player.currentPosition else startPositionMs
        attempts = buildAttempts(p, Streams.pickQuality(p, Store.maxHeight))
        attemptIndex = 0
        startAttempt(position)
    }

    // ---------- Bedienung ----------

    fun selectQuality(option: QualityOption) {
        val p = plan ?: return
        val position = player.currentPosition
        attempts = buildAttempts(p, option)
        attemptIndex = 0
        startAttempt(position)
    }

    fun changeSpeed(value: Float) {
        player.setPlaybackSpeed(value)
        speed = value
    }

    fun selectSubtitle(option: SubtitleOption?) {
        if (option == null) {
            pendingSubtitle = null
            subtitleLabel = null
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            return
        }
        subtitleLabel = option.label
        pendingSubtitle = option.label
        applyPendingSubtitle()
    }

    private fun applyPendingSubtitle() {
        val label = pendingSubtitle ?: return
        val group = player.currentTracks.groups.firstOrNull { g ->
            g.type == C.TRACK_TYPE_TEXT && g.length > 0 && g.getTrackFormat(0).label == label
        } ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
            .build()
        pendingSubtitle = null
    }

    fun togglePlay() {
        if (ended || player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0L)
            player.playWhenReady = true
        } else if (player.playWhenReady) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun play() {
        player.play()
    }

    fun pause() {
        player.pause()
    }

    fun seekBy(deltaMs: Long) {
        var target = player.currentPosition + deltaMs
        if (target < 0L) target = 0L
        val d = player.duration
        if (d != C.TIME_UNSET && target > d) target = d
        player.seekTo(target)
        positionMs = target
    }

    fun seekTo(ms: Long) {
        player.seekTo(ms.coerceAtLeast(0L))
        positionMs = ms.coerceAtLeast(0L)
    }

    // ---------- Takt (wird von der Oberfläche alle ~250 ms aufgerufen) ----------

    fun tick() {
        if (released) return
        positionMs = player.currentPosition.coerceAtLeast(0L)
        val d = player.duration
        durationMs = if (d == C.TIME_UNSET) 0L else d
        bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
        checkSponsor()
        if (notice != null && SystemClock.uptimeMillis() > noticeUntil) notice = null
    }

    private fun checkSponsor() {
        if (!Store.sponsorBlock || segments.isEmpty() || !player.isPlaying) return
        val pos = player.currentPosition
        val hit = segments.firstOrNull { s ->
            pos >= s.startMs && pos < s.endMs - 400L && s.startMs !in skipped
        } ?: return
        skipped.add(hit.startMs)
        player.seekTo(hit.endMs)
        notice = SponsorBlock.label(hit.category) + " übersprungen"
        noticeUntil = SystemClock.uptimeMillis() + 3_000L
    }

    // ---------- Verlauf & Ende ----------

    /** Speichert die Position im Verlauf (nicht bei Live-Streams). */
    fun saveProgress() {
        val v = video ?: return
        if (released || isLive) return
        val d = player.duration
        val pos = player.currentPosition
        if (d == C.TIME_UNSET || d <= 0L || pos <= 0L) return
        Store.touchHistory(v, pos, d)
    }

    fun release() {
        if (released) return
        released = true
        player.removeListener(listener)
        player.release()
    }
}
