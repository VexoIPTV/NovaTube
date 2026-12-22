package app.novatube.ui

import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.CompositionLocalProvider
import app.novatube.data.PlayQueue
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.novatube.data.Profile
import app.novatube.data.Profiles
import app.novatube.data.Store
import app.novatube.data.VideoItem
import kotlinx.coroutines.delay

/** Öffnet einen Kanal; wird von der Oberfläche bereitgestellt, damit Karten überall das Kanal-Ziel kennen. */
val LocalOpenChannel = staticCompositionLocalOf<(String) -> Unit> { {} }

/** Fenster in der Mitte, per Fernbedienung bedienbar; Zurück schließt es. */
@Composable
fun NovaDialog(
    title: String,
    onDismiss: () -> Unit,
    width: Dp = 520.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Ein Dialog ist ein eigenes Fenster und bekommt von Compose wieder die Gerätedichte: Größe der Oberfläche neu setzen.
        ProvideUiScale {
        CompositionLocalProvider(LocalFocusMemory provides null) {
        // Weiches Öffnen: Hintergrund blendet ein, das Fenster wächst leicht heran (bei „Aus“ sofort da).
        val appear = remember { Animatable(if (Motion.enabled) 0f else 1f) }
        LaunchedEffect(Unit) { appear.animateTo(1f, Motion.tween(280, Motion.decelerate)) }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = appear.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                .background(Color(0xB3000000)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .graphicsLayer {
                        // Heranwachsen und Aufsteigen nur bei „Voll“, sonst blendet das Fenster nur ein.
                        val k = if (Motion.rise) 0.94f + 0.06f * appear.value else 1f
                        scaleX = k
                        scaleY = k
                        translationY = if (Motion.rise) (1f - appear.value) * 16.dp.toPx() else 0f
                    }
                    .width(width)
                    .heightIn(max = 600.dp)
                    .background(Color(0xFF1B1B26), RoundedCornerShape(18.dp))
                    .padding(24.dp),
            ) {
                Text(title, style = Type.screenTitle, color = Pal.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    content()
                }
            }
        }
        }
        }
    }
}

/** Fokus nach dem Öffnen eines Fensters holen (das Fenster braucht einen Moment, bis es bereit ist). */
@Composable
private fun AutoFocus(requester: FocusRequester, enabled: Boolean) {
    if (!enabled) return
    LaunchedEffect(Unit) {
        repeat(15) {
            delay(70)
            try {
                requester.requestFocus()
                return@LaunchedEffect
            } catch (e: Exception) {
                // noch nicht bereit, nächster Versuch
            }
        }
    }
}

/** Eine Zeile im Fenster, optional mit Hinweis rechts (z. B. Häkchen). */
@Composable
fun DialogItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    autoFocus: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    AutoFocus(focus, autoFocus)
    Focusable(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focus),
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.02f,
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (hint != null) {
                Spacer(Modifier.width(10.dp))
                Text(hint, style = Type.button, color = Pal.AccentSoft)
            }
        }
    }
}

/** Eingabe eines Textes (Profilname, neue Playlist …). */
@Composable
fun TextEntryDialog(
    title: String,
    initial: String,
    placeholder: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    AutoFocus(field, true)
    NovaDialog(title, onDismiss) {
        SearchField(
            value = text,
            onValueChange = { text = it },
            onSearch = { if (text.isNotBlank()) onDone(text) },
            focusRequester = field,
            modifier = Modifier.fillMaxWidth(),
            placeholder = placeholder,
        )
        Spacer(Modifier.height(6.dp))
        Row {
            NovaButton(text = "OK", onClick = { if (text.isNotBlank()) onDone(text) }, primary = true)
            Spacer(Modifier.width(12.dp))
            NovaButton(text = "Abbrechen", onClick = onDismiss)
        }
    }
}

@Composable
private fun PinKey(label: String, onClick: () -> Unit, autoFocus: Boolean = false) {
    val focus = remember { FocusRequester() }
    AutoFocus(focus, autoFocus)
    Focusable(
        onClick = onClick,
        modifier = Modifier
            .size(width = 92.dp, height = 56.dp)
            .focusRequester(focus),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.06f,
    ) { focused ->
        Box(
            Modifier
                .fillMaxSize()
                .background(if (focused) Color.White else Color(0x26FFFFFF)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = Type.rowTitle,
                color = if (focused) Color(0xFF0B0B14) else Pal.Text,
            )
        }
    }
}

/**
 * PIN-Eingabe mit Zifferntasten (auch die Zifferntasten der Fernbedienung gehen).
 * [onComplete] bekommt die vier Ziffern und meldet, ob sie angenommen wurden; wenn nicht, geht es von vorn los.
 */
@Composable
fun PinDialog(
    title: String,
    subtitle: String? = null,
    errorText: String = "Falsche PIN",
    onComplete: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun press(digit: String) {
        if (pin.length >= 4) return
        pin += digit
        error = null
        if (pin.length == 4) {
            val ok = onComplete(pin)
            if (!ok) {
                pin = ""
                error = errorText
            }
        }
    }

    NovaDialog(title, onDismiss, width = 400.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    val digit = when (code) {
                        in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 -> code - android.view.KeyEvent.KEYCODE_0
                        in android.view.KeyEvent.KEYCODE_NUMPAD_0..android.view.KeyEvent.KEYCODE_NUMPAD_9 -> code - android.view.KeyEvent.KEYCODE_NUMPAD_0
                        else -> -1
                    }
                    if (digit >= 0 && e.type == KeyEventType.KeyDown) {
                        press(digit.toString())
                        true
                    } else {
                        false
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (subtitle != null) {
                Text(subtitle, style = Type.body, color = Pal.TextDim, textAlign = TextAlign.Center)
            }
            Text(
                (0 until 4).joinToString("  ") { if (it < pin.length) "●" else "○" },
                style = Type.hero,
                color = Pal.Text,
            )
            Text(error ?: " ", style = Type.meta, color = Pal.Accent)
            for (row in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in row) PinKey(d, { press(d) }, autoFocus = d == "5")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PinKey("Löschen", { pin = pin.dropLast(1) })
                PinKey("0", { press("0") })
                PinKey("Zurück", onDismiss)
            }
        }
    }
}

private val tileColors = listOf(
    Color(0xFFE53935), Color(0xFF1E88E5), Color(0xFF43A047), Color(0xFFFB8C00), Color(0xFF8E24AA),
)

@Composable
private fun ProfileTile(profile: Profile, active: Boolean, onClick: () -> Unit) {
    val focus = remember { FocusRequester() }
    AutoFocus(focus, active)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(150.dp)) {
        Focusable(
            onClick = onClick,
            modifier = Modifier
                .size(112.dp)
                .focusRequester(focus),
            shape = CircleShape,
        ) { _ ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(tileColors[(profile.id.hashCode() and 0x7fffffff) % tileColors.size]),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    profile.name.take(1).uppercase(),
                    style = Type.hero.copy(fontSize = 44.sp),
                    color = Color.White,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(profile.name, style = Type.rowTitle, color = Pal.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (profile.hasPin) "mit PIN" else " ", style = Type.meta, color = Pal.TextDim)
    }
}

/** „Wer schaut?“ – Auswahl des Profils, bei Bedarf mit PIN. */
@Composable
fun ProfilePicker(canCancel: Boolean, onDone: () -> Unit) {
    var pinFor by remember { mutableStateOf<Profile?>(null) }

    fun choose(p: Profile) {
        Store.switchProfile(p.id)
        Profiles.picking = false
        onDone()
    }

    BackHandler(enabled = canCancel) {
        Profiles.picking = false
        onDone()
    }

    Box(Modifier.fillMaxSize()) {
        Aurora()
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Wer schaut?", style = Type.hero, color = Pal.Text)
            Spacer(Modifier.height(36.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                for (p in Profiles.list.toList()) {
                    ProfileTile(
                        profile = p,
                        active = p.id == Profiles.activeId,
                        onClick = { if (p.hasPin) pinFor = p else choose(p) },
                    )
                }
            }
        }
    }

    val asking = pinFor
    if (asking != null) {
        PinDialog(
            title = asking.name,
            subtitle = "PIN eingeben",
            onComplete = { entered ->
                if (Profiles.checkPin(asking.id, entered)) {
                    pinFor = null
                    choose(asking)
                    true
                } else {
                    false
                }
            },
            onDismiss = { pinFor = null },
        )
    }
}

/** Menü zu einem Video (langer Druck auf OK oder die Menütaste). */
@Composable
fun VideoMenu(video: VideoItem, onDismiss: () -> Unit) {
    val openChannel = LocalOpenChannel.current
    var choosingPlaylist by remember { mutableStateOf(false) }

    if (choosingPlaylist) {
        NovaDialog("Zu Playlist hinzufügen", onDismiss = { choosingPlaylist = false }) {
            var first = true
            for (p in Store.playlists.toList()) {
                DialogItem(
                    text = p.name,
                    onClick = { Store.togglePlaylistVideo(p.id, video) },
                    hint = if (Store.inPlaylist(p.id, video.id)) "✓" else null,
                    autoFocus = first,
                )
                first = false
            }
            DialogItem(
                text = "Neue Playlist …",
                onClick = {
                    val created = Store.createPlaylist()
                    Store.togglePlaylistVideo(created.id, video)
                },
            )
            DialogItem(text = "Fertig", onClick = { choosingPlaylist = false })
        }
    } else {
        val later = Store.inPlaylist(Store.LATER_ID, video.id)
        val channelUrl = video.channelUrl
        NovaDialog(video.title, onDismiss) {
            // Der Weg zum Kanal steht ganz oben und hat den Fokus: einmal lang OK drücken, dann OK.
            if (channelUrl != null) {
                DialogItem(
                    text = "Zum Kanal" + if (video.channel.isNotBlank()) " „" + video.channel + "“" else "",
                    onClick = {
                        onDismiss()
                        openChannel(channelUrl)
                    },
                    autoFocus = true,
                )
            }
            DialogItem(
                text = if (later) "Aus „Später ansehen“ entfernen" else "Später ansehen",
                onClick = {
                    Store.togglePlaylistVideo(Store.LATER_ID, video)
                    onDismiss()
                },
                autoFocus = channelUrl == null,
            )
            val first = PlayQueue.items.firstOrNull()?.id == video.id
            val queued = PlayQueue.contains(video.id)
            DialogItem(
                text = "Als Nächstes abspielen",
                onClick = { PlayQueue.addNext(video) },
                hint = if (first) "✓" else null,
            )
            DialogItem(
                text = "Ans Ende der Warteschlange",
                onClick = { PlayQueue.addLast(video) },
                hint = if (queued && !first) "✓" else null,
            )
            if (queued) {
                DialogItem(text = "Aus der Warteschlange entfernen", onClick = { PlayQueue.remove(video.id) })
            }
            DialogItem(text = "Zu Playlist hinzufügen …", onClick = { choosingPlaylist = true })
            if (channelUrl != null) {
                DialogItem(
                    text = "Kanal ausblenden",
                    onClick = {
                        Store.hideChannel(channelUrl, video.channel)
                        onDismiss()
                    },
                )
            }
            val watched = Store.isWatched(video.id)
            DialogItem(
                text = if (watched) "Als ungesehen markieren" else "Als gesehen markieren",
                onClick = {
                    if (watched) Store.removeFromHistory(video.id) else Store.markWatched(video)
                    onDismiss()
                },
            )
            if (!watched && Store.progressFor(video.id) != null) {
                DialogItem(
                    text = "Aus dem Verlauf entfernen",
                    onClick = {
                        Store.removeFromHistory(video.id)
                        onDismiss()
                    },
                )
            }
            DialogItem(text = "Schließen", onClick = onDismiss)
        }
    }
}

/** Liste der ausgeblendeten Kanäle; OK auf einem Kanal blendet ihn wieder ein. */
@Composable
fun HiddenChannelsDialog(onDismiss: () -> Unit) {
    NovaDialog("Ausgeblendete Kanäle", onDismiss) {
        if (Store.hidden.isEmpty()) {
            Text(
                "Keine Kanäle ausgeblendet. Ein Kanal lässt sich im Menü eines Videos ausblenden (OK lange drücken).",
                style = Type.body,
                color = Pal.TextDim,
            )
        }
        var first = true
        for (c in Store.hidden.toList()) {
            DialogItem(
                text = c.name.ifBlank { c.url },
                onClick = { Store.unhideChannel(c.url) },
                hint = "Einblenden",
                autoFocus = first,
            )
            first = false
        }
        DialogItem(text = "Schließen", onClick = onDismiss, autoFocus = Store.hidden.isEmpty())
    }
}
