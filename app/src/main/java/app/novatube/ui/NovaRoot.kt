package app.novatube.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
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
    data class Main(val tab: Tab) : Route
    data class Channel(val url: String) : Route
    data class Watch(val video: VideoItem) : Route
}

@Composable
fun NovaRoot() {
    val activity = LocalContext.current as? Activity
    val stack = remember { mutableStateListOf<Route>(Route.Main(Tab.Home)) }

    val homeVm: HomeViewModel = viewModel()
    val searchVm: SearchViewModel = viewModel()
    val subsVm: SubsViewModel = viewModel()

    val current = stack.last()

    fun openVideo(video: VideoItem) {
        val top = stack.last()
        if (top is Route.Watch) {
            stack[stack.lastIndex] = Route.Watch(video)
        } else {
            stack.add(Route.Watch(video))
        }
    }

    fun openChannel(url: String) {
        stack.add(Route.Channel(url))
    }

    BackHandler {
        val top = stack.last()
        if (stack.size > 1) {
            stack.removeAt(stack.lastIndex)
        } else if (top is Route.Main && top.tab != Tab.Home) {
            stack[0] = Route.Main(Tab.Home)
        } else {
            activity?.finish()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Aurora()
        when (current) {
            is Route.Main -> {
                Box(Modifier.fillMaxSize()) {
                    when (current.tab) {
                        Tab.Home -> HomeScreen(vm = homeVm, onOpenVideo = { openVideo(it) })
                        Tab.Search -> SearchScreen(
                            vm = searchVm,
                            onOpenVideo = { openVideo(it) },
                            onOpenChannel = { openChannel(it.url) },
                        )
                        Tab.Subs -> SubsScreen(
                            vm = subsVm,
                            onOpenVideo = { openVideo(it) },
                            onOpenChannel = { openChannel(it.url) },
                        )
                        Tab.History -> HistoryScreen(onOpenVideo = { openVideo(it) })
                        Tab.Settings -> SettingsScreen()
                    }
                    Sidebar(
                        selected = current.tab,
                        onSelect = { tab ->
                            if (tab != current.tab) {
                                stack.clear()
                                stack.add(Route.Main(tab))
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }
            }
            is Route.Channel -> {
                key(current.url) {
                    val channelVm: ChannelViewModel = viewModel(
                        key = "channel:" + current.url,
                        factory = ChannelViewModelFactory(current.url),
                    )
                    ChannelScreen(vm = channelVm, onOpenVideo = { openVideo(it) })
                }
            }
            is Route.Watch -> {
                key(current.video.url) {
                    WatchScreen(
                        video = current.video,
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
