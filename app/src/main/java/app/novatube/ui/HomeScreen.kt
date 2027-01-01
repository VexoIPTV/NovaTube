package app.novatube.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import app.novatube.data.NewSubs
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.os.SystemClock
import app.novatube.data.Fmt
import app.novatube.data.HistoryEntry
import app.novatube.data.Personal
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Hält alles, was die Startseite beim Zurückkehren vom Player wiederherstellen muss:
 * Scrollstand, zuletzt fokussierte Karte und das große Hintergrundbild.
 */
class HomeViewModel : ViewModel() {

    private class Spec(val id: String, val title: String, val kiosk: String?, val query: String)

    data class RowState(
        val id: String,
        val title: String,
        val items: List<VideoItem>,
        val loading: Boolean,
    )

    private val specs = listOf(
        Spec("live", "Jetzt live", "live", "live stream"),
        Spec("music", "Musik", "trending_music", "neue musikvideos"),
        Spec("gaming", "Gaming", "trending_gaming", "gaming highlights"),
        Spec("movies", "Filme und Trailer", "trending_movies_and_shows", "film trailer deutsch"),
        Spec("news", "Nachrichten", null, "nachrichten aktuell"),
        Spec("tech", "Technik", null, "technik news"),
        Spec("doc", "Dokumentationen", null, "dokumentation deutsch"),
        Spec("comedy", "Comedy", null, "comedy deutsch"),
        Spec("sport", "Sport", null, "sport highlights"),
        Spec("food", "Kochen", null, "kochen rezepte"),
    )

    val rows = MutableStateFlow(specs.map { RowState(it.id, it.title, emptyList(), true) })

    /** Reihen, die aus dem Verlauf entstehen (leer, solange es keinen Verlauf gibt oder sie aus sind). */
    val personal = MutableStateFlow<List<RowState>>(emptyList())
    private var personalSig = ""
    private var personalAt = 0L
    private var personalJob: Job? = null
    var personalHandled = false
    var userMoved = false

    /** Das Video, das zuletzt in der großen Vorschau oben stand. */
    var heroLast: VideoItem? = null

    val listState = LazyListState()
    private val rowListStates = HashMap<String, LazyListState>()

    var lastRowId: String? = null
    var lastCol: Int = 0
    var lastHero: VideoItem? = null

    private var generation = 0

    init {
        reload()
    }

    fun rowListState(id: String): LazyListState = rowListStates.getOrPut(id) { LazyListState() }

    /** Aktualisiert die Verlaufs-Reihen, wenn sich der Verlauf geändert hat (höchstens alle 30 Minuten sonst). */
    fun refreshPersonal(history: List<HistoryEntry>) {
        if (!Store.personalHome || history.isEmpty()) {
            personalJob?.cancel()
            personalSig = ""
            if (personal.value.isNotEmpty()) personal.value = emptyList()
            return
        }
        val sig = Personal.signature(history)
        val now = SystemClock.elapsedRealtime()
        if (sig == personalSig && now - personalAt < 30 * 60_000L) return
        personalSig = sig
        personalAt = now
        personalJob?.cancel()
        personalJob = viewModelScope.launch {
            val built = try {
                Personal.build(history)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList<Personal.Row>()
            }
            if (built.isEmpty()) {
                // Nichts bekommen (z. B. kein Netz): alte Reihen behalten und beim nächsten Mal erneut versuchen.
                personalSig = ""
            } else {
                personal.value = built.map { RowState(it.id, it.title, it.items, false) }
            }
        }
    }

    fun reload() {
        generation++
        val current = generation
        rows.value = specs.map { RowState(it.id, it.title, emptyList(), true) }
        specs.forEach { spec ->
            viewModelScope.launch {
                val items = loadSpec(spec)
                if (current == generation) {
                    rows.update { list ->
                        list.map { r -> if (r.id == spec.id) r.copy(items = items, loading = false) else r }
                    }
                }
            }
        }
    }

    private suspend fun loadSpec(spec: Spec): List<VideoItem> {
        var base: List<VideoItem> = emptyList()
        if (spec.kiosk != null) {
            base = try {
                YouTubeRepo.kiosk(spec.kiosk)
            } catch (e: Exception) {
                emptyList()
            }
        }
        if (base.size < 4) {
            base = try {
                YouTubeRepo.searchVideos(spec.query)
            } catch (e: Exception) {
                base
            }
        }
        return base.filter { !it.isShort }.distinctBy { it.id }.take(24)
    }
}

private class HomeRow(
    val id: String,
    val title: String,
    val items: List<VideoItem>,
    val loading: Boolean,
    val progress: Map<String, Float>,
)

@Composable
fun HomeScreen(vm: HomeViewModel, onOpenVideo: (VideoItem) -> Unit) {
    val rowStates by vm.rows.collectAsState()
    val resume = Store.history.filter { it.canResume }
    val personalRows by vm.personal.collectAsState()
    val historyNow = Store.history.toList()
    val personalOn = Store.personalHome
    LaunchedEffect(personalOn, historyNow.take(8).map { it.video.id }) {
        vm.refreshPersonal(historyNow)
    }

    val rows = ArrayList<HomeRow>()
    if (resume.isNotEmpty()) {
        rows.add(
            HomeRow(
                id = "resume",
                title = "Weiter ansehen",
                items = resume.map { it.video },
                loading = false,
                progress = resume.associate { it.video.id to it.progress },
            ),
        )
    }
    if (personalOn) {
        personalRows.forEach { r ->
            if (r.items.isNotEmpty()) rows.add(HomeRow(r.id, r.title, r.items, false, emptyMap()))
        }
    }
    rowStates.forEach { r ->
        if (r.loading || r.items.isNotEmpty()) {
            rows.add(HomeRow(r.id, r.title, r.items, r.loading, emptyMap()))
        }
    }

    // Hinweis auf neue Abo-Videos: erst nach dem Start prüfen, damit die Startseite nicht gebremst wird.
    LaunchedEffect(Store.subs.size) {
        delay(4_000)
        NewSubs.check()
    }

    val allDone = rowStates.none { it.loading }
    val anyItems = rowStates.any { it.items.isNotEmpty() }
    // Kommt das Netz nach einem Ausfall zurück, während die Startseite leer ist, lädt sie von selbst neu.
    OnNetworkBack(active = allDone && !anyItems) { vm.reload() }
    if (allDone && !anyItems && resume.isEmpty()) {
        ErrorState(
            message = "Es konnten keine Inhalte geladen werden. Bitte die Internetverbindung prüfen.",
            onRetry = { vm.reload() },
        )
    } else {
        HomeContent(vm = vm, rows = rows, onOpenVideo = onOpenVideo)
    }
}

@Composable
private fun HomeContent(vm: HomeViewModel, rows: List<HomeRow>, onOpenVideo: (VideoItem) -> Unit) {
    // ---------- Fokus nach dem Zurückkehren wiederherstellen ----------
    val restoreRequester = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }
    var restoreTick by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_VARIABLE")
    val tick = restoreTick
    val firstLoadedId = rows.firstOrNull { !it.loading && it.items.isNotEmpty() }?.id
    val targetRowId = vm.lastRowId?.takeIf { id -> rows.any { it.id == id && !it.loading } } ?: firstLoadedId
    val targetCol = if (targetRowId != null && targetRowId == vm.lastRowId) vm.lastCol else 0

    LaunchedEffect(firstLoadedId) {
        if (firstLoadedId == null || focusedOnce) return@LaunchedEffect
        val index = rows.indexOfFirst { it.id == targetRowId }
        if (index >= 0) {
            try {
                vm.listState.scrollToItem(index)
            } catch (e: Exception) {
                // egal, der Fokusversuch unten läuft trotzdem
            }
        }
        var tries = 0
        while (!focusedOnce && tries < 25) {
            delay(80)
            try {
                restoreRequester.requestFocus()
            } catch (e: Exception) {
                // Karte ist noch nicht im Baum, nächster Versuch
            }
            tries++
        }
    }

    // Kommen die Verlaufs-Reihen erst nach dem Start dazu und der Nutzer hat noch nichts angesteuert,
    // springt der Fokus nach oben dorthin, statt auf einer allgemeinen Reihe zu bleiben.
    val personalFirst = rows.firstOrNull { it.id.startsWith("p-") }?.id
    LaunchedEffect(personalFirst) {
        if (personalFirst == null || vm.personalHandled) return@LaunchedEffect
        vm.personalHandled = true
        if (!focusedOnce || vm.userMoved || vm.lastRowId == "resume") return@LaunchedEffect
        vm.lastRowId = personalFirst
        vm.lastCol = 0
        focusedOnce = false
        restoreTick += 1
        val index = rows.indexOfFirst { it.id == personalFirst }
        try {
            vm.listState.scrollToItem(index.coerceAtLeast(0))
        } catch (e: Exception) {
            // egal
        }
        var tries = 0
        while (!focusedOnce && tries < 25) {
            delay(80)
            try {
                restoreRequester.requestFocus()
            } catch (e: Exception) {
                // Karte ist noch nicht im Baum
            }
            tries++
        }
    }

    // Große Vorschau oben: zeigt Bild, Titel und Infos des Videos, auf dem gerade der Fokus liegt.
    // Die beiden Zustände werden nur im Kopfbereich selbst gelesen, nicht hier: Sonst würde bei jedem Schritt mit der
    // Fernbedienung die ganze Startseite samt allen sichtbaren Karten neu berechnet.
    val heroTarget = remember { mutableStateOf(vm.heroLast) }
    val hero = remember { mutableStateOf(vm.heroLast) }
    LaunchedEffect(Unit) {
        snapshotFlow { heroTarget.value }.collectLatest { target ->
            if (target == null || target.id == hero.value?.id) return@collectLatest
            delay(140)
            hero.value = target
            vm.heroLast = target
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        HeroHeader(hero)
        LazyColumn(
            state = vm.listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 40.dp),
        ) {
            itemsIndexed(rows, key = { _, r -> r.id }) { _, row ->
                RowSection(
                    row = row,
                    vm = vm,
                    targetRowId = targetRowId,
                    targetCol = targetCol,
                    restoreRequester = restoreRequester,
                    onFocused = {
                        if (focusedOnce) vm.userMoved = true
                        focusedOnce = true
                    },
                    onHero = { heroTarget.value = it },
                    onOpen = onOpenVideo,
                    // Neu dazukommende Reihen blenden ein, statt hereinzuspringen.
                    modifier = Modifier.animateItem(fadeInSpec = Motion.tweenOrNull(360, Motion.decelerate), placementSpec = null, fadeOutSpec = null),
                )
            }
        }
    }
    val fresh = NewSubs.count
    if (fresh > 0) {
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0x99000000))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Pal.Accent))
            Spacer(Modifier.width(8.dp))
            Text(
                if (fresh == 1) "1 neues Video in deinen Abos" else "$fresh neue Videos in deinen Abos",
                style = Type.meta,
                color = Pal.Text,
                maxLines = 1,
            )
        }
    }
    }
}

private val HeroHeight = 112.dp

/** Kopfbereich der Startseite: Titelbild rechts (läuft nach links aus) und Titel mit Infos links. */
@Composable
private fun HeroHeader(heroState: State<VideoItem?>) {
    val hero = heroState.value
    Box(
        Modifier
            .fillMaxWidth()
            .height(HeroHeight),
    ) {
        Crossfade(
            targetState = hero?.thumbnail,
            animationSpec = Motion.tween(400),
            label = "heroImage",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .fillMaxWidth(0.55f),
        ) { url ->
            if (url != null) {
                Box(Modifier.fillMaxSize()) {
                    Thumb(url, Modifier.fillMaxSize())
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    0f to Pal.Bg,
                                    0.5f to Pal.Bg.copy(alpha = 0.55f),
                                    1f to Pal.Bg.copy(alpha = 0.15f),
                                ),
                            ),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.35f to Color.Transparent,
                                    1f to Pal.Bg,
                                ),
                            ),
                    )
                }
            }
        }
        Crossfade(
            targetState = hero,
            animationSpec = Motion.tween(220),
            label = "heroText",
            modifier = Modifier.fillMaxSize(),
        ) { video ->
            if (video != null) {
                Column(
                    Modifier
                        .padding(start = 92.dp, end = 320.dp, top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        video.title,
                        style = Type.screenTitle,
                        color = Pal.Text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (video.isLive) LiveBadge()
                        val duration = if (video.isLive) "" else Fmt.duration(video.durationSec)
                        Text(
                            listOf(Fmt.videoMeta(video), duration).filter { it.isNotBlank() }.joinToString(" • "),
                            style = Type.body,
                            color = Pal.TextDim,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowSection(
    row: HomeRow,
    vm: HomeViewModel,
    targetRowId: String?,
    targetCol: Int,
    restoreRequester: FocusRequester,
    onFocused: () -> Unit,
    onHero: (VideoItem) -> Unit,
    onOpen: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowScroll = rememberTvScrollSpec(lead = 92.dp, peek = 64.dp)
    Column(modifier.padding(bottom = 6.dp)) {
        Text(
            row.title,
            style = Type.rowTitle,
            color = Pal.Text,
            modifier = Modifier.padding(start = 92.dp, bottom = 6.dp),
        )
        if (row.loading) {
            Row(
                Modifier.padding(start = 92.dp, top = 12.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                repeat(4) {
                    Skeleton(Modifier.width(236.dp).aspectRatio(16f / 9f))
                }
            }
        } else {
            // Reihen gleiten sanft und lassen rechts schon ein Stück der nächsten Karte sehen.
            CompositionLocalProvider(LocalBringIntoViewSpec provides rowScroll) {
            LazyRow(
                state = vm.rowListState(row.id),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 92.dp, end = 40.dp, top = 12.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(row.items, key = { _, v -> v.id }) { index, video ->
                    val isTarget = row.id == targetRowId && index == targetCol
                    VideoCard(
                        video = video,
                        onClick = { onOpen(video) },
                        modifier = Modifier.width(236.dp),
                        progress = row.progress[video.id] ?: 0f,
                        focusRequester = if (isTarget) restoreRequester else null,
                        onFocusChange = { focused ->
                            if (focused) {
                                vm.lastRowId = row.id
                                vm.lastCol = index
                                onHero(video)
                                onFocused()
                            }
                        },
                    )
                }
            }
            }
        }
    }
}
