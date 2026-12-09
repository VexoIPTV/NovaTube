package app.novatube.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.novatube.data.ChannelPage
import app.novatube.data.Fmt
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.Page

class ChannelViewModel(val url: String) : ViewModel() {
    var page by mutableStateOf<ChannelPage?>(null)
    var error by mutableStateOf<String?>(null)
    val videos = mutableStateListOf<VideoItem>()
    var loadingMore by mutableStateOf(false)

    val gridState = LazyGridState()
    var lastIndex: Int = 0

    private var next: Page? = null

    init {
        load()
    }

    fun load() {
        error = null
        page = null
        viewModelScope.launch {
            try {
                val loaded = YouTubeRepo.channel(url)
                videos.clear()
                videos.addAll(loaded.videos)
                next = loaded.next
                page = loaded
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = YouTubeRepo.friendlyError(e)
            }
        }
    }

    fun loadMore() {
        val tab = page?.tab ?: return
        val nextPage = next ?: return
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            try {
                val more = YouTubeRepo.channelMore(tab, nextPage)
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

class ChannelViewModelFactory(private val url: String) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = ChannelViewModel(url) as T
}

@Composable
fun ChannelScreen(vm: ChannelViewModel, onOpenVideo: (VideoItem) -> Unit) {
    val data = vm.page
    val restoreFocus = remember { FocusRequester() }
    val headerFocus = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }

    when {
        vm.error != null -> ErrorState(message = vm.error ?: "", onRetry = { vm.load() })
        data == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
        else -> {
            LaunchedEffect(Unit) {
                var tries = 0
                while (!focusedOnce && tries < 25) {
                    delay(80)
                    try {
                        if (vm.lastIndex > 0) restoreFocus.requestFocus() else headerFocus.requestFocus()
                    } catch (e: Exception) {
                        // noch nicht im Baum
                    }
                    tries++
                }
            }
            LaunchedEffect(vm.gridState) {
                snapshotFlow { vm.gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                    .collect { last ->
                        if (vm.videos.isNotEmpty() && last >= vm.videos.size - 4) vm.loadMore()
                    }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 214.dp),
                state = vm.gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 92.dp, end = 40.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ChannelHeader(
                        data = data,
                        headerFocus = headerFocus,
                        onFocused = { focusedOnce = true },
                    )
                }
                itemsIndexed(vm.videos) { index, video ->
                    VideoCard(
                        video = video,
                        onClick = { onOpenVideo(video) },
                        modifier = Modifier.fillMaxWidth(),
                        focusRequester = if (index + 1 == vm.lastIndex) restoreFocus else null,
                        onFocusChange = { focused ->
                            if (focused) {
                                vm.lastIndex = index + 1
                                focusedOnce = true
                            }
                        },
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
}

@Composable
private fun ChannelHeader(
    data: ChannelPage,
    headerFocus: FocusRequester,
    onFocused: () -> Unit,
) {
    val channel = data.channel
    val subscribed = Store.isSubscribed(channel.url)

    Box(
        Modifier
            .fillMaxWidth()
            .height(220.dp),
    ) {
        if (data.banner != null) {
            Thumb(
                data.banner,
                Modifier
                    .fillMaxWidth()
                    .height(150.dp),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color(0x66000000),
                        1f to Pal.Bg,
                    ),
                ),
        )
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Thumb(
                channel.avatar,
                Modifier
                    .size(92.dp)
                    .clip(CircleShape),
            )
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    channel.name,
                    style = Type.screenTitle,
                    color = Pal.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subs = Fmt.subscribers(channel.subscribers)
                if (subs != null) {
                    Text(subs, style = Type.body, color = Pal.TextDim, maxLines = 1)
                }
            }
            NovaButton(
                text = if (subscribed) "Abonniert ✓" else "Abonnieren",
                primary = !subscribed,
                onClick = { Store.toggleSubscription(channel) },
                modifier = Modifier.focusRequester(headerFocus),
                onFocusChange = { focused -> if (focused) onFocused() },
            )
        }
    }
}
