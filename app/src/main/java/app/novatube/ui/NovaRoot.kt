package app.novatube.ui

import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.ExperimentalComposeUiApi
import android.os.SystemClock
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import app.novatube.data.Breakage
import app.novatube.data.CheckCooldown
import app.novatube.data.StartGuard
import app.novatube.data.StartGuardRules
import app.novatube.data.Store
import app.novatube.data.WatchNext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.FlowPreview
import androidx.compose.runtime.snapshotFlow
import android.app.Activity
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import app.novatube.data.Profiles
import app.novatube.data.SearchKind
import app.novatube.data.Updater
import app.novatube.data.YouTubeRepo
import app.novatube.remote.RemoteBus
import app.novatube.remote.RemoteServer
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import app.novatube.data.VideoItem

sealed interface Route {
    /** Eindeutige Kennung des Eintrags im Stapel (die Hauptansicht bleibt beim Tab-Wechsel dieselbe). */
    val uid: Long

    data class Main(val tab: Tab) : Route {
        override val uid: Long get() = 0L
    }

    data class Channel(val url: String, override val uid: Long = nextRouteUid()) : Route
    data class Watch(
        val video: VideoItem,
        val queue: List<VideoItem>? = null,
        override val uid: Long = nextRouteUid(),
    ) : Route

    data class Playlist(val ref: PlaylistRef, override val uid: Long = nextRouteUid()) : Route
}

private var routeUidCounter = 1L
private fun nextRouteUid(): Long = routeUidCounter++

/** Eine Ebene im Navigationsstapel: aktiv sichtbar und bedienbar, sonst unsichtbar mit gemerktem Fokus. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RouteLayer(
    active: Boolean,
    fade: Boolean,
    inset: Dp = 0.dp,
    hideDelayMs: Long = 0L,
    content: @Composable () -> Unit,
) {
    val memory = remember { FocusMemory() }
    var wasCovered by remember { mutableStateOf(false) }
    // Neue und wieder aufgedeckte Bildschirme blenden ein, neue steigen dabei leicht von unten auf.
    // Videos nicht: Die Videofläche verträgt keine Überblendung.
    // Bei „Reduziert“ ohne Aufsteigen, bei „Aus“ sofort da.
    val visibility = remember { Animatable(if (fade && Motion.enabled) 0f else 1f) }
    val rise = remember { Animatable(if (fade && Motion.rise) 0f else 1f) }
    LaunchedEffect(active) {
        if (!active) {
            wasCovered = true
            // Öffnet sich darüber ein Video, bleibt die Ebene noch kurz sichtbar: Der schwarze Vorhang des Players
            // blendet darüber ein, danach wird sie ausgeblendet. Den Fokus verliert sie sofort.
            if (hideDelayMs > 0L) delay(hideDelayMs)
            visibility.snapTo(0f)
            rise.snapTo(1f)
        } else {
            val returning = wasCovered
            if (returning) {
                wasCovered = false
                // Den Fokus sofort zurückholen, nicht erst nach dem Einblenden.
                launch {
                    delay(40)
                    memory.restore()
                }
            }
            if (!fade || !Motion.enabled) {
                visibility.snapTo(1f)
                rise.snapTo(1f)
            } else if (returning) {
                rise.snapTo(1f)
                visibility.animateTo(1f, Motion.tween(260, Motion.decelerate))
            } else {
                coroutineScope {
                    if (Motion.rise) {
                        launch { rise.animateTo(1f, Motion.tween(420, Motion.decelerate)) }
                    } else {
                        rise.snapTo(1f)
                    }
                    visibility.animateTo(1f, Motion.tween(300, Motion.decelerate))
                }
            }
        }
    }
    val scrollSpec = rememberTvScrollSpec(lead = 56.dp, peek = 40.dp)
    CompositionLocalProvider(
        LocalFocusMemory provides memory,
        LocalBringIntoViewSpec provides scrollSpec,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = visibility.value
                    translationY = (1f - rise.value) * 28.dp.toPx()
                    // Nur die Deckkraft ändern, ohne die ganze Ebene in einen Zwischenspeicher zu zeichnen.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .then(if (active) Modifier else Modifier.focusProperties { canFocus = false })
                // Randabstand für Fernseher mit Overscan (der Hintergrund bleibt vollflächig).
                .padding(inset),
        ) {
            content()
        }
    }
}

/** Inhalt eines Reiters: blendet beim Wechsel ein und steigt leicht auf. */
@Composable
private fun TabEnter(tab: Tab, content: @Composable () -> Unit) {
    key(tab) {
        val progress = remember { Animatable(if (Motion.enabled) 0f else 1f) }
        LaunchedEffect(Unit) { progress.animateTo(1f, Motion.tween(340, Motion.decelerate)) }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = progress.value
                    translationY = if (Motion.rise) (1f - progress.value) * 18.dp.toPx() else 0f
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) {
            content()
        }
    }
}

/** Oberste Ebene: zuerst die Profilauswahl (falls nötig), beim ersten Start der Einrichtungs-Assistent, dann die App. */
@Composable
fun NovaRoot() {
    if (Profiles.picking) {
        ProfilePicker(canCancel = Profiles.cancelable, onDone = {})
    } else if (!Store.onboardingDone) {
        Onboarding()
    } else {
        NovaMain()
    }
}

@OptIn(FlowPreview::class, ExperimentalComposeUiApi::class)
@Composable
private fun NovaMain() {
    val activity = LocalContext.current as? Activity
    val stack = remember { mutableStateListOf<Route>(Route.Main(Tab.Home)) }

    // Je Profil eigene Daten: beim Wechsel entstehen neue Zustände statt der alten.
    val pid = Profiles.activeId
    val homeVm: HomeViewModel = viewModel(key = "home-$pid")
    val searchVm: SearchViewModel = viewModel(key = "search-$pid")
    val subsVm: SubsViewModel = viewModel(key = "subs-$pid")

    val current = stack.last()
    val context = LocalContext.current

    // Ruckel-Messung: Name des Bildschirms, der gerade oben liegt (Anzeige im Fehlerprotokoll).
    LaunchedEffect(current) {
        JankMeter.screen = when (current) {
            is Route.Main -> current.tab.title
            is Route.Channel -> "Kanal"
            is Route.Watch -> "Video"
            is Route.Playlist -> "Einzelne Playlist"
            else -> "Sonstiges"
        }
    }

    // Beim Start: Handy-Fernbedienung (falls an) starten und leise nach einem Update schauen.
    LaunchedEffect(Unit) {
        RemoteServer.sync()
        Updater.check(context, silent = true)
    }

    // Läuft die App 20 Sekunden, gilt der Start als gelungen (sonst zählt er für den sicheren Start).
    LaunchedEffect(Unit) {
        delay(StartGuardRules.STABLE_AFTER_MS)
        StartGuard.markStable()
    }

    // Passt YouTubes Antwort nicht mehr zum Extraktor, gibt es oft schon ein Update: höchstens alle 30 Minuten nachsehen.
    val updateCooldown = remember { CheckCooldown(30 * 60 * 1000L) }
    LaunchedEffect(Breakage.count) {
        if (Breakage.count > 0 && updateCooldown.due(System.currentTimeMillis())) {
            Updater.check(context, silent = true)
        }
    }

    // „Weiterschauen“ auf dem Startbildschirm des Fernsehers aktuell halten (leicht verzögert, nicht bei jedem Schritt).
    LaunchedEffect(pid) {
        snapshotFlow { Store.watchNext to Store.history.toList() }
            .debounce(3000)
            .collect { (enabled, list) ->
                withContext(Dispatchers.IO) { WatchNext.sync(context.applicationContext, list, enabled) }
            }
    }

    /**
     * Öffnet ein Video. Mit [queue] wird eine Abspielliste mitgegeben (Playlist); ohne sie bleibt eine
     * laufende Liste bestehen, solange das neue Video darin vorkommt.
     */
    fun openVideo(video: VideoItem, queue: List<VideoItem>? = null) {
        val top = stack.last()
        val kept = if (queue == null && top is Route.Watch) {
            top.queue?.takeIf { list -> list.any { it.id == video.id } }
        } else {
            queue
        }
        if (top is Route.Watch) {
            stack[stack.lastIndex] = Route.Watch(video, kept)
        } else {
            stack.add(Route.Watch(video, kept))
        }
    }

    // Befehle vom Handy (Link abspielen, suchen).
    LaunchedEffect(Unit) {
        RemoteBus.commands.collect { command ->
            when (command) {
                is RemoteBus.Command.Search -> {
                    stack.clear()
                    stack.add(Route.Main(Tab.Search))
                    searchVm.submit(command.query, SearchKind.VIDEOS)
                }
                is RemoteBus.Command.Open -> {
                    val url = "https://www.youtube.com/watch?v=" + command.videoId
                    val item = try {
                        YouTubeRepo.videoFromInfo(YouTubeRepo.streamInfo(url))
                    } catch (e: Exception) {
                        VideoItem(
                            url = url,
                            id = command.videoId,
                            title = "Video",
                            channel = "",
                            channelUrl = null,
                            thumbnail = "https://i.ytimg.com/vi/" + command.videoId + "/hqdefault.jpg",
                            durationSec = 0L,
                            views = -1L,
                            uploaded = null,
                            isLive = false,
                            isShort = false,
                        )
                    }
                    openVideo(item)
                }
            }
        }
    }

    // Link vom Startbildschirm (oder von außen): das Video öffnen, sobald die Oberfläche bereit ist.
    val pending = RemoteBus.pendingOpen
    LaunchedEffect(pending) {
        if (pending != null) {
            RemoteBus.pendingOpen = null
            RemoteBus.commands.emit(RemoteBus.Command.Open(pending))
        }
    }

    fun openChannel(url: String) {
        stack.add(Route.Channel(url))
    }

    fun openLocalPlaylist(id: String) {
        stack.add(Route.Playlist(PlaylistRef.Local(id)))
    }

    fun openRemotePlaylist(url: String) {
        stack.add(Route.Playlist(PlaylistRef.Remote(url)))
    }

    // „Nochmal Zurück zum Beenden“: Auf der Startseite zeigt das erste Zurück einen Hinweis,
    // erst das zweite Zurück innerhalb von 2,5 Sekunden beendet die App (abschaltbar in den Einstellungen).
    var exitHintAt by remember { mutableLongStateOf(ExitConfirm.NONE) }
    LaunchedEffect(exitHintAt) {
        if (exitHintAt != ExitConfirm.NONE) {
            delay(ExitConfirm.WINDOW_MS)
            exitHintAt = ExitConfirm.NONE
        }
    }
    // Wer zwischendurch woanders hingeht, fängt beim nächsten Zurück wieder von vorn an.
    LaunchedEffect(stack.size, current) { exitHintAt = ExitConfirm.NONE }

    BackHandler {
        val top = stack.last()
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else if (top is Route.Main && top.tab != Tab.Home) {
            stack[0] = Route.Main(Tab.Home)
        } else if (Store.confirmExit) {
            val now = SystemClock.uptimeMillis()
            if (ExitConfirm.isConfirmed(exitHintAt, now)) {
                activity?.finish()
            } else {
                exitHintAt = now
            }
        } else {
            activity?.finish()
        }
    }

    // Randabstand für Fernseher mit Overscan (gilt nicht im Player: Das Video füllt weiter alles).
    val overscan = rememberOverscanPadding()

    // Hält man eine Pfeiltaste, kommen die Wiederholungen oft schneller, als der Fernseher die Bewegung zeichnen kann.
    // Außerhalb des Players werden sie auf etwa alle 90 ms begrenzt, damit der Fokus gleichmäßig läuft statt zu springen.
    val lastMove = remember { LongArray(1) }
    val contentEntry = remember { FocusRequester() }
    CompositionLocalProvider(LocalOpenChannel provides { url: String -> openChannel(url) }) {
    Box(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (current is Route.Watch || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val code = e.nativeKeyEvent.keyCode
                // Mikrofon- oder Suchtaste der Fernbedienung (wenn sie bei der App ankommt): Suche mit Spracheingabe.
                if ((code == AndroidKeyEvent.KEYCODE_SEARCH || code == AndroidKeyEvent.KEYCODE_VOICE_ASSIST) &&
                    e.nativeKeyEvent.repeatCount == 0
                ) {
                    val onSearch = (current as? Route.Main)?.tab == Tab.Search
                    if (!onSearch) {
                        stack.clear()
                        stack.add(Route.Main(Tab.Search))
                    }
                    searchVm.voiceRequest += 1
                    return@onPreviewKeyEvent true
                }
                val arrow = code == AndroidKeyEvent.KEYCODE_DPAD_UP || code == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                    code == AndroidKeyEvent.KEYCODE_DPAD_LEFT || code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT
                if (!arrow) return@onPreviewKeyEvent false
                val now = SystemClock.uptimeMillis()
                if (e.nativeKeyEvent.repeatCount > 0 && now - lastMove[0] < 90L) {
                    true
                } else {
                    lastMove[0] = now
                    false
                }
            },
    ) {
        Aurora()
        // Der oberste Eintrag wird gezeichnet. Darunter bleiben die nächsten zwei (außer Videos) im Speicher, nur
        // unsichtbar und ohne Fokus, damit Scroll-Position und Auswahl beim Zurückgehen erhalten bleiben.
        val topIndex = stack.lastIndex
        for (index in stack.indices) {
            val route = stack[index]
            val active = index == topIndex
            if (!active && (route is Route.Watch || topIndex - index > 2)) continue
            key(route.uid) {
                RouteLayer(
                    active,
                    fade = route !is Route.Watch,
                    inset = if (route is Route.Watch) 0.dp else overscan,
                    hideDelayMs = if (!active && stack[topIndex] is Route.Watch) Motion.watchEntryHoldMs() else 0L,
                ) {
        when (route) {
            is Route.Main -> {
                Box(Modifier.fillMaxSize()) {
                    // Einstiegspunkt für „Rechts“ aus der Seitenleiste: springt in den Inhalt, am liebsten dorthin,
                    // wo der Fokus zuletzt war.
                    Box(Modifier.fillMaxSize().focusRequester(contentEntry).focusRestorer()) {
                    TabEnter(route.tab) {
                    when (route.tab) {
                        Tab.Home -> HomeScreen(vm = homeVm, onOpenVideo = { openVideo(it) })
                        Tab.Search -> SearchScreen(
                            vm = searchVm,
                            onOpenVideo = { openVideo(it) },
                            onOpenChannel = { openChannel(it.url) },
                            onOpenPlaylist = { openRemotePlaylist(it.url) },
                        )
                        Tab.Subs -> SubsScreen(
                            vm = subsVm,
                            onOpenVideo = { openVideo(it) },
                            onOpenChannel = { openChannel(it.url) },
                        )
                        Tab.Playlists -> PlaylistsScreen(
                            onOpenPlaylist = { openLocalPlaylist(it) },
                            onPlayQueue = { list -> list.firstOrNull()?.let { openVideo(it, list) } },
                        )
                        Tab.History -> HistoryScreen(onOpenVideo = { openVideo(it) })
                        Tab.Settings -> SettingsScreen()
                    }
                    }
                    }
                    Sidebar(
                        onEnterContent = {
                            try {
                                contentEntry.requestFocus()
                            } catch (e: Exception) {
                                false
                            }
                        },
                        selected = route.tab,
                        onSelect = { tab ->
                            if (tab != route.tab) {
                                stack.clear()
                                stack.add(Route.Main(tab))
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
            }
            is Route.Channel -> {
                key(route.url) {
                    val channelVm: ChannelViewModel = viewModel(
                        key = "channel:" + route.url,
                        factory = ChannelViewModelFactory(route.url),
                    )
                    ChannelScreen(
                        vm = channelVm,
                        onOpenVideo = { openVideo(it) },
                        onOpenPlaylist = { openRemotePlaylist(it.url) },
                    )
                }
            }
            is Route.Playlist -> {
                when (val ref = route.ref) {
                    is PlaylistRef.Local -> key(ref.id) {
                        LocalPlaylistScreen(
                            id = ref.id,
                            onOpenVideo = { video, list -> openVideo(video, list) },
                            onGone = {
                                if (stack.size > 1) stack.removeAt(stack.lastIndex)
                            },
                        )
                    }
                    is PlaylistRef.Remote -> key(ref.url) {
                        val vm: RemotePlaylistViewModel = viewModel(
                            key = "playlist:" + ref.url,
                            factory = RemotePlaylistViewModelFactory(ref.url),
                        )
                        RemotePlaylistScreen(
                            vm = vm,
                            onOpenVideo = { video, list -> openVideo(video, list) },
                        )
                    }
                }
            }
            is Route.Watch -> {
                key(route.video.url) {
                    WatchScreen(
                        video = route.video,
                        queue = route.queue,
                        onBack = {
                            if (stack.size > 1) stack.removeAt(stack.lastIndex)
                        },
                        onOpenVideo = { openVideo(it) },
                        onOpenChannel = { openChannel(it) },
                    )
                }
            }
        }
                }
            }
        }

        // Übergang „Karte wächst zum Video“: ganz oben über allen Ebenen.
        HeroOverlay(watching = current is Route.Watch)

        val update = Updater.available
        if (update != null && Updater.announce && current is Route.Main) {
            UpdateBanner(update.versionName, Modifier.align(Alignment.TopEnd).padding(overscan))
        }

        ExitHint(
            visible = exitHintAt != ExitConfirm.NONE && current is Route.Main,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = overscan + 36.dp),
        )

        StartNotice(Modifier.align(Alignment.BottomCenter).padding(start = 80.dp, end = 80.dp, bottom = overscan + 100.dp))
    }
    }
}

/** Kurzer Hinweis oben rechts, dass eine neue Version bereitsteht (verschwindet von selbst). */
@Composable
private fun UpdateBanner(versionName: String, modifier: Modifier = Modifier) {
    LaunchedEffect(versionName) {
        delay(9000)
        Updater.announce = false
    }
    Text(
        "Update " + versionName + " verfügbar – Einstellungen öffnen",
        style = Type.meta,
        color = Pal.Text,
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(50))
            .background(Pal.Accent)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}
