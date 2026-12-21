package app.novatube.player

import kotlinx.coroutines.delay
import app.novatube.data.CrashLog
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import app.novatube.data.Dislikes
import app.novatube.data.SponsorBlock
import app.novatube.data.Store
import app.novatube.data.StreamUrlInfo
import app.novatube.data.VideoItem
import app.novatube.data.Net
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.VideoStream
import java.io.ByteArrayInputStream
import java.util.Locale

/** Ein Kapitel eines Videos (aus den Zeitmarken der Beschreibung). */
data class Chapter(val startMs: Long, val title: String)

/**
 * Steuert den ExoPlayer für genau ein Video. Die Oberfläche liest nur die State-Felder
 * (isPlaying, positionMs, error ...) und ruft die kleinen Funktionen darunter auf.
 *
 * Ablauf: Videoinfos laden (meist schon vorgeladen) -> Schnelltest, welche Anfrage-Art YouTube
 * annimmt -> Liste von Abspiel-Versuchen bauen (gewählte Qualität in kleinen Stücken per DASH,
 * dann niedrigere Qualitäten, dann Video mit Ton, dann HLS) -> bei einem Fehler sofort den
 * nächsten Versuch starten.
 */
class PlayerController(context: Context) {

    private class Attempt(
        val description: String,
        val tech: String,
        val quality: QualityOption?,
        val build: () -> MediaSource,
    )

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val loadPolicy = YoutubeDataSource.FastFailPolicy()

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setLoadControl(
            // Mehr Vorrat als vorher (30 bis 90 s) und nach einem Ruckler erst bei 5 s weiter, damit es nicht gleich
            // wieder hängt. Die Größe ist auf 80 MB begrenzt, damit bei sehr hohen Bitraten (4K) der Speicher reicht.
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 90_000, 1_000, 5_000)
                .setTargetBufferBytes(80 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build(),
        )
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    // ---------- Zustand für die Oberfläche ----------

    var loading by mutableStateOf(true)
        private set
    var phase by mutableStateOf("Videoinformationen laden …")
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
    var chapters by mutableStateOf<List<Chapter>>(emptyList())
        private set
    var votes by mutableStateOf<Dislikes.Votes?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set

    /** Bildrate des laufenden Videos (0, solange unbekannt); für die automatische Bildrate. */
    var videoFrameRate by mutableFloatStateOf(0f)
        private set

    /** Nur Ton: das Bild wird abgeschaltet (spart Daten und Akku). */
    var audioOnly by mutableStateOf(false)
        private set
    private var inBackground = false

    /** Zeitpunkt (SystemClock.elapsedRealtime), zu dem der Schlaf-Timer die Wiedergabe anhält; 0 = aus. */
    var sleepEndsAt by mutableLongStateOf(0L)
        private set
    var sleepLeftMs by mutableLongStateOf(0L)
        private set

    /** Protokoll des Ladevorgangs (Zeiten, Testergebnisse, Fehler); wird bei Problemen angezeigt. */
    val diagnostics = mutableStateListOf<String>()

    val isLive: Boolean get() = plan?.isLive == true
    val isBuffering: Boolean
        get() = loading || (error == null && !ended && state == Player.STATE_BUFFERING)

    val currentChapter: Chapter?
        get() = chapters.lastOrNull { it.startMs <= positionMs }

    // ---------- Intern ----------

    private var video: VideoItem? = null

    /** Titel des laufenden Videos (für die Handy-Fernbedienung). */
    val currentTitle: String get() = video?.title ?: ""
    private var attempts: List<Attempt> = emptyList()
    private var attemptIndex = 0
    private var startPositionMs = 0L
    private var pendingSubtitle: String? = null
    private val skipped = HashSet<Long>()
    private var noticeUntil = 0L
    private var released = false

    /**
     * Wahr, bis das Video zum ersten Mal wirklich läuft. Pausiert das System in dieser Zeit von sich aus
     * (Audiofokus, HDMI-Wechsel, kurzes Stoppen der Oberfläche), startet die App die Wiedergabe selbst neu,
     * damit niemand erst OK drücken muss.
     */
    private var startGuard = false
    private var guardUntil = 0L
    private var startRetries = 0
    private var focusDisabled = false
    val startPending: Boolean get() = startGuard

    private var loadToken = 0
    private var knownModes: List<YoutubeDataSource.Mode> = emptyList()

    // Zeitmessung für die Statistik
    private var loadStartedAt = 0L
    private var infoMs = -1L
    private var probeMs = -1L
    private var firstFrameMs = -1L
    private var waitingForFirstFrame = false

    // ---------- Automatische Qualität ----------

    private var userPickedQuality = false
    private var ceiling: QualityOption? = null
    private val stalls = ArrayList<Long>()
    private var stallStart = 0L
    private var seekAt = 0L
    private var hasPlayed = false
    private var lastQualityChange = 0L
    private var upgradedAt = 0L
    private var upgradeBlocked = false

    /** Merkt sich für die nächsten Videos, bei welcher Höhe das Netz noch mitmacht (gilt etwa 15 Minuten). */
    private object Session {
        @Volatile var capHeight = Int.MAX_VALUE
        @Volatile var capUntil = 0L
    }

    // ---------- Messwerte für Ruckler ----------

    private val aheadHistory = ArrayList<Long>()
    private var stallNote = ""
    private val drops = ArrayList<Pair<Long, Int>>()
    private var recentDrops = 0
    private var decoderName = ""

    private val analytics = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            this@PlayerController.decoderName = decoderName
            val software = decoderName.startsWith("OMX.google") || decoderName.startsWith("c2.android") ||
                decoderName.contains("sw", ignoreCase = true) && decoderName.contains("dec", ignoreCase = true)
            log("Decoder: $decoderName" + if (software) " (Software, kann langsam sein)" else "")
        }

        override fun onVideoCodecError(eventTime: AnalyticsListener.EventTime, videoCodecError: Exception) {
            val text = videoCodecError.javaClass.simpleName + ": " + videoCodecError.message.orEmpty().take(100)
            val vf = player.videoFormat
            val line = "Decoder-Fehler bei ${vf?.height ?: 0}p ${vf?.codecs ?: "?"} (${decoderName.ifEmpty { "?" }}): $text"
            log(line)
            CrashLog.note("Decoder-Fehler (${video?.id ?: ""})", line)
            recoverDecoder("Codec")
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?,
        ) {
            log("Bild: ${format.width}×${format.height} ${format.codecs ?: format.sampleMimeType ?: "?"}")
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            val now = SystemClock.elapsedRealtime()
            drops.add(Pair(now, droppedFrames))
            drops.removeAll { now - it.first > 10_000L }
            recentDrops = drops.sumOf { it.second }
            // Nach Sprüngen und Qualitätswechseln fallen kurz Bilder weg; das zählt nicht.
            val settled = hasPlayed && isPlaying && now - seekAt > 4_000L && now - lastQualityChange > 8_000L
            if (recentDrops >= 60 && settled) {
                log("Viele verworfene Bilder ($recentDrops in 10 s): der Decoder kommt nicht hinterher")
                drops.clear()
                recentDrops = 0
                noteStall(now)
                noteStall(now)
            }
        }
    }

    private var codecRecoveries = 0
    private var lastRecoverAt = 0L

    /** Baut die Wiedergabe an der aktuellen Stelle neu auf, damit ein hängender oder fehlerhafter Decoder frisch startet. */
    private fun recoverDecoder(reason: String) {
        val now = SystemClock.elapsedRealtime()
        if (released || codecRecoveries >= 3 || now - lastRecoverAt < 8_000L) return
        codecRecoveries += 1
        lastRecoverAt = now
        log("Decoder-Problem ($reason): Wiedergabe wird neu aufgebaut ($codecRecoveries/3)")
        seekAt = now
        lastQualityChange = now
        hasPlayed = false
        startAttempt(player.currentPosition, play = player.playWhenReady)
    }

    /** Hält einen längeren Ruckler mit Messwerten fest, damit sich Netz, Puffer und Decoder auseinanderhalten lassen. */
    private fun reportStall(length: Long) {
        val vf = player.videoFormat
        val streamKbit = (vf?.bitrate ?: 0) / 1000
        val estimate = DefaultBandwidthMeter.getSingletonInstance(appContext).bitrateEstimate
        val mbit = estimate / 1_000_000.0
        val verdict = when {
            recentDrops >= 30 -> "Decoder überlastet"
            estimate > 0 && streamKbit > 0 && estimate < streamKbit * 1000L * 2 -> "Datenrate knapp"
            estimate > 0 -> "Datenrate laut Messung ausreichend: Server oder Verbindungsaufbau zu langsam"
            else -> "keine Messung"
        }
        val line = "Ruckler ${seconds(length)} bei ${vf?.height ?: 0}p ($streamKbit kbit/s): $stallNote; " +
            String.format(Locale.US, "Netz ca. %.0f Mbit/s", mbit) + "; verworfene Bilder $recentDrops; " +
            "Decoder ${decoderName.ifEmpty { "?" }} => $verdict"
        log(line)
        CrashLog.note("Ruckler im Video (${video?.id ?: ""})", line)
    }

    private fun noteStall(now: Long) {
        stalls.add(now)
        stalls.removeAll { now - it > 60_000L }
        if (stalls.size >= 2) downgrade(now)
    }

    private fun downgrade(now: Long) {
        val p = plan ?: return
        val current = quality ?: return
        if (!Store.autoQuality || userPickedQuality || isLive || p.isLive) return
        if (now - lastQualityChange < 15_000L) return
        val next = p.qualities.getOrNull(p.qualities.indexOf(current) + 1) ?: return
        if (next.height < 240) return
        // Gleich nach einem Hochschalten wieder Ruckler: das Netz schafft die höhere Stufe nicht.
        if (upgradedAt > 0L && now - upgradedAt < 90_000L) upgradeBlocked = true
        Session.capHeight = next.height
        Session.capUntil = System.currentTimeMillis() + 15 * 60_000L
        switchQuality(next)
        showNotice("Schwache Verbindung: Qualität auf ${next.label} gesenkt", 4_000L)
        log("Automatisch gesenkt auf ${next.label}")
    }

    private fun maybeUpgrade() {
        val p = plan ?: return
        val current = quality ?: return
        if (!Store.autoQuality || userPickedQuality || upgradeBlocked || isLive || p.isLive) return
        if (!hasPlayed || !isPlaying || stallStart != 0L) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastQualityChange < 150_000L) return
        if (stalls.any { now - it < 150_000L }) return
        val index = p.qualities.indexOf(current)
        val limit = ceiling?.let { p.qualities.indexOf(it) } ?: return
        if (index <= limit || index <= 0) return
        val up = p.qualities[index - 1]
        upgradedAt = now
        Session.capHeight = up.height
        switchQuality(up)
        showNotice("Verbindung stabil: Qualität auf ${up.label} erhöht", 4_000L)
        log("Automatisch erhöht auf ${up.label}")
    }

    // ---------- Player-Komfort: Wiederholen, Tonspur, Lautstärke ----------

    /** „Dieses Video wiederholen“ (nur für dieses Video, wird nicht gespeichert). */
    var repeatOne by mutableStateOf(false)
        private set

    /** Die im Menü gewählte Tonspur; bleibt auch nach frischen Adressen erhalten. */
    private var pickedAudioTrackId: String? = null
    private val loudness = LoudnessEq()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Beim Wiederholen beginnt das Video von vorn: SponsorBlock-Sprünge dürfen wieder greifen,
            // und der kurze Puffer am Anfang zählt nicht als Ruckler.
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                skipped.clear()
                seekAt = SystemClock.elapsedRealtime()
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            loudness.update(Store.loudnessEq, audioSessionId)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) seekAt = SystemClock.elapsedRealtime()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerController.isPlaying = isPlaying
            if (isPlaying && startGuard) {
                startGuard = false
                startRetries = 0
                // Kurz nach dem Start gilt der Schutz noch weiter (z. B. wenn der Ton danach umschaltet).
                guardUntil = SystemClock.elapsedRealtime() + 6_000L
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            wantsPlay = playWhenReady
            if (playWhenReady || released || inBackground) return
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) return
            val now = SystemClock.elapsedRealtime()
            if (!startGuard && now >= guardUntil) return
            val why = when (reason) {
                Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "Audiofokus verloren"
                Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "Tonausgang gewechselt"
                Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "Fremdsteuerung"
                else -> "Grund $reason"
            }
            if (startRetries >= 3) {
                if (startRetries == 3) {
                    startRetries += 1
                    log("Start wiederholt unterbrochen ($why), gebe auf")
                    CrashLog.note("Video startet nicht von selbst (${video?.id ?: ""})", diagnostics.joinToString("\n"))
                }
                return
            }
            startRetries += 1
            log("Start unterbrochen ($why), starte erneut ($startRetries)")
            val loseFocus = reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS && startRetries >= 2
            scope.launch {
                delay(250L)
                if (released) return@launch
                // Verweigert der Fernseher den Audiofokus, spielen wir eben ohne ihn.
                if (loseFocus && !focusDisabled) {
                    focusDisabled = true
                    player.setAudioAttributes(audioAttributes, false)
                    log("Audiofokus abgeschaltet")
                }
                if (!player.playWhenReady) player.playWhenReady = true
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            state = playbackState
            ended = playbackState == Player.STATE_ENDED
            val now = SystemClock.elapsedRealtime()
            if (playbackState == Player.STATE_BUFFERING) {
                if (hasPlayed && player.playWhenReady && now - seekAt > 4_000L && stallStart == 0L) {
                    stallStart = now
                    val before = aheadHistory.firstOrNull()
                    val last = aheadHistory.getOrNull(aheadHistory.size - 4)
                    stallNote = "Puffer vorher " + (before?.let { "${it / 1000} s" } ?: "?") + " / " +
                        (last?.let { "${it / 1000} s" } ?: "?")
                    val started = now
                    scope.launch {
                        delay(7_000L)
                        // Hängt es immer noch, zählt das schon einmal doppelt.
                        if (stallStart == started && state == Player.STATE_BUFFERING) {
                            noteStall(SystemClock.elapsedRealtime())
                            noteStall(SystemClock.elapsedRealtime())
                        }
                    }
                }
            } else if (stallStart != 0L) {
                val length = now - stallStart
                stallStart = 0L
                if (length > 700L) noteStall(now)
                if (length > 1_500L) reportStall(length)
            }
            if (playbackState == Player.STATE_READY) {
                hasPlayed = true
                applyPendingSubtitle()
                if (waitingForFirstFrame) {
                    waitingForFirstFrame = false
                    firstFrameMs = SystemClock.elapsedRealtime() - loadStartedAt
                    log("Wiedergabe bereit nach ${seconds(firstFrameMs)}")
                }
            }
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
        player.addAnalyticsListener(analytics)
        HdrSupport.init(appContext)
        loudness.update(Store.loudnessEq, player.audioSessionId)
        // Untertitel sind zunächst aus; sie werden erst auf Wunsch eingeschaltet.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        // Alle 15 Sekunden prüfen, ob sich die Qualität nach stabiler Wiedergabe wieder anheben lässt.
        scope.launch {
            while (true) {
                delay(15_000L)
                maybeUpgrade()
            }
        }
    }

    private fun seconds(ms: Long): String = String.format(Locale.US, "%.1f s", ms / 1000.0)

    private fun log(line: String) {
        if (diagnostics.size > 40) diagnostics.removeAt(0)
        diagnostics.add(line)
    }

    /** Hält einen endgültigen Wiedergabefehler samt Ladeprotokoll im Fehlerprotokoll fest. */
    private fun record(message: String) {
        val id = video?.id ?: ""
        CrashLog.note("Wiedergabe fehlgeschlagen ($id)", message + "\n" + diagnostics.joinToString("\n"))
    }

    // ---------- Laden ----------

    /** Lädt das Video und startet die Wiedergabe. [fresh] holt die Stream-Adressen neu von YouTube. */
    suspend fun load(item: VideoItem, fresh: Boolean = false, resumeAt: Long = -1L, afterReset: Boolean = false) {
        val token = ++loadToken
        video = item
        loading = true
        error = null
        if (resumeAt < 0L && !afterReset) {
            // Neues Video (nicht nur frische Adressen mitten in der Wiedergabe): Protokoll und Zähler zurücksetzen.
            diagnostics.clear()
            codecRecoveries = 0
            refreshCount = 0
            refreshing = false
            lockHeight = 0
            lastConnRecoveryAt = 0L
        }
        phase = "Videoinformationen laden …"
        loadStartedAt = SystemClock.elapsedRealtime()
        infoMs = -1L
        probeMs = -1L
        firstFrameMs = -1L
        waitingForFirstFrame = false
        segments = emptyList()
        chapters = emptyList()
        votes = null
        skipped.clear()

        val id = item.id.ifBlank { YouTubeRepo.videoIdOf(item.url) }

        // Sponsorblock und Dislikes laufen parallel zum Start und bremsen ihn nicht.
        scope.launch {
            val found = if (Store.sponsorBlock) SponsorBlock.segments(id) else emptyList()
            if (token == loadToken) segments = found
        }
        scope.launch {
            val found = if (Store.showDislikes) Dislikes.votes(id) else null
            if (token == loadToken) votes = found
        }

        val info = try {
            // Ohne Zeitgrenze könnte der Ladekreis ewig drehen, wenn YouTube nicht antwortet.
            withTimeout(INFO_TIMEOUT_MS) { YouTubeRepo.streamInfo(item.url, fresh) }
        } catch (e: TimeoutCancellationException) {
            YouTubeRepo.forget(item.url)
            if (token != loadToken) return
            loading = false
            error = "YouTube antwortet nicht. Bitte noch einmal versuchen."
            log("Videoinformationen: keine Antwort innerhalb von ${INFO_TIMEOUT_MS / 1000} s")
            record("Zeitgrenze für Videoinformationen überschritten")
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (token != loadToken) return
            loading = false
            error = YouTubeRepo.friendlyError(e)
            log("Videoinformationen fehlgeschlagen: ${e.javaClass.simpleName}")
            record(e.javaClass.name + ": " + (e.message ?: "").take(300))
            return
        }
        if (token != loadToken) return
        infoMs = SystemClock.elapsedRealtime() - loadStartedAt
        log("Videoinformationen: ${seconds(infoMs)}")

        val p = Streams.plan(info, pickedAudioTrackId)
        plan = p
        chapters = info.streamSegments
            .filter { it.title != null && it.startTimeSeconds >= 0 }
            .map { Chapter(it.startTimeSeconds * 1000L, it.title.orEmpty()) }
            .sortedBy { it.startMs }

        val cap = if (Store.autoQuality && System.currentTimeMillis() < Session.capUntil) Session.capHeight else Int.MAX_VALUE
        val preferred = Streams.pickQuality(p, if (lockHeight > 0) lockHeight else minOf(Store.maxHeight, cap))
        ceiling = Streams.pickQuality(p, Store.maxHeight)

        // Schnelltest: welche Anfrage-Art nimmt YouTube für diesen Stream an?
        phase = "Verbindung zu YouTube prüfen …"
        val probeStart = SystemClock.elapsedRealtime()
        knownModes = probeModes(p, preferred)
        probeMs = SystemClock.elapsedRealtime() - probeStart
        if (token != loadToken) return

        // Gar keine Antwort vom Videoserver: Meist sind die geparkten Verbindungen tot oder die
        // zwischengespeicherte Adresse ist unbrauchbar. Einmal alles neu aufbauen, statt sechs
        // Versuche mit derselben Adresse nacheinander in die Zeitgrenze laufen zu lassen.
        if (probeNoConnection && canRecoverConnection()) {
            lastConnRecoveryAt = SystemClock.elapsedRealtime()
            log("Keine Antwort vom Videoserver: Verbindungen zurücksetzen, frische Adressen holen")
            phase = "Verbindung wird neu aufgebaut …"
            Net.resetConnections()
            YouTubeRepo.forget(item.url)
            delay(700L)
            if (token != loadToken) return
            load(item, fresh = true, resumeAt = resumeAt, afterReset = true)
            return
        }

        attempts = buildAttempts(p, preferred)
        if (attempts.isEmpty()) {
            loading = false
            error = "Für dieses Video gibt es keinen abspielbaren Stream."
            record("Kein abspielbarer Stream")
            return
        }

        val resume = when {
            p.isLive -> 0L
            resumeAt >= 0L -> resumeAt
            else -> Store.progressFor(id)?.takeIf { it.canResume }?.positionMs ?: 0L
        }

        if (Store.autoSubtitles) {
            val deviceLanguage = Locale.getDefault().language
            val first = p.subtitles.firstOrNull()
            if (first != null && first.stream.languageTag.startsWith(deviceLanguage)) {
                subtitleLabel = first.label
                pendingSubtitle = first.label
            }
        }

        phase = "Wiedergabe starten …"
        attemptIndex = 0
        startPositionMs = resume
        waitingForFirstFrame = true
        loading = false
        startAttempt(resume)
    }

    /** Testet Video und Ton der Wunschqualität mit allen Anfrage-Arten und liefert die, die klappen. */
    private suspend fun probeModes(p: PlaybackPlan, preferred: QualityOption?): List<YoutubeDataSource.Mode> {
        probeNoConnection = false
        val audio = p.audio
        if (p.isLive || preferred == null || audio == null) return emptyList()
        val videoUrl = preferred.stream.content
        val audioUrl = audio.content
        val result = withTimeoutOrNull(7_000L) {
            coroutineScope {
                val v = async { StreamProbe.probeAll(videoUrl, YoutubeDataSource.modesFor(videoUrl)) }
                val a = async { StreamProbe.probeAll(audioUrl, YoutubeDataSource.modesFor(audioUrl)) }
                Pair(v.await(), a.await())
            }
        }
        if (result == null) {
            log("Schnelltest: keine Antwort innerhalb von 7 s")
            probeNoConnection = true
            return emptyList()
        }
        val (video, sound) = result
        log("Test ${preferred.label}: " + video.joinToString(" · ") { "${it.text} (${it.millis} ms)" })
        log("Test Ton: " + sound.joinToString(" · ") { "${it.text} (${it.millis} ms)" })
        // Kam von keiner Anfrage überhaupt eine HTTP-Antwort, liegt es an der Verbindung, nicht an YouTube.
        probeNoConnection = (video + sound).all { it.error != null }
        return YoutubeDataSource.modesFor(videoUrl).filter { mode ->
            video.any { it.mode == mode && it.ok } && sound.any { it.mode == mode && it.ok }
        }
    }

    // ---------- Abspiel-Versuche ----------

    private fun modesToTry(url: String, count: Int): List<YoutubeDataSource.Mode> {
        val all = YoutubeDataSource.modesFor(url)
        val usable = knownModes.filter { it in all }
        return (if (usable.isNotEmpty()) usable else all).take(count)
    }

    private fun progressive(url: String, mode: YoutubeDataSource.Mode): MediaSource =
        ProgressiveMediaSource.Factory(YoutubeDataSource.factory(mode))
            .setLoadErrorHandlingPolicy(loadPolicy)
            .createMediaSource(MediaItem.fromUri(url))

    /** Wie NewPipe: aus einem normalen Stream wird ein kleines DASH-Manifest, damit in kleinen Stücken geladen wird. */
    private fun dash(stream: Stream, durationSec: Long, mode: YoutubeDataSource.Mode): MediaSource {
        val itag = stream.itagItem ?: throw IllegalStateException("Stream ohne Formatangaben")
        val xml = YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
            stream.content,
            itag,
            durationSec,
        )
        val manifest = DashManifestParser().parse(
            Uri.parse(stream.content),
            ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)),
        )
        return DashMediaSource.Factory(YoutubeDataSource.factory(mode))
            .setLoadErrorHandlingPolicy(loadPolicy)
            .createMediaSource(manifest, MediaItem.Builder().setMediaId("nova-" + stream.id).build())
    }

    private fun subtitleSources(p: PlaybackPlan): List<MediaSource> {
        if (p.subtitles.isEmpty()) return emptyList()
        val factory = SingleSampleMediaSource.Factory(YoutubeDataSource.factory(YoutubeDataSource.Mode.Plain))
            .setLoadErrorHandlingPolicy(loadPolicy)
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

    private fun merged(p: PlaybackPlan, vararg main: MediaSource): MediaSource {
        val all = ArrayList<MediaSource>()
        all.addAll(main)
        all.addAll(subtitleSources(p))
        return if (all.size == 1) all[0] else MergingMediaSource(*all.toTypedArray())
    }

    private fun buildAttempts(p: PlaybackPlan, preferred: QualityOption?): List<Attempt> {
        val list = ArrayList<Attempt>()

        if (!p.isLive) {
            val audio = p.audio
            if (audio != null && preferred != null) {
                val start = p.qualities.indexOf(preferred).coerceAtLeast(0)
                val ladder = p.qualities.drop(start).take(3)
                val durationSec = p.info.duration.coerceAtLeast(0L)
                for ((index, q) in ladder.withIndex()) {
                    val modes = modesToTry(q.stream.content, if (index == 0) 2 else 1)
                    for (mode in modes) {
                        list.add(
                            Attempt(q.label, "DASH · ${mode.label}", q) {
                                merged(
                                    p,
                                    dash(q.stream, durationSec, mode),
                                    dash(audio, durationSec, mode),
                                )
                            },
                        )
                    }
                    if (index == 0 && modes.isNotEmpty()) {
                        val mode = modes.first()
                        list.add(
                            Attempt(q.label, "Direkt · ${mode.label}", q) {
                                merged(p, progressive(q.stream.content, mode), progressive(audio.content, mode))
                            },
                        )
                    }
                }
            }

            val muxed: VideoStream? = p.muxed
            if (muxed != null) {
                for (mode in modesToTry(muxed.content, 2)) {
                    list.add(
                        Attempt("${muxed.height}p (Video mit Ton)", "Direkt · ${mode.label}", null) {
                            merged(p, progressive(muxed.content, mode))
                        },
                    )
                }
            }
        }

        val hls = p.hlsUrl
        if (hls != null) {
            list.add(
                Attempt("Automatisch (HLS)", "HLS", null) {
                    HlsMediaSource.Factory(YoutubeDataSource.factory(YoutubeDataSource.Mode.Plain))
                        .setLoadErrorHandlingPolicy(loadPolicy)
                        .createMediaSource(MediaItem.fromUri(hls))
                },
            )
        }
        return list
    }

    private fun startAttempt(startMs: Long, play: Boolean = true) {
        if (released) return
        val attempt = attempts.getOrNull(attemptIndex) ?: return
        quality = attempt.quality
        qualityNote = attempt.description
        error = null
        ended = false
        if (subtitleLabel != null) pendingSubtitle = subtitleLabel
        log("Versuch ${attemptIndex + 1}/${attempts.size}: ${attempt.description} (${attempt.tech})")
        refreshing = false
        // Beim HLS-Notweg wählt der Player die Spur selbst. Ohne Vorgabe nimmt er VP9, und dessen Hardware-Decoder
        // zeigt auf manchen Boxen kaputte Bilder. Deshalb wird nach Einstellung H.264 bevorzugt und die Höhe begrenzt.
        val trackParams = player.trackSelectionParameters.buildUpon()
        if (attempt.tech == "HLS") {
            val order = when (Store.codecPreference) {
                1 -> arrayOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264, MimeTypes.VIDEO_AV1)
                2 -> arrayOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
                else -> arrayOf(MimeTypes.VIDEO_H264, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_AV1)
            }
            trackParams.setPreferredVideoMimeTypes(*order).setMaxVideoSize(Int.MAX_VALUE, Store.maxHeight)
        } else {
            trackParams.clearVideoSizeConstraints()
        }
        player.trackSelectionParameters = trackParams.build()
        try {
            val source = attempt.build()
            if (isLive) {
                player.setMediaSource(source)
            } else {
                player.setMediaSource(source, startMs.coerceAtLeast(0L))
            }
            player.prepare()
            player.playWhenReady = play
            startGuard = play
            if (play) startRetries = 0
        } catch (e: Exception) {
            log("Aufbau fehlgeschlagen: ${e.javaClass.simpleName} ${e.message.orEmpty().take(80)}")
            advanceOrFail(startMs, e.message)
        }
    }

    private val INFO_TIMEOUT_MS = 30_000L

    private var refreshCount = 0
    private var lastRefreshAt = 0L

    /** Wann zuletzt die Verbindungen zurückgesetzt wurden (0 = noch nie bei diesem Video). */
    private var lastConnRecoveryAt = 0L

    /** Der Schnelltest hat von keiner Anfrage eine HTTP-Antwort bekommen (nur Verbindungsfehler). */
    private var probeNoConnection = false

    /** Höchstens ein Zurücksetzen pro Minute, damit ein echter Ausfall nicht in einer Schleife endet. */
    private fun canRecoverConnection(): Boolean =
        lastConnRecoveryAt == 0L || SystemClock.elapsedRealtime() - lastConnRecoveryAt > 60_000L
    private var refreshing = false
    private var lockHeight = 0

    /** Verrät, warum eine Stream-Adresse abgelehnt wird (ohne persönliche Daten): Client, Ablauf, Token, IP-Art. */
    private fun describeUrl(uri: Uri): String = StreamUrlInfo.describe(uri.toString())

    /** Holt frische Stream-Adressen und macht an der aktuellen Stelle weiter (statt alle toten Adressen durchzuprobieren). */
    private fun refreshStreams(position: Long, why: String) {
        val item = video ?: return
        refreshing = true
        lastRefreshAt = SystemClock.elapsedRealtime()
        lockHeight = if (userPickedQuality) (quality?.height ?: 0) else 0
        hasPlayed = false
        stalls.clear()
        stallStart = 0L
        log("$why: hole frische Stream-Adressen" + (if (refreshCount > 0) " ($refreshCount/3)" else "") + " bei ${position / 1000} s")
        if (refreshCount == 1) {
            CrashLog.note("Stream abgelehnt mitten im Video (${item.id})", diagnostics.joinToString("\n"))
        }
        scope.launch { load(item, fresh = true, resumeAt = position) }
    }

    private fun handleError(e: PlaybackException) {
        val position = if (player.currentPosition > 0) player.currentPosition else startPositionMs
        if (refreshing) return
        log("Fehler: ${shortReason(e)} bei ${position / 1000} s")
        val http = e.cause as? HttpDataSource.InvalidResponseCodeException
        if (http != null && (http.responseCode == 403 || http.responseCode == 410)) {
            log("Adresse: " + describeUrl(http.dataSpec.uri))
            val now = SystemClock.elapsedRealtime()
            val hls = attempts.getOrNull(attemptIndex)?.tech == "HLS"
            if (!hls && refreshCount < 3 && now - lastRefreshAt > 15_000L && video != null) {
                refreshCount += 1
                refreshStreams(position, "HTTP ${http.responseCode}")
                return
            }
        }
        val noConnection = e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
        if (noConnection && canRecoverConnection() && video != null &&
            attempts.getOrNull(attemptIndex)?.tech != "HLS"
        ) {
            // Gleiche Hilfe wie im Schnelltest: Verbindungen verwerfen und mit frischen Adressen weitermachen.
            lastConnRecoveryAt = SystemClock.elapsedRealtime()
            Net.resetConnections()
            refreshStreams(position, "Keine Verbindung")
            return
        }
        if (attemptIndex + 1 < attempts.size) {
            attemptIndex += 1
            startAttempt(position)
        } else {
            loading = false
            error = describe(e)
            record(e.errorCodeName + " " + (e.message ?: "").take(300))
        }
    }

    private fun advanceOrFail(position: Long, message: String?) {
        if (attemptIndex + 1 < attempts.size) {
            attemptIndex += 1
            startAttempt(position)
        } else {
            loading = false
            error = "Das Video lässt sich nicht abspielen." + if (message.isNullOrBlank()) "" else " ($message)"
            record(message ?: "ohne Angabe")
        }
    }

    private fun shortReason(e: PlaybackException): String {
        val http = e.cause as? HttpDataSource.InvalidResponseCodeException
        return if (http != null) "HTTP ${http.responseCode}" else e.errorCodeName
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

    /** Startet das Video nach einem Fehler komplett neu, mit frisch von YouTube geholten Adressen. */
    fun restartPlayback() {
        val item = video ?: return
        val position = if (player.currentPosition > 0) player.currentPosition else startPositionMs
        YouTubeRepo.forget(item.url)
        player.stop()
        scope.launch {
            load(item, fresh = true)
            // load() startet bei der gespeicherten Position; bei einem Neustart mitten im Video dort weitermachen.
            if (position > 5_000L && !isLive && error == null) player.seekTo(position)
        }
    }

    // ---------- Bedienung ----------

    fun selectQuality(option: QualityOption) {
        userPickedQuality = true
        switchQuality(option)
    }

    private fun switchQuality(option: QualityOption) {
        val p = plan ?: return
        val position = player.currentPosition
        attempts = buildAttempts(p, option)
        attemptIndex = 0
        waitingForFirstFrame = true
        loadStartedAt = SystemClock.elapsedRealtime()
        lastQualityChange = loadStartedAt
        seekAt = loadStartedAt
        hasPlayed = false
        stalls.clear()
        stallStart = 0L
        // Eine bewusst angehaltene Wiedergabe bleibt beim Qualitätswechsel angehalten.
        startAttempt(position, play = player.playWhenReady)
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

    fun enableAudioOnly(on: Boolean) {
        audioOnly = on
        applyVideoSwitch()
    }

    /** Die App ist im Hintergrund: das Bild wird abgeschaltet, der Ton läuft weiter. */
    fun setInBackground(on: Boolean) {
        inBackground = on
        applyVideoSwitch()
    }

    private fun applyVideoSwitch() {
        val off = audioOnly || inBackground
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, off)
            .build()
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

    /** Springt zum Anfang des nächsten bzw. aktuellen/vorherigen Kapitels. */
    fun seekChapter(forward: Boolean) {
        if (chapters.isEmpty()) return
        val pos = player.currentPosition
        val target = if (forward) {
            chapters.firstOrNull { it.startMs > pos + 500L }?.startMs
        } else {
            chapters.lastOrNull { it.startMs < pos - 2_500L }?.startMs ?: 0L
        }
        if (target != null) seekTo(target)
    }

    // ---------- Player-Komfort ----------

    /** Schaltet „Dieses Video wiederholen“ ein oder aus (ExoPlayer spielt dann am Ende wieder von vorn). */
    fun changeRepeatOne(on: Boolean) {
        repeatOne = on
        try {
            player.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        } catch (e: Exception) {
            repeatOne = false
        }
    }

    /** Wechselt die Tonspur: baut die Wiedergabe wie beim Qualitätswechsel neu auf (Stelle und Pause bleiben). */
    fun selectAudioTrack(option: AudioTrackOption) {
        val p = plan ?: return
        if (p.isLive || option.stream === p.audio) return
        pickedAudioTrackId = option.id
        val updated = p.withAudio(option.stream)
        plan = updated
        val target = quality ?: Streams.pickQuality(updated, Store.maxHeight) ?: return
        log("Tonspur gewählt: ${option.label}")
        switchQuality(target)
    }

    /** Schaltet die Lautstärke-Angleichung ein oder aus (gespeichert in den Einstellungen). */
    fun setLoudness(on: Boolean) {
        Store.setLoudnessEq(on)
        loudness.update(on, player.audioSessionId)
    }

    /** HDR an- oder ausschalten und die Wiedergabe mit der passenden Fassung an der gleichen Stelle neu aufbauen. */
    fun setPreferHdr(on: Boolean) {
        Store.setPreferHdr(on)
        val p = plan ?: return
        if (p.isLive) return
        val old = quality
        val fresh = Streams.plan(p.info, pickedAudioTrackId)
        plan = fresh
        ceiling = Streams.pickQuality(fresh, Store.maxHeight)
        if (old == null) return
        val target = fresh.qualities.firstOrNull { it.height == old.height && (it.stream.fps > 30) == (old.stream.fps > 30) }
            ?: Streams.pickQuality(fresh, old.height)
            ?: return
        // Gibt es für diese Stufe keine andere Fassung, bleibt alles, wie es ist.
        if (target.stream.itag == old.stream.itag) return
        log("HDR " + (if (on) "an" else "aus") + ": ${target.label}")
        switchQuality(target)
    }

    // ---------- Schlaf-Timer ----------

    /** Hält die Wiedergabe nach [minutes] Minuten an; 0 schaltet den Timer aus. */
    fun setSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            sleepEndsAt = 0L
            sleepLeftMs = 0L
        } else {
            sleepEndsAt = SystemClock.elapsedRealtime() + minutes * 60_000L
            sleepLeftMs = minutes * 60_000L
        }
    }

    // ---------- Statistik ("Statistik für Nerds") ----------

    fun statsLines(): List<Pair<String, String>> {
        val lines = ArrayList<Pair<String, String>>()
        val vf = player.videoFormat
        val af = player.audioFormat
        if (vf != null) {
            val fps = if (vf.frameRate > 0f) " · ${vf.frameRate.toInt()} fps" else ""
            val rate = if (vf.bitrate > 0) " · ${vf.bitrate / 1000} kbit/s" else ""
            lines.add("Bild" to "${vf.width}×${vf.height}$fps$rate")
            lines.add("Videocodec" to (vf.codecs ?: vf.sampleMimeType ?: "?"))
        }
        if (af != null) {
            val rate = if (af.bitrate > 0) " · ${af.bitrate / 1000} kbit/s" else ""
            lines.add("Ton" to "${af.codecs ?: af.sampleMimeType ?: "?"}$rate")
        }
        lines.add("Abspielweg" to (attempts.getOrNull(attemptIndex)?.tech ?: "–"))
        if (decoderName.isNotEmpty()) lines.add("Decoder" to decoderName)
        val counters = player.videoDecoderCounters
        if (counters != null) {
            counters.ensureUpdated()
            lines.add("Verworfene Bilder" to "${counters.droppedBufferCount}")
        }
        val buffered = ((bufferedMs - positionMs) / 1000L).coerceAtLeast(0L)
        lines.add("Puffer" to "$buffered s")
        val estimate = DefaultBandwidthMeter.getSingletonInstance(appContext).bitrateEstimate
        if (estimate > 0) {
            lines.add("Netzwerk (geschätzt)" to String.format(Locale.US, "%.1f Mbit/s", estimate / 1_000_000.0))
        }
        if (infoMs >= 0) lines.add("Videoinfos geladen" to seconds(infoMs))
        if (probeMs >= 0) lines.add("Schnelltest" to seconds(probeMs))
        if (firstFrameMs >= 0) lines.add("Start bis Bild" to seconds(firstFrameMs))
        return lines
    }

    // ---------- Takt (wird von der Oberfläche alle ~250 ms aufgerufen) ----------

    fun tick() {
        if (released) return
        positionMs = player.currentPosition.coerceAtLeast(0L)
        val d = player.duration
        durationMs = if (d == C.TIME_UNSET) 0L else d
        bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
        if (isPlaying) {
            aheadHistory.add(bufferedMs - positionMs)
            if (aheadHistory.size > 20) aheadHistory.removeAt(0)
        }
        val fps = player.videoFormat?.frameRate ?: 0f
        if (fps > 0f && fps != videoFrameRate) videoFrameRate = fps
        checkSponsor()
        checkSleep()
        if (notice != null && SystemClock.uptimeMillis() > noticeUntil) notice = null
    }

    /** Zeigt kurz einen Hinweis über dem Video an. */
    fun announce(text: String) = showNotice(text)

    private fun showNotice(text: String, millis: Long = 3_000L) {
        notice = text
        noticeUntil = SystemClock.uptimeMillis() + millis
    }

    private fun checkSleep() {
        val end = sleepEndsAt
        if (end == 0L) return
        val left = end - SystemClock.elapsedRealtime()
        if (left <= 0L) {
            sleepEndsAt = 0L
            sleepLeftMs = 0L
            player.pause()
            showNotice("Schlaf-Timer: Wiedergabe angehalten", 6_000L)
        } else {
            sleepLeftMs = left
        }
    }

    private fun checkSponsor() {
        if (!Store.sponsorBlock || segments.isEmpty() || !player.isPlaying) return
        val pos = player.currentPosition
        val hit = segments.firstOrNull { s ->
            pos >= s.startMs && pos < s.endMs - 400L && s.startMs !in skipped
        } ?: return
        skipped.add(hit.startMs)
        player.seekTo(hit.endMs)
        showNotice(SponsorBlock.label(hit.category) + " übersprungen")
    }

    // ---------- Verlauf & Ende ----------

    /** Speichert die Position im Verlauf (nicht bei Live-Streams). */
    fun saveProgress(flush: Boolean = false) {
        val v = video ?: return
        if (released || isLive) return
        val d = player.duration
        val pos = player.currentPosition
        if (d == C.TIME_UNSET || d <= 0L || pos <= 0L) {
            if (flush) Store.flushHistory()
            return
        }
        Store.touchHistory(v, pos, d, flush)
    }

    fun release() {
        if (released) return
        released = true
        loadToken += 1
        scope.cancel()
        player.removeListener(listener)
        loudness.release()
        player.release()
    }
}
