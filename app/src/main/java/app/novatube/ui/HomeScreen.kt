package app.novatube.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import app.novatube.data.Fmt
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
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
    rowStates.forEach { r ->
        if (r.loading || r.items.isNotEmpty()) {
            rows.add(HomeRow(r.id, r.title, r.items, r.loading, emptyMap()))
        }
    }

    val allDone = rowStates.none { it.loading }
    val anyItems = rowStates.any { it.items.isNotEmpty() }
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
    // ---------- Held-Bereich (folgt dem Fokus) ----------
    var heroCandidate by remember { mutableStateOf(vm.lastHero) }
    var hero by remember { mutableStateOf(vm.lastHero) }
    LaunchedEffect(heroCandidate) {
        val c = heroCandidate
        if (c != null && c != hero) {
            delay(200)
            hero = c
            vm.lastHero = c
        }
    }
    val firstItem = rows.firstOrNull { it.items.isNotEmpty() }?.items?.firstOrNull()
    val shown = hero ?: firstItem

    // ---------- Fokus nach dem Zurückkehren wiederherstellen ----------
    val restoreRequester = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }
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

    Box(Modifier.fillMaxSize()) {
        Backdrop(shown)
        Column(Modifier.fillMaxSize()) {
            HeroInfo(
                video = shown,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .padding(start = 92.dp, end = 40.dp, top = 30.dp),
            )
            LazyColumn(
                state = vm.listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 4.dp, bottom = 40.dp),
            ) {
                itemsIndexed(rows, key = { _, r -> r.id }) { _, row ->
                    RowSection(
                        row = row,
                        vm = vm,
                        targetRowId = targetRowId,
                        targetCol = targetCol,
                        restoreRequester = restoreRequester,
                        onHover = { heroCandidate = it },
                        onFocused = { focusedOnce = true },
                        onOpen = onOpenVideo,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowSection(
    row: HomeRow,
    vm: HomeViewModel,
    targetRowId: String?,
    targetCol: Int,
    restoreRequester: FocusRequester,
    onHover: (VideoItem) -> Unit,
    onFocused: () -> Unit,
    onOpen: (VideoItem) -> Unit,
) {
    Column(Modifier.padding(bottom = 6.dp)) {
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
                    Skeleton(Modifier.width(220.dp).aspectRatio(16f / 9f))
                }
            }
        } else {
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
                        modifier = Modifier.width(220.dp),
                        progress = row.progress[video.id] ?: 0f,
                        focusRequester = if (isTarget) restoreRequester else null,
                        onFocusChange = { focused ->
                            if (focused) {
                                vm.lastRowId = row.id
                                vm.lastCol = index
                                onHover(video)
                                onFocused()
                            }
                        },
                    )
                }
            }
        }
    }
}

/** Großes Hintergrundbild oben rechts, das mit dem Fokus wechselt und weich ausläuft. */
@Composable
private fun Backdrop(video: VideoItem?) {
    Box(Modifier.fillMaxSize()) {
        Crossfade(
            targetState = video,
            animationSpec = tween(600),
            label = "backdrop",
        ) { v ->
            Box(Modifier.fillMaxSize()) {
                if (v != null) {
                    BackdropImage(
                        video = v,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .fillMaxWidth(0.74f)
                            .fillMaxHeight(0.68f),
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Pal.Bg,
                        0.36f to Pal.Bg.copy(alpha = 0.92f),
                        0.72f to Pal.Bg.copy(alpha = 0.30f),
                        1f to Color.Transparent,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.42f to Color.Transparent,
                        0.70f to Pal.Bg,
                        1f to Pal.Bg,
                    ),
                ),
        )
    }
}

@Composable
private fun BackdropImage(video: VideoItem, modifier: Modifier) {
    val context = LocalContext.current
    var useFallback by remember(video.id) { mutableStateOf(false) }
    val model: Any? = if (useFallback || video.id.isBlank()) {
        video.thumbnail
    } else {
        "https://i.ytimg.com/vi/${video.id}/maxresdefault.jpg"
    }
    AsyncImage(
        model = ImageRequest.Builder(context).data(model).crossfade(true).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        onError = { useFallback = true },
    )
}

@Composable
private fun HeroInfo(video: VideoItem?, modifier: Modifier) {
    Crossfade(
        targetState = video,
        modifier = modifier,
        animationSpec = tween(350),
        label = "heroInfo",
    ) { v ->
        if (v != null) {
            Column(Modifier.fillMaxWidth(0.52f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (v.isLive) {
                        LiveBadge()
                    } else if (v.durationSec > 0) {
                        DurationBadge(Fmt.duration(v.durationSec))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    v.title,
                    style = Type.hero,
                    color = Pal.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    Fmt.videoMeta(v),
                    style = Type.body,
                    color = Pal.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
