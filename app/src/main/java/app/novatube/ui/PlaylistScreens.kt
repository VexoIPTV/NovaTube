package app.novatube.ui

import app.novatube.data.PlayQueue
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page

/** Welche Playlist geöffnet werden soll: eine eigene (per Kennung) oder eine von YouTube (per Adresse). */
sealed interface PlaylistRef {
    data class Local(val id: String) : PlaylistRef
    data class Remote(val url: String) : PlaylistRef
}

private suspend fun FocusRequester.tryFocus(delayMs: Long = 250) {
    delay(delayMs)
    var tries = 0
    while (tries < 15) {
        try {
            requestFocus()
            return
        } catch (e: Exception) {
            tries += 1
            delay(80)
        }
    }
}

// ======================= Übersicht aller eigenen Playlists =======================

@Composable
fun PlaylistsScreen(onOpenPlaylist: (String) -> Unit, onPlayQueue: (List<VideoItem>) -> Unit = {}) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFocus.tryFocus() }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 214.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 92.dp, end = 40.dp, top = 28.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Playlists",
                    style = Type.screenTitle,
                    color = Pal.Text,
                    modifier = Modifier.weight(1f),
                )
                NovaButton(
                    text = "Neue Playlist",
                    primary = true,
                    onClick = {
                        val created = Store.createPlaylist()
                        onOpenPlaylist(created.id)
                    },
                    modifier = Modifier.focusRequester(firstFocus),
                )
            }
        }
        if (PlayQueue.items.isNotEmpty()) {
            item {
                PlaylistCardView(
                    title = "Warteschlange",
                    subtitle = PlayQueue.items.size.toString() + (if (PlayQueue.items.size == 1) " Video" else " Videos") + " · OK spielt ab",
                    thumbnail = PlayQueue.items.firstOrNull()?.thumbnail,
                    count = PlayQueue.items.size.toLong(),
                    onClick = { onPlayQueue(PlayQueue.items.toList()) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        itemsIndexed(Store.playlists.toList()) { _, playlist ->
            PlaylistCardView(
                title = playlist.name,
                subtitle = if (playlist.videos.size == 1) "1 Video" else "${playlist.videos.size} Videos",
                thumbnail = playlist.videos.firstOrNull()?.thumbnail,
                count = playlist.videos.size.toLong(),
                onClick = { onOpenPlaylist(playlist.id) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ======================= Eigene Playlist =======================

@Composable
fun LocalPlaylistScreen(
    id: String,
    onOpenVideo: (VideoItem, List<VideoItem>) -> Unit,
    onGone: () -> Unit,
) {
    val playlist = Store.playlist(id)
    val firstFocus = remember { FocusRequester() }
    val nameFocus = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var nameText by remember { mutableStateOf(playlist?.name ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(playlist == null) {
        if (playlist == null) onGone()
    }
    LaunchedEffect(Unit) { firstFocus.tryFocus() }
    LaunchedEffect(renaming) {
        if (renaming) nameFocus.tryFocus(100)
    }
    if (playlist == null) return

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 214.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 92.dp, end = 40.dp, top = 28.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth()) {
                if (renaming) {
                    SearchField(
                        value = nameText,
                        onValueChange = { nameText = it },
                        onSearch = {
                            Store.renamePlaylist(id, nameText)
                            renaming = false
                        },
                        focusRequester = nameFocus,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "Name der Playlist",
                    )
                } else {
                    Text(playlist.name, style = Type.screenTitle, color = Pal.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (playlist.videos.size == 1) "1 Video" else "${playlist.videos.size} Videos",
                    style = Type.body,
                    color = Pal.TextDim,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NovaButton(
                        text = "Alle abspielen",
                        primary = true,
                        onClick = {
                            val first = playlist.videos.firstOrNull()
                            if (first != null) onOpenVideo(first, playlist.videos)
                        },
                        modifier = Modifier.focusRequester(firstFocus),
                    )
                    NovaButton(
                        text = "Zufällig",
                        onClick = {
                            val mixed = playlist.videos.shuffled()
                            val first = mixed.firstOrNull()
                            if (first != null) onOpenVideo(first, mixed)
                        },
                    )
                    NovaButton(
                        text = if (editing) "Fertig" else "Videos entfernen",
                        onClick = { editing = !editing },
                    )
                    if (id != Store.LATER_ID) {
                        NovaButton(
                            text = if (renaming) "Speichern" else "Umbenennen",
                            onClick = {
                                if (renaming) {
                                    Store.renamePlaylist(id, nameText)
                                    renaming = false
                                } else {
                                    nameText = playlist.name
                                    renaming = true
                                }
                            },
                        )
                        NovaButton(
                            text = if (confirmDelete) "Wirklich löschen?" else "Playlist löschen",
                            onClick = {
                                if (confirmDelete) Store.deletePlaylist(id) else confirmDelete = true
                            },
                        )
                    }
                }
                if (editing) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Wähle ein Video aus, um es aus der Playlist zu entfernen.",
                        style = Type.meta,
                        color = Pal.Accent,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        if (playlist.videos.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Noch leer. Im Player unter „Mehr“ lassen sich Videos zu dieser Playlist hinzufügen.",
                    style = Type.body,
                    color = Pal.TextDim,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
        itemsIndexed(playlist.videos) { _, video ->
            VideoCard(
                video = video,
                onClick = {
                    if (editing) {
                        Store.removeFromPlaylist(id, video.id)
                    } else {
                        onOpenVideo(video, playlist.videos)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ======================= Playlist von YouTube =======================

class RemotePlaylistViewModel(val url: String) : ViewModel() {
    var name by mutableStateOf("")
    var uploader by mutableStateOf<String?>(null)
    val videos = mutableStateListOf<VideoItem>()
    var loading by mutableStateOf(true)
    var loadingMore by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    val gridState = LazyGridState()
    private var next: Page? = null

    init {
        load()
    }

    fun load() {
        loading = true
        error = null
        viewModelScope.launch {
            try {
                val page = YouTubeRepo.playlist(url)
                name = page.name
                uploader = page.uploader
                videos.clear()
                videos.addAll(page.videos)
                next = page.next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = YouTubeRepo.friendlyError(e)
            }
            loading = false
        }
    }

    fun loadMore() {
        val page = next ?: return
        if (loadingMore || loading) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val more = YouTubeRepo.playlistMore(url, page)
                videos.addAll(more.items)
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

class RemotePlaylistViewModelFactory(private val url: String) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = RemotePlaylistViewModel(url) as T
}

@Composable
fun RemotePlaylistScreen(
    vm: RemotePlaylistViewModel,
    onOpenVideo: (VideoItem, List<VideoItem>) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(vm.loading) {
        if (!vm.loading && vm.error == null) firstFocus.tryFocus(150)
    }
    LaunchedEffect(vm.gridState) {
        snapshotFlow { vm.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (vm.videos.isNotEmpty() && last >= vm.videos.size - 4) vm.loadMore()
            }
    }

    OnNetworkBack(active = vm.error != null) { vm.load() }
    when {
        vm.error != null -> ErrorState(message = vm.error ?: "", onRetry = { vm.load() })
        vm.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 214.dp),
            state = vm.gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 92.dp, end = 40.dp, top = 28.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth()) {
                    Text(vm.name, style = Type.screenTitle, color = Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val uploader = vm.uploader
                    if (!uploader.isNullOrBlank()) {
                        Text(uploader, style = Type.body, color = Pal.TextDim)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        NovaButton(
                            text = "Alle abspielen",
                            primary = true,
                            onClick = {
                                val first = vm.videos.firstOrNull()
                                if (first != null) onOpenVideo(first, vm.videos.toList())
                            },
                            modifier = Modifier.focusRequester(firstFocus),
                        )
                        NovaButton(
                            text = "Zufällig",
                            onClick = {
                                val mixed = vm.videos.toList().shuffled()
                                val first = mixed.firstOrNull()
                                if (first != null) onOpenVideo(first, mixed)
                            },
                        )
                        NovaButton(
                            text = if (saved) "Gespeichert ✓" else "Als eigene Playlist speichern",
                            onClick = {
                                if (!saved) {
                                    val created = Store.createPlaylist(vm.name)
                                    vm.videos.toList().forEach { Store.togglePlaylistVideo(created.id, it) }
                                    saved = true
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            itemsIndexed(vm.videos.toList()) { _, video ->
                VideoCard(
                    video = video,
                    onClick = { onOpenVideo(video, vm.videos.toList()) },
                    modifier = Modifier.fillMaxWidth(),
                )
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
}
