package app.novatube.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.novatube.data.ChannelItem
import app.novatube.data.Entry
import app.novatube.data.PlaylistItem
import app.novatube.data.SearchKind
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page

class SearchViewModel : ViewModel() {
    var query by mutableStateOf("")
    var kind by mutableStateOf(SearchKind.VIDEOS)
    val results = mutableStateListOf<Entry>()
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var searched by mutableStateOf(false)
    var suggestions by mutableStateOf<List<String>>(emptyList())

    /** Zähler: die Mikrofontaste der Fernbedienung zählt hoch, die Suche startet dann die Spracheingabe. */
    var voiceRequest by mutableStateOf(0)
    var voiceHandled = 0

    val gridState = LazyGridState()
    var lastIndex: Int = 0

    private var next: Page? = null
    private var job: Job? = null
    private var suggestJob: Job? = null
    private var activeQuery = ""

    fun onQueryChange(text: String) {
        query = text
        suggestJob?.cancel()
        if (text.isBlank()) {
            suggestions = emptyList()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(250)
            suggestions = YouTubeRepo.suggestions(text)
        }
    }

    fun submit(text: String = query, searchKind: SearchKind = kind) {
        val q = text.trim()
        if (q.isEmpty()) return
        query = q
        kind = searchKind
        Store.addSearch(q)
        suggestJob?.cancel()
        suggestions = emptyList()
        job?.cancel()
        activeQuery = q
        loading = true
        loadingMore = false
        error = null
        searched = true
        results.clear()
        next = null
        lastIndex = 0
        job = viewModelScope.launch {
            try {
                val page = YouTubeRepo.search(q, searchKind)
                results.addAll(page.items)
                next = page.next
                loading = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = YouTubeRepo.friendlyError(e)
                loading = false
            }
        }
    }

    fun loadMore() {
        val page = next ?: return
        if (loading || loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val more = YouTubeRepo.searchMore(activeQuery, kind, page)
                results.addAll(more.items)
                next = more.next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                next = null
            }
            loadingMore = false
        }
    }
}

@Composable
fun SearchScreen(
    vm: SearchViewModel,
    onOpenVideo: (VideoItem) -> Unit,
    onOpenChannel: (ChannelItem) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
) {
    val fieldFocus = remember { FocusRequester() }
    val restoreFocus = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }

    // Sprachsuche: nur anbieten, wenn das Gerät eine Spracherkennung hat (viele TV-Boxen haben eine).
    val context = LocalContext.current
    val voiceIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Wonach suchst du?")
        }
    }
    val voiceAvailable = remember {
        try {
            context.packageManager.queryIntentActivities(voiceIntent, 0).isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) vm.submit(spoken)
    }

    LaunchedEffect(vm.voiceRequest) {
        if (vm.voiceRequest != vm.voiceHandled) {
            vm.voiceHandled = vm.voiceRequest
            if (voiceAvailable) {
                try {
                    voiceLauncher.launch(voiceIntent)
                } catch (e: Exception) {
                    // Spracherkennung lässt sich nicht starten
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (vm.results.isEmpty()) {
            delay(150)
            try {
                fieldFocus.requestFocus()
            } catch (e: Exception) {
                // Feld noch nicht im Baum
            }
        } else {
            try {
                vm.gridState.scrollToItem(vm.lastIndex)
            } catch (e: Exception) {
                // egal
            }
            var tries = 0
            while (!focusedOnce && tries < 25) {
                delay(80)
                try {
                    restoreFocus.requestFocus()
                } catch (e: Exception) {
                    // Karte noch nicht im Baum
                }
                tries++
            }
        }
    }

    LaunchedEffect(vm.gridState) {
        snapshotFlow { vm.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (vm.results.isNotEmpty() && last >= vm.results.size - 6) vm.loadMore()
            }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 92.dp, end = 40.dp, top = 28.dp),
    ) {
        SearchField(
            value = vm.query,
            onValueChange = { vm.onQueryChange(it) },
            onSearch = { vm.submit() },
            focusRequester = fieldFocus,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (voiceAvailable) {
                NovaButton(
                    text = "Sprechen",
                    onClick = {
                        try {
                            voiceLauncher.launch(voiceIntent)
                        } catch (e: Exception) {
                            // Spracherkennung lässt sich nicht starten
                        }
                    },
                )
            }
            SearchKind.values().forEach { k ->
                NovaButton(
                    text = k.label,
                    primary = vm.kind == k,
                    onClick = {
                        if (vm.query.isNotBlank()) vm.submit(vm.query, k) else vm.kind = k
                    },
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        if (vm.suggestions.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(vm.suggestions) { s ->
                    NovaButton(text = s, onClick = { vm.submit(s) })
                }
            }
        }

        OnNetworkBack(active = vm.error != null) { vm.submit() }
        Box(Modifier.fillMaxSize()) {
            when {
                vm.loading -> Spinner(Modifier.align(Alignment.Center))
                vm.error != null -> ErrorState(
                    message = vm.error ?: "",
                    onRetry = { vm.submit() },
                )
                vm.searched && vm.results.isEmpty() -> EmptyHint(
                    title = "Nichts gefunden",
                    text = "Zu dieser Suche gibt es keine Treffer. Versuch es mit anderen Begriffen.",
                )
                vm.results.isEmpty() -> RecentSearches(vm)
                else -> ResultsGrid(
                    vm = vm,
                    restoreFocus = restoreFocus,
                    onFocused = { focusedOnce = true },
                    onOpenVideo = onOpenVideo,
                    onOpenChannel = onOpenChannel,
                    onOpenPlaylist = onOpenPlaylist,
                )
            }
        }
    }
}

@Composable
private fun ResultsGrid(
    vm: SearchViewModel,
    restoreFocus: FocusRequester,
    onFocused: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    onOpenChannel: (ChannelItem) -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 214.dp),
        state = vm.gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(vm.results) { index, entry ->
            when (entry) {
                is VideoItem -> VideoCard(
                    video = entry,
                    onClick = { onOpenVideo(entry) },
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (index == vm.lastIndex) restoreFocus else null,
                    onFocusChange = { focused ->
                        if (focused) {
                            vm.lastIndex = index
                            onFocused()
                        }
                    },
                )
                is ChannelItem -> ChannelCard(
                    channel = entry,
                    onClick = { onOpenChannel(entry) },
                    modifier = Modifier.fillMaxWidth(),
                    onFocusChange = { focused ->
                        if (focused) {
                            vm.lastIndex = index
                            onFocused()
                        }
                    },
                )
                is PlaylistItem -> PlaylistCardView(
                    title = entry.name,
                    subtitle = entry.uploader ?: "Playlist",
                    thumbnail = entry.thumbnail,
                    count = entry.count,
                    onClick = { onOpenPlaylist(entry) },
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = if (index == vm.lastIndex) restoreFocus else null,
                    onFocusChange = { focused ->
                        if (focused) {
                            vm.lastIndex = index
                            onFocused()
                        }
                    },
                )
            }
        }
        if (vm.loadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                    Spinner()
                }
            }
        }
    }
}

@Composable
private fun RecentSearches(vm: SearchViewModel) {
    Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
        if (Store.recentSearches.isEmpty()) {
            EmptyHint(
                title = "Wonach suchst du?",
                text = "Tippe in das Suchfeld oder nutze die Mikrofon-Taste der Fernbedienung.",
            )
        } else {
            Text("Zuletzt gesucht", style = Type.rowTitle, color = Pal.Text)
            Spacer(Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(Store.recentSearches.toList()) { q ->
                    NovaButton(text = q, onClick = { vm.submit(q) })
                }
            }
        }
    }
}

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    placeholder: String = "Videos, Kanäle, Musik suchen …",
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val borderColor by animateColorAsState(
        if (focused) Pal.AccentSoft else Color(0x33FFFFFF),
        animationSpec = Motion.spring(dampingRatio = 1f, stiffness = 1500f),
        label = "searchBorder",
    )
    val shape = RoundedCornerShape(26.dp)

    Row(
        modifier
            .height(52.dp)
            .clip(shape)
            .background(Color(0x1FFFFFFF))
            .border(2.dp, borderColor, shape)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.Search,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = Pal.TextDim,
        )
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, style = Type.field, color = Pal.TextDim)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = Type.field.copy(color = Pal.Text),
                cursorBrush = SolidColor(Pal.AccentSoft),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        onSearch()
                        keyboard?.hide()
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { focused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            keyboard?.show()
                        }
                        false
                    },
            )
        }
    }
}
