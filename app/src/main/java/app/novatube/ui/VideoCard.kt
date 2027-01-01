package app.novatube.ui

import app.novatube.data.Store
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.novatube.data.ChannelItem
import app.novatube.data.Fmt
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import app.novatube.data.rememberShown
import kotlinx.coroutines.delay

/** Videokarte im 16:9-Format mit Dauer-Abzeichen, optionalem Fortschrittsbalken und zwei Textzeilen darunter. */
@Composable
fun VideoCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
    badge: String? = null,
    showAvatar: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val shown = rememberShown(video)
    // Position des Vorschaubildes im Fenster für den Übergang „Karte wächst zum Video“: nur die Koordinaten merken
    // (kein Zustand, kein Neuzeichnen), gemessen wird erst beim Klick.
    val heroSpot = remember { arrayOfNulls<LayoutCoordinates>(1) }
    // Nur dort markieren, wo kein eigener Fortschritt gezeigt wird (nicht im Verlauf und nicht in „Weiter ansehen“).
    val watched = progress <= 0f && Store.watchedMode != 2 && Store.isWatched(video.id)
    LaunchedEffect(focused, video.url) {
        if (focused && !video.isLive) {
            // Erst wenn der Fokus kurz ruht: Wer durch die Karten läuft, soll im Hintergrund nichts berechnen lassen.
            delay(700)
            YouTubeRepo.prefetch(video.url)
        }
    }
    Column(modifier) {
        Focusable(
            onClick = {
                // Erst den Übergang starten (merkt Position und Bild der Karte), dann das Video öffnen.
                HeroTransition.startFrom(heroSpot[0], shown.thumbnail)
                onClick()
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            shape = RoundedCornerShape(12.dp),
            onFocusChange = {
                focused = it
                onFocusChange(it)
            },
            onLongClick = { menuOpen = true },
        ) { _ ->
            Thumb(
                shown.thumbnail,
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { heroSpot[0] = it }
                    .alpha(if (!watched) 1f else if (focused) 0.85f else 0.5f),
            )
            val label = if (watched) "GESEHEN" else badge
            if (label != null) {
                Text(
                    label,
                    style = Type.badge,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (watched) Color(0xCC3A3A44) else Pal.Accent)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
            if (video.isLive) {
                LiveBadge(Modifier.align(Alignment.BottomStart).padding(8.dp))
            } else if (video.durationSec > 0) {
                DurationBadge(
                    Fmt.duration(video.durationSec),
                    Modifier.align(Alignment.BottomEnd).padding(8.dp),
                )
            }
            if (progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x66FFFFFF)),
                )
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(progress)
                        .height(4.dp)
                        .background(Pal.Accent),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        val avatar = remember(video.channelAvatar, video.channelUrl, Store.subs.size) {
            video.channelAvatar
                ?: video.channelUrl?.let { url ->
                    Store.subs.firstOrNull { it.url == url }?.avatar ?: YouTubeRepo.avatarCache[url]
                }
        }
        Row(verticalAlignment = Alignment.Top) {
            if (showAvatar && video.channel.isNotBlank()) {
                ChannelDot(avatar, video.channel)
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    shown.title,
                    style = Type.cardTitle,
                    color = Pal.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    Fmt.videoMeta(video),
                    style = Type.meta,
                    color = Pal.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (menuOpen) VideoMenu(video, onDismiss = { menuOpen = false })
    }
}

/** Kleines rundes Kanalbild; ohne Bild der Anfangsbuchstabe auf dunklem Grund. */
@Composable
fun ChannelDot(url: String?, name: String, size: Dp = 30.dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Pal.SurfaceHi),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            Thumb(url, Modifier.fillMaxSize())
        } else {
            Text(
                name.trim().take(1).uppercase(),
                style = Type.button,
                color = Pal.TextDim,
            )
        }
    }
}

/** Kanal als runder Avatar mit Name und Abonnentenzahl. */
@Composable
fun ChannelCard(
    channel: ChannelItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Focusable(
            onClick = onClick,
            modifier = Modifier.size(104.dp),
            shape = CircleShape,
            onFocusChange = onFocusChange,
            onLongClick = onLongClick,
        ) { _ ->
            Thumb(channel.avatar, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Text(
            channel.name,
            style = Type.cardTitle,
            color = Pal.Text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val subs = Fmt.subscribers(channel.subscribers)
        if (subs != null) {
            Text(subs, style = Type.meta, color = Pal.TextDim, maxLines = 1)
        }
    }
}

/** Schmale Zeile mit kleinem Bild, für Seitenleisten im Player. */
@Composable
fun CompactVideoRow(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val shown = rememberShown(video)
    Focusable(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.03f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x26FFFFFF) else Color(0x0DFFFFFF))
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(6.dp))) {
                Thumb(shown.thumbnail, Modifier.fillMaxSize())
                if (video.isLive) {
                    LiveBadge(Modifier.align(Alignment.BottomStart).padding(4.dp))
                } else if (video.durationSec > 0) {
                    DurationBadge(
                        Fmt.duration(video.durationSec),
                        Modifier.align(Alignment.BottomEnd).padding(4.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    shown.title,
                    style = Type.cardTitle,
                    color = Pal.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Fmt.videoMeta(video),
                    style = Type.meta,
                    color = Pal.TextDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Playlist als 16:9-Karte mit Anzahl-Abzeichen, Name und Untertitel (eigene und YouTube-Playlists). */
@Composable
fun PlaylistCardView(
    title: String,
    subtitle: String,
    thumbnail: String?,
    count: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChange: (Boolean) -> Unit = {},
) {
    Column(modifier) {
        Focusable(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
            shape = RoundedCornerShape(12.dp),
            onFocusChange = onFocusChange,
        ) { _ ->
            if (thumbnail != null) {
                Thumb(thumbnail, Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().background(Pal.Surface), contentAlignment = Alignment.Center) {
                    ListGlyph(Pal.TextDim, Modifier.size(48.dp))
                }
            }
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxHeight()
                    .width(78.dp)
                    .background(Color(0xCC000000)),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (count >= 0) Fmt.count(count) else "",
                        style = Type.nav,
                        color = Pal.Text,
                        maxLines = 1,
                    )
                    ListGlyph(Pal.Text, Modifier.size(22.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = Type.cardTitle,
            color = Pal.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            subtitle,
            style = Type.meta,
            color = Pal.TextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
