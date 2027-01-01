package app.novatube.ui

import app.novatube.data.PlayQueue
import androidx.compose.foundation.lazy.LazyRow
import app.novatube.data.CommentItem
import org.schabi.newpipe.extractor.Page
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.PI
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.mutableStateListOf
import android.view.KeyEvent as AKeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import app.novatube.data.Fmt
import app.novatube.data.Updater
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.novatube.data.rememberShown
import coil.Coil
import coil.request.ImageRequest
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.schabi.newpipe.extractor.stream.Frameset
import app.novatube.data.SponsorBlock
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import app.novatube.player.Chapter
import app.novatube.remote.RemoteBus
import app.novatube.player.FrameRate
import app.novatube.player.PlaybackService
import app.novatube.player.PlayerController
import app.novatube.player.PlaylistRepeat
import app.novatube.player.RepeatLogic
import app.novatube.player.SubtitleStyle
import app.novatube.player.PlaybackPlan
import kotlinx.coroutines.delay

private enum class Panel { Quality, Speed, Subtitles, Related, More, Chapters, Sleep, Info, Playlists, Comments, Queue, Description, Audio }

/** Geladene Kommentare zu einem Video; wird nur gefüllt, solange das Kommentar-Fenster offen ist. */
private class CommentsState(private val url: String) {
    val items = mutableStateListOf<CommentItem>()
    var next by mutableStateOf<Page?>(null)
    var loading by mutableStateOf(false)
    var disabled by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var total by mutableIntStateOf(0)
    private var started = false

    suspend fun loadFirst() {
        if (started) return
        started = true
        loading = true
        failed = false
        try {
            val page = YouTubeRepo.comments(url)
            items.addAll(page.items)
            next = page.next
            disabled = page.disabled
            total = page.total
        } catch (e: CancellationException) {
            started = false
            throw e
        } catch (e: Exception) {
            failed = true
            started = false
        }
        loading = false
    }

    suspend fun loadMore() {
        val page = next ?: return
        if (loading) return
        loading = true
        try {
            val more = YouTubeRepo.moreComments(url, page)
            val known = items.map { it.id }.toHashSet()
            items.addAll(more.items.filter { it.id.isBlank() || known.add(it.id) })
            next = more.next
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed = true
        }
        loading = false
    }
}

@Composable
private fun CommentRow(comment: CommentItem) {
    var expanded by remember { mutableStateOf(false) }
    Focusable(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.02f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x40FFFFFF) else Color(0x14FFFFFF))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Thumb(
                comment.avatar,
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    buildList {
                        if (comment.pinned) add("Angeheftet")
                        add(comment.author.ifBlank { "Unbekannt" })
                        if (comment.date.isNotBlank()) add(comment.date)
                    }.joinToString(" · "),
                    style = Type.meta,
                    color = if (comment.byOwner) Pal.AccentSoft else Pal.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    comment.text,
                    style = Type.body,
                    color = Pal.Text,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
                val extras = buildList {
                    if (comment.likes.isNotBlank()) add("👍 " + comment.likes)
                    if (comment.hearted) add("♥ vom Kanal")
                    if (comment.replies > 0) add(comment.replies.toString() + " Antworten")
                }
                if (extras.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(extras.joinToString("   "), style = Type.meta, color = Pal.TextDim)
                }
            }
        }
    }
}

private val sleepOptions = listOf(0, 15, 30, 45, 60, 90)

private val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun speedText(v: Float): String =
    if (v == v.toInt().toFloat()) "${v.toInt()}×" else v.toString().replace('.', ',') + "×"

private fun sleepText(ms: Long): String {
    val minutes = (ms + 59_999L) / 60_000L
    return "$minutes min"
}

/** Zeile unter dem Kanalnamen: Aufrufe, Gefällt mir und Gefällt nicht (soweit bekannt). */
private fun voteLine(controller: PlayerController, plan: PlaybackPlan?): String {
    val parts = ArrayList<String>()
    val info = plan?.info
    if (info != null && info.viewCount >= 0) Fmt.views(info.viewCount)?.let { parts.add(it) }
    val votes = controller.votes
    val likes = if (votes != null && votes.likes >= 0) votes.likes else info?.likeCount ?: -1L
    if (likes >= 0) parts.add("👍 " + Fmt.count(likes))
    if (votes != null && votes.dislikes >= 0) parts.add("👎 " + Fmt.count(votes.dislikes))
    return parts.joinToString("   ")
}

/** Versucht mehrmals, den Fokus zu setzen (die Ziel-Ansicht ist evtl. noch nicht im Baum). */
private suspend fun FocusRequester.requestWhenReady() {
    var tries = 0
    while (tries < 20) {
        try {
            requestFocus()
            return
        } catch (e: Exception) {
            tries += 1
            delay(60)
        }
    }
}

@Composable
fun WatchScreen(
    video: VideoItem,
    queue: List<VideoItem>?,
    onBack: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val context = LocalContext.current
    val controller = remember { PlayerController(context) }
    var retryKey by remember { mutableIntStateOf(0) }

    // Kommt das Netz nach einem Ausfall zurück, während ein Fehler steht, startet das Video von selbst neu.
    OnNetworkBack(active = controller.error != null) {
        if (controller.plan == null) retryKey += 1 else controller.restartPlayback()
    }

    var controlsVisible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var focusTick by remember { mutableIntStateOf(0) }
    var wantSeekbarFocus by remember { mutableStateOf(false) }
    var seekFocused by remember { mutableStateOf(false) }
    var stripOpen by remember { mutableStateOf(false) }
    var stripFocused by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var lastPanel by remember { mutableStateOf(Panel.Quality) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    var cancelNext by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(6) }

    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    val stripFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }

    val plan = controller.plan
    val loading = controller.loading
    val error = controller.error
    val ended = controller.ended
    val isPlaying = controller.isPlaying
    val related = remember(plan) {
        if (plan != null) YouTubeRepo.related(plan.info) else emptyList()
    }
    LaunchedEffect(video.id) { PlayQueue.remove(video.id) }
    val queueIndex = remember(queue, video) { queue?.indexOfFirst { it.id == video.id } ?: -1 }
    val queueNext = if (queue != null && queueIndex >= 0) queue.getOrNull(queueIndex + 1) else null
    val queuePrevious = if (queue != null && queueIndex > 0) queue.getOrNull(queueIndex - 1) else null
    // Was der Nutzer sich vorgemerkt hat, kommt vor Playlist und Vorschlägen.
    val userNext = PlayQueue.items.firstOrNull { it.id != video.id }
    // Wiederholen (Playlist): ist die Playlist durch, geht es wieder von vorn los.
    val playlistKey = remember(queue) {
        if (queue != null && queue.size >= 2) RepeatLogic.playlistKey(queue.map { it.id }) else null
    }
    val wrapNext = if (PlaylistRepeat.isActive(playlistKey) && queue != null) queue.firstOrNull { it.id != video.id } else null
    val next = userNext ?: queueNext ?: if (queue != null && queueIndex >= 0) wrapNext else related.firstOrNull()
    LaunchedEffect(playlistKey) { if (playlistKey == null) PlaylistRepeat.clear() }
    val showNext = ended && error == null && Store.autoplay && next != null && !cancelNext && plan?.isLive != true

    // ---------- Lebenszyklus ----------

    DisposableEffect(Unit) {
        val owner = context as? LifecycleOwner
        var resumeAfterStop = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                resumeAfterStop = controller.startPending
                controller.saveProgress(flush = true)
                if (Store.backgroundPlay && controller.isPlaying) {
                    controller.setInBackground(true)
                } else {
                    controller.pause()
                }
            } else if (event == Lifecycle.Event.ON_START) {
                controller.setInBackground(false)
                // Wurde die Oberfläche beim Start nur kurz gestoppt, läuft das Video einfach weiter.
                if (resumeAfterStop) {
                    resumeAfterStop = false
                    controller.play()
                }
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose {
            owner?.lifecycle?.removeObserver(observer)
            controller.saveProgress(flush = true)
            controller.release()
        }
    }

    LaunchedEffect(retryKey) { controller.load(video) }

    val updateScope = rememberCoroutineScope()

    // Hintergrund-Wiedergabe: ein Dienst hält die App am Leben, solange diese Ansicht offen ist.
    val backgroundPlay = Store.backgroundPlay
    DisposableEffect(backgroundPlay) {
        val intent = Intent(context, PlaybackService::class.java)
        if (backgroundPlay) {
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Dienst darf gerade nicht starten; die Wiedergabe läuft trotzdem im Vordergrund
            }
        }
        onDispose { context.stopService(intent) }
    }

    // Handy-Fernbedienung: der Webserver steuert den gerade aktiven Player.
    DisposableEffect(controller) {
        RemoteBus.player = controller
        onDispose { if (RemoteBus.player === controller) RemoteBus.player = null }
    }

    // Automatische Bildrate: Fernseher auf die Bildrate des Videos stellen.
    val activity = context as? Activity
    val frameRate = controller.videoFrameRate
    LaunchedEffect(frameRate, Store.autoFrameRate) {
        if (Store.autoFrameRate && frameRate > 0f) FrameRate.apply(activity, frameRate)
    }
    DisposableEffect(Unit) {
        onDispose { FrameRate.reset(activity) }
    }

    LaunchedEffect(Unit) {
        while (true) {
            controller.tick()
            delay(250)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            controller.saveProgress()
        }
    }

    // ---------- Hilfsfunktionen ----------

    fun showControls(toSeekbar: Boolean = false) {
        if (!controlsVisible) {
            wantSeekbarFocus = toSeekbar
            seekFocused = false
        }
        controlsVisible = true
        interaction += 1
    }

    fun scrubBy(delta: Long) {
        if (controller.isLive) return
        val duration = controller.durationMs
        val base = scrub ?: controller.positionMs
        val upper = if (duration > 0L) duration else Long.MAX_VALUE
        scrub = (base + delta).coerceIn(0L, upper)
        interaction += 1
    }

    fun closePanel() {
        panel = null
        focusTick += 1
    }

    // Gesprungene Position erst kurz nach dem letzten Tastendruck wirklich anspringen.
    LaunchedEffect(scrub) {
        val target = scrub
        if (target != null) {
            delay(450)
            controller.seekTo(target)
            scrub = null
        }
    }

    // Steuerung nach ein paar Sekunden ausblenden, solange das Video läuft.
    LaunchedEffect(controlsVisible, interaction, panel, isPlaying, ended, error, stripOpen) {
        if (controlsVisible && panel == null && isPlaying && !ended && error == null) {
            delay(if (stripOpen) 12_000L else 4_500L)
            controlsVisible = false
        }
    }

    // Ohne sichtbare Steuerung gibt es auch die Reihe „Ähnliche Videos“ nicht.
    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) {
            stripOpen = false
            stripFocused = false
        }
    }

    // Fokus setzen: auf die Steuerung, wenn sie sichtbar ist, sonst auf die Wurzel.
    LaunchedEffect(controlsVisible, focusTick, loading, error != null, stripOpen) {
        if (!controlsVisible) seekFocused = false
        if (error != null || panel != null || showNext) return@LaunchedEffect
        if (controlsVisible && !loading) {
            val target = if (stripOpen) stripFocus else if (wantSeekbarFocus) seekFocus else playFocus
            wantSeekbarFocus = false
            target.requestWhenReady()
        } else {
            rootFocus.requestWhenReady()
        }
    }

    LaunchedEffect(error) {
        if (error != null) retryFocus.requestWhenReady()
    }

    LaunchedEffect(showNext) {
        if (showNext && next != null) {
            nextFocus.requestWhenReady()
        }
    }

    LaunchedEffect(showNext) {
        if (showNext && next != null) {
            for (i in 6 downTo 1) {
                countdown = i
                delay(1_000)
            }
            onOpenVideo(next)
        }
    }

    LaunchedEffect(ended) {
        if (ended) {
            controlsVisible = true
            focusTick += 1
        }
    }

    BackHandler {
        when {
            panel != null -> closePanel()
            stripOpen -> {
                stripOpen = false
                stripFocused = false
                focusTick += 1
            }
            showNext -> {
                cancelNext = true
                controlsVisible = true
                focusTick += 1
            }
            controlsVisible && error == null && !ended && !loading -> controlsVisible = false
            else -> {
                PlaylistRepeat.clear()
                onBack()
            }
        }
    }

    // ---------- Fernbedienung ----------

    fun onKey(event: KeyEvent): Boolean {
        if (error != null) return false
        val native = event.nativeKeyEvent
        val code = native.keyCode
        val down = event.type == KeyEventType.KeyDown
        val repeat = native.repeatCount
        val bigStep = (10_000L * (1 + repeat / 6)).coerceAtMost(120_000L)

        when (code) {
            AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (down) {
                    controller.togglePlay()
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_PLAY -> {
                if (down) {
                    controller.play()
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (down) {
                    controller.pause()
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_STOP -> {
                if (down) {
                    controller.pause()
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> {
                if (down) {
                    showControls(toSeekbar = true)
                    scrubBy(30_000L)
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> {
                if (down) {
                    showControls(toSeekbar = true)
                    scrubBy(-30_000L)
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AKeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                if (down) {
                    showControls(toSeekbar = true)
                    scrubBy(bigStep)
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_REWIND, AKeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                if (down) {
                    showControls(toSeekbar = true)
                    scrubBy(-bigStep)
                }
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (down && next != null) onOpenVideo(next)
                return true
            }
            AKeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (down && queuePrevious != null) onOpenVideo(queuePrevious)
                return true
            }
            AKeyEvent.KEYCODE_CHANNEL_UP -> {
                if (down) {
                    controller.seekChapter(true)
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_CHANNEL_DOWN -> {
                if (down) {
                    controller.seekChapter(false)
                    showControls()
                }
                return true
            }
        }

        if (panel != null || showNext) return false

        val horizontal = code == AKeyEvent.KEYCODE_DPAD_LEFT || code == AKeyEvent.KEYCODE_DPAD_RIGHT
        if (horizontal && (!controlsVisible || seekFocused || scrub != null)) {
            if (down) {
                if (controller.isLive) {
                    showControls()
                } else {
                    val direction = if (code == AKeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                    showControls(toSeekbar = true)
                    scrubBy(direction * bigStep)
                }
            }
            return true
        }

        if (controlsVisible) {
            if (down) interaction += 1
            // Nach unten von der Knopfleiste: Reihe mit ähnlichen Videos öffnen.
            if (down && code == AKeyEvent.KEYCODE_DPAD_DOWN && !stripOpen && !seekFocused && related.isNotEmpty()) {
                stripOpen = true
                return true
            }
            // Nach oben aus der Reihe: wieder schließen.
            if (down && code == AKeyEvent.KEYCODE_DPAD_UP && stripOpen && stripFocused) {
                stripOpen = false
                stripFocused = false
                return true
            }
            return false
        }

        when (code) {
            AKeyEvent.KEYCODE_DPAD_DOWN -> {
                if (down) {
                    if (related.isNotEmpty()) stripOpen = true
                    showControls()
                }
                return true
            }
            AKeyEvent.KEYCODE_DPAD_UP -> {
                if (down) showControls()
                return true
            }
            AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (down && repeat == 0) {
                    controller.togglePlay()
                    showControls()
                }
                return true
            }
        }
        return false
    }

    // ---------- Oberfläche ----------

    // Im kleinen Bild-im-Bild-Fenster nur das Video zeigen, ohne Leisten und Menüs.
    LaunchedEffect(PipState.active) {
        if (PipState.active) {
            controlsVisible = false
            panel = null
            stripOpen = false
        }
    }

    // Weicher Einstieg: Beim Öffnen blendet erst ein schwarzer Vorhang über der Liste ein (mit Vorschaubild und Titel),
    // das Videobild selbst wird erst danach eingeschaltet. Die Videofläche wird nie durchsichtig gezeichnet.
    val entry = remember { Animatable(if (Motion.enabled) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (entry.value < 1f) entry.animateTo(1f, Motion.watchEntry())
    }
    val entryDone by remember { derivedStateOf { entry.value >= 1f } }

    // Übergang „Karte wächst zum Video“: darf ausblenden, sobald das Video läuft (erstes Bild da) oder ein Fehler
    // dasteht. Beim Laden der Videoinfos ist das Video noch nicht bereit, auch wenn es nicht puffert.
    // Ohne laufenden Übergang tut das nichts.
    LaunchedEffect(isPlaying, error) {
        if (isPlaying || error != null) {
            delay(120)
            HeroTransition.finish()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { onKey(it) }
            .focusable(),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = entry.value }
                .background(Color.Black),
        )
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = controller.player
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    subtitleView?.setStyle(
                        CaptionStyleCompat(
                            Color.White.toArgb(),
                            Color(0x99000000).toArgb(),
                            Color.Transparent.toArgb(),
                            CaptionStyleCompat.EDGE_TYPE_NONE,
                            Color.White.toArgb(),
                            null,
                        ),
                    )
                    subtitleView?.setFractionalTextSize(0.06f)
                }
            },
            update = {
                // Bis der Vorhang ganz zu ist, bleibt die Videofläche unsichtbar (kein Blitzen über der Liste).
                it.visibility = if (entryDone) View.VISIBLE else View.INVISIBLE
                it.keepScreenOn = true
                it.subtitleView?.setFractionalTextSize(0.06f * Store.subtitleScale / 100f)
                it.subtitleView?.setStyle(SubtitleStyle.caption())
                it.resizeMode = when (Store.aspectMode) {
                    1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
        )

        if (controller.audioOnly) {
            Thumb(
                video.thumbnail,
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.35f },
            )
            Text(
                "Nur Ton",
                style = Type.screenTitle,
                color = Pal.Text,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Beim Laden: Vorschaubild, Titel und Spinner.
        // Das Vorschaubild wächst dabei leicht heran, und es blendet am Ende weich aus, statt abzuschneiden.
        AnimatedVisibility(
            visible = loading,
            enter = Motion.loadingEnter(),
            exit = Motion.loadingExit(),
        ) {
            Box(Modifier.fillMaxSize()) {
                Thumb(
                    video.thumbnail,
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = 0.30f * entry.value
                            val grow = if (Motion.rise) 0.94f + 0.06f * entry.value else 1f
                            scaleX = grow
                            scaleY = grow
                        },
                )
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 48.dp, bottom = 40.dp, end = 48.dp)
                        .graphicsLayer {
                            alpha = entry.value
                            translationY = if (Motion.rise) (1f - entry.value) * 24.dp.toPx() else 0f
                        },
                ) {
                    Text(rememberShown(video).title, style = Type.hero, color = Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(video.channel, style = Type.body, color = Pal.TextDim)
                    Spacer(Modifier.height(10.dp))
                    Text(controller.phase, style = Type.body, color = Pal.TextDim)
                }
            }
        }

        // Kurzes Puffern (zum Beispiel direkt nach dem Spulen) zeigt keinen blinkenden Kreisel: Er erscheint erst nach
        // einem Moment und blendet weich ein und aus.
        var spinnerOn by remember { mutableStateOf(false) }
        LaunchedEffect(controller.isBuffering) {
            if (controller.isBuffering) {
                delay(350)
                spinnerOn = true
            } else {
                spinnerOn = false
            }
        }
        AnimatedVisibility(
            visible = spinnerOn && controller.isBuffering && error == null,
            enter = Motion.spinnerEnter(),
            exit = Motion.spinnerExit(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Spinner()
        }

        AnimatedVisibility(
            visible = controlsVisible && error == null && !showNext && !loading,
            enter = Motion.controlsEnter(),
            exit = Motion.controlsExit(),
        ) {
            ControlsOverlay(
                video = video,
                controller = controller,
                hasRelated = related.isNotEmpty(),
                related = related,
                stripOpen = stripOpen,
                stripFocus = stripFocus,
                onStripFocusChange = { stripFocused = it },
                onOpenVideo = onOpenVideo,
                scrub = scrub,
                playFocus = playFocus,
                seekFocus = seekFocus,
                onSeekFocusChange = { seekFocused = it },
                onOpenPanel = { kind ->
                    lastPanel = kind
                    panel = kind
                },
                onOpenChannel = onOpenChannel,
                previous = queuePrevious,
                next = next,
            )
        }

        // SponsorBlock-Hinweis
        val notice = controller.notice
        if (notice != null) {
            Text(
                notice,
                style = Type.button,
                color = Pal.Text,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xCC12141F))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = panel != null,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = Motion.panelEnter(),
            exit = Motion.panelExit(),
        ) {
            SidePanel(
                kind = lastPanel,
                video = video,
                controller = controller,
                related = related,
                playlistKey = playlistKey,
                onClose = { closePanel() },
                onOpenVideo = onOpenVideo,
                onSwitch = {
                    lastPanel = it
                    panel = it
                },
                onOpenChannel = { url ->
                    closePanel()
                    onOpenChannel(url)
                },
            )
        }

        if (showNext && next != null) {
            NextUpCard(
                next = next,
                countdown = countdown,
                focus = nextFocus,
                onPlay = { onOpenVideo(next) },
                onCancel = {
                    cancelNext = true
                    controlsVisible = true
                    focusTick += 1
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 40.dp),
            )
        }

        if (error != null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xEE0F0F0F)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Wiedergabe nicht möglich", style = Type.screenTitle, color = Pal.Text)
                Spacer(Modifier.height(8.dp))
                Text(
                    error,
                    style = Type.body,
                    color = Pal.TextDim,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 80.dp),
                )
                Spacer(Modifier.height(22.dp))
                Row {
                    NovaButton(
                        text = "Erneut versuchen",
                        onClick = {
                            if (controller.plan == null) retryKey += 1 else controller.restartPlayback()
                        },
                        modifier = Modifier.focusRequester(retryFocus),
                        primary = true,
                    )
                    Spacer(Modifier.width(12.dp))
                    NovaButton(text = "Zurück", onClick = {
                        PlaylistRepeat.clear()
                        onBack()
                    })
                }

                // YouTube ändert sich laufend: Gibt es eine neuere App-Version, wird sie hier gleich angeboten.
                LaunchedEffect(Unit) { Updater.check(context, silent = true) }
                val update = Updater.available
                if (update != null) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Für VexoTube gibt es ein Update (" + update.versionName + "). Das behebt solche Fehler oft.",
                        style = Type.body,
                        color = Pal.Text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 80.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    NovaButton(
                        text = "Update installieren",
                        onClick = { updateScope.launch { Updater.install(context) } },
                    )
                    val note = Updater.status
                    if (note != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            note,
                            style = Type.meta,
                            color = Pal.TextDim,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 80.dp),
                        )
                    }
                }
                if (controller.diagnostics.isNotEmpty()) {
                    Spacer(Modifier.height(22.dp))
                    Column(
                        Modifier
                            .padding(horizontal = 80.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0x22FFFFFF))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        for (line in controller.diagnostics.takeLast(9)) {
                            Text(line, style = Type.meta, color = Pal.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

// ---------- Steuerung ----------

@Composable
private fun ControlsOverlay(
    video: VideoItem,
    controller: PlayerController,
    hasRelated: Boolean,
    related: List<VideoItem>,
    stripOpen: Boolean,
    stripFocus: FocusRequester,
    onStripFocusChange: (Boolean) -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    scrub: Long?,
    playFocus: FocusRequester,
    seekFocus: FocusRequester,
    onSeekFocusChange: (Boolean) -> Unit,
    onOpenPanel: (Panel) -> Unit,
    onOpenChannel: (String) -> Unit,
    previous: VideoItem?,
    next: VideoItem?,
) {
    val plan = controller.plan
    val position = scrub ?: controller.positionMs
    val duration = controller.durationMs
    val channelUrl = plan?.info?.uploaderUrl ?: video.channelUrl
    // Weich gleitende Position für Leiste und Vorschaubild (wird nur beim Zeichnen gelesen, nicht beim Komponieren).
    val seekDisplay = rememberSeekDisplay(controller, scrub)
    val hasChapterLabels = !controller.isLive && controller.chapters.size >= 2 && duration > 0L

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(190.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (stripOpen) 470.dp else 300.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEB000000)))),
        )

        // Titelzeile
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(start = 48.dp, end = 48.dp, top = 30.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                if (controller.isLive) {
                    LiveBadge()
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    rememberShown(video).title,
                    style = Type.hero,
                    color = Pal.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(video.channel, style = Type.body, color = Pal.TextDim, maxLines = 1)
                val meta = remember(controller.votes, plan) { voteLine(controller, plan) }
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(meta, style = Type.meta, color = Pal.TextDim, maxLines = 1)
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.End) {
                PlayerClock()
                if (controller.qualityNote.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Chip(controller.qualityNote)
                }
                if (controller.speed != 1f) {
                    Spacer(Modifier.height(6.dp))
                    Chip(speedText(controller.speed))
                }
                val subtitle = controller.subtitleLabel
                if (subtitle != null) {
                    Spacer(Modifier.height(6.dp))
                    Chip("UT · $subtitle")
                }
                if (controller.sleepEndsAt > 0L) {
                    Spacer(Modifier.height(6.dp))
                    Chip("Schlaf-Timer · " + sleepText(controller.sleepLeftMs))
                }
            }
        }

        // Vorschaubild beim Spulen
        val previews = plan?.previews
        val previewShown = scrub != null && previews != null && duration > 0L && !controller.isLive
        // Beim Ausblenden (Spulen beendet) soll noch die letzte Position gezeigt werden, nicht ein leeres Bild.
        val lastScrub = remember { longArrayOf(0L) }
        if (scrub != null) lastScrub[0] = scrub
        AnimatedVisibility(
            visible = previewShown,
            enter = Motion.previewEnter(),
            exit = Motion.previewExit(),
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            if (previews != null) {
                SeekPreview(
                    frames = previews,
                    positionMs = scrub ?: lastScrub[0],
                    displayMs = seekDisplay,
                    durationMs = duration,
                    bottomPad = (if (hasChapterLabels) 214 else 172).dp + (if (stripOpen) 240.dp else 0.dp),
                )
            }
        }

        // Fußzeile: Glasfläche mit Zeit, Leiste, Kapitelnamen und beschrifteten Tasten.
        val panelShape = RoundedCornerShape(26.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 36.dp, end = 36.dp, bottom = 24.dp),
        ) {
            // Karte „Als Nächstes“ über der Fläche, rechts (nicht beim Spulen und nicht bei offener Vorschlagsreihe).
            if (next != null && scrub == null && !stripOpen) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    NextUpCard(next, onClick = { onOpenVideo(next) })
                }
                Spacer(Modifier.height(12.dp))
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(Color(0xCC0E1015))
                    .border(1.dp, Color(0x29FFFFFF), panelShape)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(Fmt.clock(position), style = Type.button, color = Pal.Text)
                val chapter = controller.chapters.lastOrNull { it.startMs <= position }
                if (chapter != null && !hasChapterLabels) {
                    Text(
                        "   ·   " + chapter.title,
                        style = Type.meta,
                        color = Pal.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (controller.isLive) {
                    Text("LIVE", style = Type.meta, color = Pal.TextDim)
                } else {
                    Text(
                        "−" + Fmt.clock(duration - position) + "  (" + Fmt.clock(duration) + ")",
                        style = Type.meta,
                        color = Pal.TextDim,
                    )
                }
            }
            SeekBar(
                displayMs = seekDisplay,
                durationMs = duration,
                bufferedMs = controller.bufferedMs,
                segments = controller.segments,
                chapters = controller.chapters,
                enabled = !controller.isLive,
                modifier = Modifier.focusRequester(seekFocus),
                onFocusChange = onSeekFocusChange,
            )
            if (hasChapterLabels) {
                ChapterLabels(controller.chapters, duration, position)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!controller.isLive) {
                    if (previous != null) {
                        PlayerAction("Vorheriges", { onOpenVideo(previous) }) { fg ->
                            PlayerGlyph(GlyphKind.Previous, fg, Modifier.size(26.dp))
                        }
                    }
                    PlayerAction("Zurück", { controller.seekBy(-10_000L) }) { fg ->
                        Text("−10", style = Type.nav, color = fg)
                    }
                }
                Column(
                    Modifier.padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val playing = !controller.ended && controller.wantsPlay
                    RoundButton(
                        onClick = { controller.togglePlay() },
                        modifier = Modifier.focusRequester(playFocus),
                        size = 62.dp,
                    ) { fg ->
                        if (playing) {
                            PauseGlyph(fg, Modifier.size(32.dp))
                        } else {
                            PlayGlyph(fg, Modifier.size(32.dp))
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        when {
                            controller.ended -> "Nochmal"
                            playing -> "Pause"
                            else -> "Abspielen"
                        },
                        style = Type.meta,
                        color = Pal.Text,
                        maxLines = 1,
                    )
                }
                if (!controller.isLive) {
                    PlayerAction("Vor", { controller.seekBy(10_000L) }) { fg ->
                        Text("+10", style = Type.nav, color = fg)
                    }
                    if (next != null) {
                        PlayerAction("Nächstes", { onOpenVideo(next) }) { fg ->
                            PlayerGlyph(GlyphKind.Next, fg, Modifier.size(26.dp))
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                if (plan != null && plan.subtitles.isNotEmpty()) {
                    PlayerAction("Untertitel", { onOpenPanel(Panel.Subtitles) }) { fg ->
                        PlayerGlyph(GlyphKind.Subtitles, fg, Modifier.size(28.dp))
                    }
                }
                if (plan != null && plan.qualities.isNotEmpty()) {
                    PlayerAction("Qualität", { onOpenPanel(Panel.Quality) }) { fg ->
                        PlayerGlyph(GlyphKind.Quality, fg, Modifier.size(28.dp))
                    }
                }
                PlayerAction("Tempo", { onOpenPanel(Panel.Speed) }) { fg ->
                    Text(speedText(controller.speed), style = Type.nav, color = fg)
                }
                if (!channelUrl.isNullOrBlank()) {
                    PlayerAction("Kanal", { onOpenChannel(channelUrl) }) { fg ->
                        PlayerGlyph(GlyphKind.Channel, fg, Modifier.size(28.dp))
                    }
                }
                if (hasRelated) {
                    PlayerAction("Vorschläge", { onOpenPanel(Panel.Related) }) { fg ->
                        PlayerGlyph(GlyphKind.Related, fg, Modifier.size(28.dp))
                    }
                }
                PlayerAction("Mehr", { onOpenPanel(Panel.More) }) { fg ->
                    PlayerGlyph(GlyphKind.More, fg, Modifier.size(28.dp))
                }
            }
            if (stripOpen && related.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text("Ähnliche Videos", style = Type.button, color = Pal.Text)
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { onStripFocusChange(it.hasFocus) },
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                ) {
                    itemsIndexed(related.take(20)) { index, item ->
                        VideoCard(
                            video = item,
                            onClick = { onOpenVideo(item) },
                            modifier = Modifier.width(210.dp),
                            focusRequester = if (index == 0) stripFocus else null,
                        )
                    }
                }
            }
            }
        }
    }
}

/** Gemeinsamer Speicher für Vorschaubild-Seiten (Storyboards), damit nicht jede Zeile neu lädt. */
private object FrameCache {
    private val cache = object : android.util.LruCache<String, ImageBitmap>(8) {}

    fun get(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(context: android.content.Context, url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).build()
        val result = Coil.imageLoader(context).execute(request)
        val bitmap = (result.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap() ?: return null
        cache.put(url, bitmap)
        return bitmap
    }
}

/** Ein Bild aus dem Vorschau-Raster des Videos an der Stelle [positionMs] (leer, solange es lädt). */
@Composable
private fun FrameThumb(frames: Frameset, positionMs: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bounds = remember(positionMs, frames) {
        try {
            frames.getFrameBoundsAt(positionMs)
        } catch (e: Exception) {
            null
        }
    }
    val pageUrl = if (bounds != null && bounds.size >= 5) frames.urls.getOrNull(bounds[0]) else null
    var image by remember(pageUrl) { mutableStateOf(pageUrl?.let { FrameCache.get(it) }) }
    LaunchedEffect(pageUrl) {
        if (pageUrl != null && image == null) image = FrameCache.load(context, pageUrl)
    }
    Canvas(modifier.background(Color.Black)) {
        val picture = image
        if (picture != null && bounds != null) {
            drawImage(
                picture,
                srcOffset = IntOffset(bounds[1], bounds[2]),
                srcSize = IntSize(bounds[3] - bounds[1], bounds[4] - bounds[2]),
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
            )
        }
    }
}

/** Eine Zeile Beschreibungstext; fokussierbar, damit sich mit der Fernbedienung durch den Text blättern lässt. */
@Composable
private fun DescriptionRow(text: String) {
    Focusable(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.0f,
    ) { focused ->
        Text(
            text,
            style = Type.body,
            color = Pal.Text,
            modifier = Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x33FFFFFF) else Color(0x0DFFFFFF))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

/** Kapitelzeile mit Vorschaubild, Zeit und Titel. */
@Composable
private fun ChapterRow(
    chapter: Chapter,
    frames: Frameset?,
    current: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    Focusable(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.02f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x40FFFFFF) else Color(0x14FFFFFF))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (frames != null) {
                val ratio = frames.frameWidth.toFloat() / frames.frameHeight.coerceAtLeast(1)
                FrameThumb(
                    frames,
                    chapter.startMs + 1_000L,
                    Modifier
                        .width(128.dp)
                        .aspectRatio(if (ratio > 0f) ratio else 16f / 9f)
                        .clip(RoundedCornerShape(6.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(Fmt.clock(chapter.startMs), style = Type.meta, color = Pal.AccentSoft)
                Text(chapter.title, style = Type.button, color = Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (current) CheckGlyph(Color.White)
        }
    }
}

/** Beschreibungstext als einfache Absätze (HTML wird entfernt). */
private fun descriptionParagraphs(info: org.schabi.newpipe.extractor.stream.StreamInfo?): List<String> {
    val description = info?.description ?: return emptyList()
    val raw = description.content ?: return emptyList()
    val text = if (description.type == org.schabi.newpipe.extractor.stream.Description.Type.HTML) {
        androidx.core.text.HtmlCompat.fromHtml(raw, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT).toString()
    } else {
        raw
    }
    val out = ArrayList<String>()
    var total = 0
    for (block in text.trim().split(Regex("\\n\\s*\\n"))) {
        val clean = block.trim()
        if (clean.isEmpty()) continue
        val part = if (clean.length > 700) clean.take(700) + " …" else clean
        out.add(part)
        total += part.length
        if (total > 7_000) break
    }
    return out
}

/** Ein Ausschnitt aus einer Vorschaubild-Seite (Storyboard), der gerade angezeigt wird. */
private class PreviewFrame(val image: ImageBitmap, val bounds: IntArray)

/**
 * Kleines Vorschaubild über der Suchleiste, solange gespult wird.
 * Das Fenster gleitet mit der Leiste mit ([displayMs]), und solange das nächste Bild noch lädt, bleibt das letzte stehen.
 */
@Composable
private fun SeekPreview(
    frames: Frameset,
    positionMs: Long,
    displayMs: State<Float>,
    durationMs: Long,
    bottomPad: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cache = remember(frames) { mutableStateMapOf<String, ImageBitmap>() }
    val bounds = remember(positionMs / 500L, frames) {
        try {
            frames.getFrameBoundsAt(positionMs)
        } catch (e: Exception) {
            null
        }
    }
    val pageUrl = if (bounds != null && bounds.size >= 5) frames.urls.getOrNull(bounds[0]) else null
    LaunchedEffect(pageUrl) {
        if (pageUrl != null && !cache.containsKey(pageUrl)) {
            val request = ImageRequest.Builder(context).data(pageUrl).allowHardware(false).build()
            val result = Coil.imageLoader(context).execute(request)
            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null) cache[pageUrl] = bitmap.asImageBitmap()
        }
    }
    // Das zuletzt fertige Bild bleibt stehen, bis das neue da ist (statt kurz schwarz zu blinken).
    val holder = remember(frames) { arrayOfNulls<PreviewFrame>(1) }
    val image = if (pageUrl != null) cache[pageUrl] else null
    if (image != null && bounds != null && bounds.size >= 5) holder[0] = PreviewFrame(image, bounds)
    val shown = holder[0]

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 60.dp, bottom = bottomPad),
    ) {
        val barWidthPx = constraints.maxWidth.toFloat()
        val previewWidth = 210.dp
        val ratio = frames.frameWidth.toFloat() / frames.frameHeight.coerceAtLeast(1)
        val previewHeight = previewWidth / ratio
        Column(
            Modifier.offset {
                val previewPx = previewWidth.roundToPx().toFloat()
                val fraction = SeekSmoothing.fraction(displayMs.value, durationMs)
                val x = (barWidthPx * fraction - previewPx / 2f).coerceIn(0f, (barWidthPx - previewPx).coerceAtLeast(0f))
                IntOffset(x.roundToInt(), 0)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(previewWidth, previewHeight)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black)
                    .border(2.dp, Color.White, RoundedCornerShape(8.dp)),
            ) {
                if (shown != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(
                            shown.image,
                            srcOffset = IntOffset(shown.bounds[1], shown.bounds[2]),
                            srcSize = IntSize(shown.bounds[3] - shown.bounds[1], shown.bounds[4] - shown.bounds[2]),
                            dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(Fmt.clock(positionMs), style = Type.meta, color = Pal.Text)
        }
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text,
        style = Type.badge,
        color = Pal.Text,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x40FFFFFF))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun RoundButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    content: @Composable (Color) -> Unit,
) {
    Focusable(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CircleShape,
        focusedScale = 1.12f,
        ring = false,
    ) { focused ->
        val bg by animateColorAsState(
            if (focused) Color.White else Color(0x33FFFFFF),
            tween(140),
            label = "roundButtonBg",
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            content(if (focused) Color(0xFF0B0B14) else Pal.Text)
        }
    }
}

/** Uhrzeit oben rechts im Player (alle 20 Sekunden aktualisiert). */
@Composable
private fun PlayerClock() {
    var text by remember { mutableStateOf(clockNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            text = clockNow()
            delay(20_000L)
        }
    }
    Text(text, style = Type.button, color = Pal.Text)
}

private fun clockNow(): String =
    java.text.SimpleDateFormat("HH:mm", java.util.Locale.GERMANY).format(java.util.Date())

/** Zeichen für die Tasten der Player-Leiste. */
private enum class GlyphKind { Previous, Next, Subtitles, Quality, Channel, Related, More }

/** Einfache Symbole für die Tasten der Player-Leiste, mit der Canvas gezeichnet. */
@Composable
private fun PlayerGlyph(kind: GlyphKind, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (kind) {
            GlyphKind.Previous -> {
                drawRect(color, Offset(w * 0.18f, h * 0.2f), Size(w * 0.10f, h * 0.6f))
                val p = Path().apply {
                    moveTo(w * 0.82f, h * 0.2f)
                    lineTo(w * 0.34f, h * 0.5f)
                    lineTo(w * 0.82f, h * 0.8f)
                    close()
                }
                drawPath(p, color)
            }
            GlyphKind.Next -> {
                drawRect(color, Offset(w * 0.72f, h * 0.2f), Size(w * 0.10f, h * 0.6f))
                val p = Path().apply {
                    moveTo(w * 0.18f, h * 0.2f)
                    lineTo(w * 0.66f, h * 0.5f)
                    lineTo(w * 0.18f, h * 0.8f)
                    close()
                }
                drawPath(p, color)
            }
            GlyphKind.Subtitles -> {
                drawRoundRect(
                    color,
                    Offset(w * 0.1f, h * 0.2f),
                    Size(w * 0.8f, h * 0.6f),
                    CornerRadius(w * 0.1f),
                    style = Stroke(width = w * 0.08f),
                )
                drawRect(color, Offset(w * 0.24f, h * 0.44f), Size(w * 0.24f, h * 0.07f))
                drawRect(color, Offset(w * 0.54f, h * 0.44f), Size(w * 0.22f, h * 0.07f))
                drawRect(color, Offset(w * 0.24f, h * 0.60f), Size(w * 0.30f, h * 0.07f))
            }
            GlyphKind.Quality -> {
                val c = Offset(w / 2f, h / 2f)
                drawCircle(color, w * 0.19f, c, style = Stroke(width = w * 0.09f))
                for (k in 0 until 8) {
                    val a = k * PI / 4.0
                    val dx = cos(a).toFloat()
                    val dy = sin(a).toFloat()
                    drawLine(
                        color,
                        Offset(c.x + dx * w * 0.30f, c.y + dy * w * 0.30f),
                        Offset(c.x + dx * w * 0.42f, c.y + dy * w * 0.42f),
                        strokeWidth = w * 0.10f,
                        cap = StrokeCap.Round,
                    )
                }
            }
            GlyphKind.Channel -> {
                drawCircle(color, w * 0.17f, Offset(w / 2f, h * 0.33f))
                drawArc(
                    color,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w * 0.2f, h * 0.56f),
                    size = Size(w * 0.6f, h * 0.6f),
                )
            }
            GlyphKind.Related -> {
                for (y in listOf(0.28f, 0.5f, 0.72f)) {
                    drawCircle(color, w * 0.05f, Offset(w * 0.18f, h * y))
                    drawRoundRect(
                        color,
                        Offset(w * 0.30f, h * y - h * 0.04f),
                        Size(w * 0.56f, h * 0.08f),
                        CornerRadius(h * 0.04f),
                    )
                }
            }
            GlyphKind.More -> {
                for (x in listOf(0.2f, 0.5f, 0.8f)) {
                    drawCircle(color, w * 0.075f, Offset(w * x, h * 0.5f))
                }
            }
        }
    }
}

/**
 * Taste der Player-Leiste: Symbol mit Beschriftung darunter. Unscharf im Ruhezustand, weiß wenn ausgewählt.
 * [icon] bekommt die Vordergrundfarbe (dunkel auf Weiß, sonst hell).
 */
@Composable
private fun PlayerAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable (Color) -> Unit,
) {
    Focusable(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        focusedScale = 1.08f,
        ring = false,
    ) { focused ->
        val bg by animateColorAsState(
            if (focused) Color.White else Color(0x00FFFFFF),
            Motion.tween(140),
            label = "playerActionBg",
        )
        val fg = if (focused) Color(0xFF0B0B14) else Pal.Text
        Column(
            Modifier
                .background(bg)
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .widthIn(min = 52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) { icon(fg) }
            Spacer(Modifier.height(2.dp))
            Text(label, style = Type.meta, color = fg, maxLines = 1)
        }
    }
}

/** Karte „Als Nächstes“ mit Vorschaubild und Titel; OK öffnet das Video. */
@Composable
private fun NextUpCard(video: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Focusable(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        focusedScale = 1.04f,
    ) { focused ->
        Row(
            Modifier
                .background(if (focused) Color(0xF0232733) else Color(0xCC0E1015))
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumb(
                video.thumbnail,
                Modifier
                    .size(width = 128.dp, height = 72.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.widthIn(max = 230.dp)) {
                Text("Als Nächstes", style = Type.meta, color = Pal.TextDim)
                Text(video.title, style = Type.button, color = Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!video.isLive && video.durationSec > 0L) {
                    Text(Fmt.duration(video.durationSec), style = Type.meta, color = Pal.TextDim)
                }
            }
            Spacer(Modifier.width(6.dp))
        }
    }
}

/** Kapitelnamen unter der Suchleiste: Zeit und Titel, das aktuelle Kapitel hervorgehoben. */
@Composable
private fun ChapterLabels(chapters: List<Chapter>, durationMs: Long, positionMs: Long, modifier: Modifier = Modifier) {
    val starts = remember(chapters) { chapters.map { it.startMs } }
    val shown = ChapterLabelLogic.select(starts, durationMs, positionMs)
    val current = ChapterLabelLogic.currentIndex(starts, positionMs)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(42.dp),
    ) {
        val labelWidth = 150.dp
        for (i in shown) {
            val chapter = chapters[i]
            val isCurrent = i == current
            val fraction = (chapter.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            val x = (maxWidth * fraction).coerceAtMost((maxWidth - labelWidth).coerceAtLeast(0.dp))
            Column(
                Modifier
                    .offset(x = x)
                    .width(labelWidth),
            ) {
                Text(
                    Fmt.clock(chapter.startMs),
                    style = Type.meta,
                    color = if (isCurrent) Pal.Text else Pal.TextDim,
                    maxLines = 1,
                )
                Text(
                    chapter.title + if (isCurrent) " (Aktuell)" else "",
                    style = Type.meta,
                    color = if (isCurrent) Pal.Text else Pal.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SeekBar(
    displayMs: State<Float>,
    durationMs: Long,
    bufferedMs: Long,
    segments: List<SponsorBlock.Segment>,
    chapters: List<Chapter>,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val barHeight by animateDpAsState(if (focused) 10.dp else 6.dp, tween(120), label = "seekBarHeight")

    Canvas(
        modifier
            .fillMaxWidth()
            .height(28.dp)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChange(it.isFocused)
            }
            .focusable(enabled),
    ) {
        val h = barHeight.toPx()
        val top = (size.height - h) / 2f
        val radius = CornerRadius(h / 2f)
        drawRoundRect(Color(0x40FFFFFF), Offset(0f, top), Size(size.width, h), radius)
        if (durationMs > 0L) {
            val buffered = (bufferedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            // Hier (beim Zeichnen) gelesen: Die Leiste gleitet jedes Bild weiter, ohne dass neu komponiert wird.
            val played = SeekSmoothing.fraction(displayMs.value, durationMs)
            drawRoundRect(Color(0x66FFFFFF), Offset(0f, top), Size(size.width * buffered, h), radius)
            val playedWidth = size.width * played
            if (playedWidth > 0f) {
                drawRoundRect(
                    SolidColor(Pal.Accent),
                    Offset(0f, top),
                    Size(playedWidth, h),
                    radius,
                )
            }
            for (segment in segments) {
                val a = (segment.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val b = (segment.endMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val w = (size.width * (b - a)).coerceAtLeast(2.dp.toPx())
                drawRect(Pal.Green.copy(alpha = 0.95f), Offset(size.width * a, top), Size(w, h))
            }
            for (chapter in chapters) {
                if (chapter.startMs <= 0L) continue
                val x = size.width * (chapter.startMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                drawRect(Pal.Bg, Offset(x - 1.5.dp.toPx(), top), Size(3.dp.toPx(), h))
            }
            if (focused) {
                drawCircle(Pal.Accent, 11.dp.toPx(), Offset(playedWidth, size.height / 2f))
            }
        }
    }
}

/**
 * Weich gleitende Position für Suchleiste und Vorschaubild.
 * Der Player meldet die Position nur etwa alle 250 ms und beim Spulen springt das Ziel in Schritten.
 * Hier läuft die Anzeige jedes Bild ein Stück auf das Ziel zu (Spulziel oder hochgerechnete Position).
 * Die Schleife läuft nur, solange die Steuerung im Bild ist.
 */
@Composable
private fun rememberSeekDisplay(controller: PlayerController, scrub: Long?): State<Float> {
    val display = remember { mutableFloatStateOf(controller.positionMs.toFloat()) }
    val scrubNow by rememberUpdatedState(scrub)
    LaunchedEffect(controller) {
        display.floatValue = controller.positionMs.toFloat()
        var lastFrame = 0L
        var anchorPos = controller.positionMs
        var anchorAt = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastFrame == 0L) 0f else (now - lastFrame) / 1_000_000f
                lastFrame = now
                val reported = controller.positionMs
                if (anchorAt == 0L || reported != anchorPos) {
                    anchorPos = reported
                    anchorAt = now
                }
                val scrubbing = scrubNow
                val target = SeekSmoothing.target(
                    scrubMs = scrubbing,
                    anchorMs = anchorPos,
                    elapsedMs = (now - anchorAt) / 1_000_000L,
                    speed = controller.speed,
                    playing = controller.isPlaying,
                    durationMs = controller.durationMs,
                )
                display.floatValue = if (Motion.enabled) {
                    SeekSmoothing.follow(display.floatValue, target.toFloat(), dt, scrubbing != null)
                } else {
                    target.toFloat()
                }
            }
        }
    }
    return display
}

// ---------- Seitenleiste (Qualität, Tempo, Untertitel, Vorschläge) ----------

@Composable
private fun SidePanel(
    kind: Panel,
    video: VideoItem,
    controller: PlayerController,
    related: List<VideoItem>,
    playlistKey: String?,
    onClose: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    onSwitch: (Panel) -> Unit,
    onOpenChannel: (String) -> Unit,
) {
    val plan = controller.plan
    val pipContext = LocalContext.current
    val listState = rememberLazyListState()
    val initial = remember { FocusRequester() }
    val comments = remember(video.url) { CommentsState(video.url) }
    val commentScope = rememberCoroutineScope()
    LaunchedEffect(kind, video.url) {
        if (kind == Panel.Comments) comments.loadFirst()
    }

    val title = when (kind) {
        Panel.Quality -> "Qualität"
        Panel.Speed -> "Wiedergabetempo"
        Panel.Subtitles -> "Untertitel"
        Panel.Related -> "Vorschläge"
        Panel.More -> "Mehr"
        Panel.Chapters -> "Kapitel"
        Panel.Sleep -> "Schlaf-Timer"
        Panel.Info -> "Statistik"
        Panel.Playlists -> "Zu Playlist hinzufügen"
        Panel.Queue -> "Warteschlange"
        Panel.Description -> "Beschreibung"
        Panel.Audio -> "Tonspur"
        Panel.Comments -> "Kommentare" + if (comments.total > 0) " (" + Fmt.count(comments.total.toLong()) + ")" else ""
    }

    val startIndex = when (kind) {
        Panel.Quality -> plan?.qualities?.indexOf(controller.quality)?.coerceAtLeast(0) ?: 0
        Panel.Speed -> speeds.indexOf(controller.speed).coerceAtLeast(0)
        Panel.Subtitles -> {
            val label = controller.subtitleLabel
            if (label == null) 0 else (plan?.subtitles?.indexOfFirst { it.label == label } ?: -1) + 1
        }
        Panel.Chapters -> controller.chapters.indexOf(controller.currentChapter).coerceAtLeast(0)
        Panel.Audio -> comfortAudioStartIndex(controller)
        Panel.Sleep, Panel.Related, Panel.More, Panel.Info, Panel.Playlists, Panel.Comments, Panel.Queue, Panel.Description -> 0
    }

    LaunchedEffect(kind) {
        listState.scrollToItem(startIndex)
        initial.requestWhenReady()
    }

    Column(
        Modifier
            .fillMaxHeight()
            .width(if (kind == Panel.Comments || kind == Panel.Description) 560.dp else if (kind == Panel.Chapters) 500.dp else 380.dp)
            .background(Brush.horizontalGradient(listOf(Color(0xB30F0F0F), Color(0xF50F0F0F))))
            .padding(start = 28.dp, end = 28.dp, top = 40.dp),
    ) {
        Text(title, style = Type.screenTitle, color = Pal.Text)
        Spacer(Modifier.height(16.dp))
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 40.dp),
        ) {
            when (kind) {
                Panel.Quality -> {
                    val qualities = plan?.qualities ?: emptyList()
                    itemsIndexed(qualities) { index, option ->
                        PanelItem(
                            text = option.label,
                            selected = option == controller.quality,
                            onClick = {
                                controller.selectQuality(option)
                                onClose()
                            },
                            focusRequester = if (index == startIndex) initial else null,
                        )
                    }
                    item {
                        Text(
                            "Läuft gerade: " + controller.qualityNote,
                            style = Type.meta,
                            color = Pal.TextDim,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                Panel.Speed -> {
                    itemsIndexed(speeds) { index, value ->
                        PanelItem(
                            text = speedText(value),
                            selected = value == controller.speed,
                            onClick = {
                                controller.changeSpeed(value)
                                onClose()
                            },
                            focusRequester = if (index == startIndex) initial else null,
                        )
                    }
                }
                Panel.Subtitles -> {
                    item {
                        PanelItem(
                            text = "Aus",
                            selected = controller.subtitleLabel == null,
                            onClick = {
                                controller.selectSubtitle(null)
                                onClose()
                            },
                            focusRequester = if (startIndex == 0) initial else null,
                        )
                    }
                    val options = plan?.subtitles ?: emptyList()
                    itemsIndexed(options) { index, option ->
                        PanelItem(
                            text = option.label,
                            selected = option.label == controller.subtitleLabel,
                            onClick = {
                                controller.selectSubtitle(option)
                                onClose()
                            },
                            focusRequester = if (index + 1 == startIndex) initial else null,
                        )
                    }
                    comfortSubtitleStyleItems()
                }
                Panel.Audio -> comfortAudioItems(controller, initial, startIndex, onClose)
                Panel.Related -> {
                    itemsIndexed(related) { index, item ->
                        CompactVideoRow(
                            video = item,
                            onClick = { onOpenVideo(item) },
                            focusRequester = if (index == 0) initial else null,
                        )
                    }
                }
                Panel.More -> {
                    val channelUrl = plan?.info?.uploaderUrl
                    val hasChapters = controller.chapters.isNotEmpty()
                    if (hasChapters) {
                        item { PanelItem("Kapitel", false, { onSwitch(Panel.Chapters) }, initial) }
                    }
                    item { PanelItem("Beschreibung", false, { onSwitch(Panel.Description) }, if (hasChapters) null else initial) }
                    val saved = video.copy(id = video.id.ifBlank { YouTubeRepo.videoIdOf(video.url) })
                    item {
                        val inLater = Store.inPlaylist(Store.LATER_ID, saved.id)
                        PanelItem(
                            if (inLater) "Aus „Später ansehen“ entfernen" else "Zu „Später ansehen“ hinzufügen",
                            inLater,
                            {
                                val added = Store.togglePlaylistVideo(Store.LATER_ID, saved)
                                controller.announce(if (added) "Zu „Später ansehen“ hinzugefügt" else "Aus „Später ansehen“ entfernt")
                            },
                            null,
                        )
                    }
                    item { PanelItem("Zu Playlist hinzufügen …", false, { onSwitch(Panel.Playlists) }, null) }
                    item {
                        PanelItem(
                            "Nur Ton",
                            controller.audioOnly,
                            { controller.enableAudioOnly(!controller.audioOnly) },
                            null,
                        )
                    }
                    if (pipSupported(pipContext)) {
                        item {
                            PanelItem(
                                "Bild im Bild",
                                false,
                                {
                                    if (enterPip(pipContext)) onClose()
                                    else controller.announce("Bild im Bild geht auf diesem Gerät nicht")
                                },
                                null,
                            )
                        }
                    }
                    item {
                        val names = listOf("Einpassen", "Zoom (zuschneiden)", "Strecken")
                        PanelItem(
                            "Bildformat: " + names[Store.aspectMode.coerceIn(0, 2)],
                            false,
                            { Store.setAspectMode((Store.aspectMode + 1) % 3) },
                            null,
                        )
                    }
                    comfortMoreItems(controller, playlistKey) { onSwitch(Panel.Audio) }
                    item {
                        PanelItem(
                            "Schlaf-Timer" + if (controller.sleepEndsAt > 0L) " · " + sleepText(controller.sleepLeftMs) else "",
                            controller.sleepEndsAt > 0L,
                            { onSwitch(Panel.Sleep) },
                            null,
                        )
                    }
                    if (PlayQueue.items.isNotEmpty()) {
                        item { PanelItem("Warteschlange (" + PlayQueue.items.size + ")", false, { onSwitch(Panel.Queue) }, null) }
                    }
                    item { PanelItem("Kommentare", false, { onSwitch(Panel.Comments) }, null) }
                    item { PanelItem("Statistik und Ladeprotokoll", false, { onSwitch(Panel.Info) }, null) }
                    if (!channelUrl.isNullOrBlank()) {
                        item { PanelItem("Zum Kanal", false, { onOpenChannel(channelUrl) }, null) }
                    }
                }
                Panel.Description -> {
                    item { PanelItem("Schließen", false, onClose, initial) }
                    val meta = voteLine(controller, plan)
                    val facts = buildList {
                        plan?.info?.uploaderName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        plan?.info?.textualUploadDate?.takeIf { it.isNotBlank() }?.let { add(it) }
                        if (meta.isNotEmpty()) add(meta)
                    }
                    if (facts.isNotEmpty()) item { DescriptionRow(facts.joinToString("\n")) }
                    val paragraphs = descriptionParagraphs(plan?.info)
                    if (paragraphs.isEmpty()) {
                        item {
                            Text(
                                "Zu diesem Video gibt es keine Beschreibung.",
                                style = Type.body,
                                color = Pal.TextDim,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    itemsIndexed(paragraphs) { _, text -> DescriptionRow(text) }
                }
                Panel.Queue -> {
                    item {
                        PanelItem(
                            "Warteschlange leeren",
                            false,
                            {
                                PlayQueue.clear()
                                onClose()
                            },
                            initial,
                        )
                    }
                    if (PlayQueue.items.isEmpty()) {
                        item {
                            Text(
                                "Die Warteschlange ist leer. Im Menü eines Videos (OK lange drücken) gibt es „Als Nächstes abspielen“.",
                                style = Type.body,
                                color = Pal.TextDim,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    itemsIndexed(PlayQueue.items.toList()) { _, item ->
                        PanelItem(
                            text = item.title,
                            selected = false,
                            onClick = {
                                onClose()
                                onOpenVideo(item)
                            },
                            focusRequester = null,
                        )
                    }
                }
                Panel.Comments -> {
                    item { PanelItem("Schließen", false, onClose, initial) }
                    if (comments.disabled) {
                        item {
                            Text(
                                "Die Kommentare sind für dieses Video ausgeschaltet.",
                                style = Type.body,
                                color = Pal.TextDim,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    itemsIndexed(comments.items) { _, comment -> CommentRow(comment) }
                    if (comments.loading) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().height(60.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spinner()
                            }
                        }
                    } else if (comments.failed) {
                        item {
                            PanelItem(
                                "Kommentare konnten nicht geladen werden – erneut versuchen",
                                false,
                                {
                                    comments.failed = false
                                    commentScope.launch {
                                        if (comments.items.isEmpty()) comments.loadFirst() else comments.loadMore()
                                    }
                                },
                                null,
                            )
                        }
                    } else if (comments.next != null) {
                        item {
                            PanelItem(
                                "Weitere Kommentare laden",
                                false,
                                { commentScope.launch { comments.loadMore() } },
                                null,
                            )
                        }
                    } else if (comments.items.isEmpty() && !comments.disabled) {
                        item {
                            Text(
                                "Noch keine Kommentare.",
                                style = Type.body,
                                color = Pal.TextDim,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
                Panel.Playlists -> {
                    val saved = video.copy(id = video.id.ifBlank { YouTubeRepo.videoIdOf(video.url) })
                    val all = Store.playlists.toList()
                    itemsIndexed(all) { index, playlist ->
                        val contained = playlist.videos.any { it.id == saved.id }
                        PanelItem(
                            text = playlist.name,
                            selected = contained,
                            onClick = {
                                val added = Store.togglePlaylistVideo(playlist.id, saved)
                                controller.announce(
                                    if (added) "Zu „${playlist.name}“ hinzugefügt" else "Aus „${playlist.name}“ entfernt",
                                )
                            },
                            focusRequester = if (index == 0) initial else null,
                        )
                    }
                    item {
                        PanelItem(
                            text = "+ Neue Playlist",
                            selected = false,
                            onClick = {
                                val created = Store.createPlaylist()
                                Store.togglePlaylistVideo(created.id, saved)
                                controller.announce("Zu „${created.name}“ hinzugefügt")
                            },
                            focusRequester = null,
                        )
                    }
                }
                Panel.Chapters -> {
                    val current = controller.currentChapter
                    itemsIndexed(controller.chapters) { index, chapter ->
                        ChapterRow(
                            chapter = chapter,
                            frames = plan?.previews,
                            current = chapter == current,
                            onClick = {
                                controller.seekTo(chapter.startMs)
                                onClose()
                            },
                            focusRequester = if (index == startIndex) initial else null,
                        )
                    }
                }
                Panel.Sleep -> {
                    itemsIndexed(sleepOptions) { index, minutes ->
                        PanelItem(
                            text = if (minutes == 0) "Aus" else "$minutes Minuten",
                            selected = minutes == 0 && controller.sleepEndsAt == 0L,
                            onClick = {
                                controller.setSleepTimer(minutes)
                                onClose()
                            },
                            focusRequester = if (index == 0) initial else null,
                        )
                    }
                    item {
                        Text(
                            "Hält die Wiedergabe nach der gewählten Zeit an.",
                            style = Type.meta,
                            color = Pal.TextDim,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                Panel.Info -> {
                    // Die Werte ändern sich laufend; das Lesen der Position löst die Aktualisierung aus.
                    val refresh = controller.positionMs
                    val lines = if (refresh >= 0L) controller.statsLines() else emptyList()
                    item { PanelItem("Schließen", false, onClose, initial) }
                    for ((name, value) in lines) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Text(name, style = Type.meta, color = Pal.TextDim, modifier = Modifier.width(120.dp))
                                Text(value, style = Type.meta, color = Pal.Text)
                            }
                        }
                    }
                    if (controller.diagnostics.isNotEmpty()) {
                        item {
                            Text(
                                "Ladeprotokoll",
                                style = Type.button,
                                color = Pal.Text,
                                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
                            )
                        }
                        for (line in controller.diagnostics) {
                            item { Text(line, style = Type.meta, color = Pal.TextDim) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PanelItem(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    Focusable(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.03f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x40FFFFFF) else Color(0x14FFFFFF))
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                style = Type.button,
                color = Pal.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) CheckGlyph(Color.White)
        }
    }
}

@Composable
private fun CheckGlyph(color: Color, modifier: Modifier = Modifier.size(18.dp)) {
    Canvas(modifier) {
        val stroke = 2.5.dp.toPx()
        drawLine(
            color,
            Offset(size.width * 0.15f, size.height * 0.55f),
            Offset(size.width * 0.40f, size.height * 0.80f),
            stroke,
            StrokeCap.Round,
        )
        drawLine(
            color,
            Offset(size.width * 0.40f, size.height * 0.80f),
            Offset(size.width * 0.85f, size.height * 0.22f),
            stroke,
            StrokeCap.Round,
        )
    }
}

// ---------- Nächstes Video ----------

@Composable
private fun NextUpCard(
    next: VideoItem,
    countdown: Int,
    focus: FocusRequester,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .width(340.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2212121))
            .padding(16.dp),
    ) {
        Text("Als Nächstes in $countdown s", style = Type.cardTitle, color = Pal.AccentSoft)
        Spacer(Modifier.height(10.dp))
        Thumb(
            next.thumbnail,
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp)),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            next.title,
            style = Type.cardTitle,
            color = Pal.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(next.channel, style = Type.meta, color = Pal.TextDim, maxLines = 1)
        Spacer(Modifier.height(12.dp))
        Row {
            NovaButton("Abspielen", onPlay, Modifier.focusRequester(focus), primary = true)
            Spacer(Modifier.width(8.dp))
            NovaButton("Abbrechen", onCancel)
        }
    }
}
