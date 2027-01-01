package app.novatube.ui

import app.novatube.data.AddressOrder
import app.novatube.data.CrashLog
import app.novatube.data.JankBook
import app.novatube.data.Net
import androidx.compose.runtime.key
import app.novatube.data.Profiles
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.novatube.data.Updater
import app.novatube.remote.RemoteServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.novatube.data.ChannelItem
import app.novatube.data.NewSubs
import app.novatube.data.SponsorBlock
import app.novatube.data.Store
import app.novatube.data.VideoItem
import app.novatube.data.YouTubeRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ======================= Abos =======================

class SubsViewModel : ViewModel() {
    val feed = mutableStateListOf<VideoItem>()
    var loading by mutableStateOf(false)
    private var loadedFor: List<String> = emptyList()

    /** Gewählte Kanal-Gruppe (null = alle Abos). */
    var groupId by mutableStateOf<String?>(null)

    /** Zeitpunkt des letzten Besuchs: Videos, die danach erschienen sind, bekommen „NEU“. */
    val seenAt: Long = Store.subsSeen.takeIf { it > 0L } ?: (System.currentTimeMillis() - 2L * 24 * 3600 * 1000)
    private var marked = false

    fun refresh(force: Boolean = false) {
        val channels = Store.subs.toList()
        val urls = channels.map { it.url }
        if (!force && urls == loadedFor) return
        loadedFor = urls
        if (channels.isEmpty()) {
            feed.clear()
            loading = false
            return
        }
        loading = true
        viewModelScope.launch {
            try {
                val list = YouTubeRepo.subscriptionFeed(channels)
                feed.clear()
                feed.addAll(list)
                if (!marked && list.isNotEmpty()) {
                    // Ab jetzt gilt alles bis hierher als gesehen, beim nächsten Start gibt es neue Markierungen.
                    marked = true
                    Store.markSubsSeen()
                    NewSubs.clear()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Feed bleibt leer, die Kanäle sind trotzdem erreichbar
            }
            loading = false
        }
    }
}

@Composable
fun SubsScreen(
    vm: SubsViewModel,
    onOpenVideo: (VideoItem) -> Unit,
    onOpenChannel: (ChannelItem) -> Unit,
) {
    val subs = Store.subs
    val firstFocus = remember { FocusRequester() }
    val group = Store.groups.firstOrNull { it.id == vm.groupId }
    val groupUrls = group?.urls?.toHashSet()
    val channelsShown = if (groupUrls == null) subs.toList() else subs.filter { it.url in groupUrls }
    val feedShown = vm.feed
        .filter { groupUrls == null || (it.channelUrl != null && it.channelUrl in groupUrls) }
        .filter { Store.watchedMode != 1 || !Store.isWatched(it.id) }
    var channelMenu by remember { mutableStateOf<ChannelItem?>(null) }
    var groupMenu by remember { mutableStateOf<Store.SubGroup?>(null) }
    var newGroupFor by remember { mutableStateOf<String?>(null) }
    var renameGroup by remember { mutableStateOf<Store.SubGroup?>(null) }

    LaunchedEffect(subs.size) {
        vm.refresh()
    }
    LaunchedEffect(subs.isEmpty()) {
        if (!subs.isEmpty()) {
            delay(250)
            try {
                firstFocus.requestFocus()
            } catch (e: Exception) {
                // noch nicht im Baum
            }
        }
    }

    GroupDialogs(
        channelMenu = channelMenu,
        onChannelMenuDismiss = { channelMenu = null },
        groupMenu = groupMenu,
        onGroupMenuDismiss = { groupMenu = null },
        newGroupFor = newGroupFor,
        onNewGroupDismiss = { newGroupFor = null },
        onNewGroupFor = { newGroupFor = it },
        renameGroup = renameGroup,
        onRenameDismiss = { renameGroup = null },
        onRename = { renameGroup = it },
        onGroupDeleted = { id -> if (vm.groupId == id) vm.groupId = null },
    )

    if (subs.isEmpty()) {
        EmptyHint(
            title = "Noch keine Abos",
            text = "Öffne einen Kanal und wähle „Abonnieren“. Seine neuesten Videos erscheinen dann hier.",
        )
    } else {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 214.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 92.dp, end = 40.dp, top = 28.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Text("Deine Kanäle", style = Type.screenTitle, color = Pal.Text)
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    ) {
                        item {
                            NovaButton(text = "Alle", primary = group == null, onClick = { vm.groupId = null })
                        }
                        items(Store.groups.toList(), key = { it.id }) { g ->
                            NovaButton(
                                text = g.name,
                                primary = group?.id == g.id,
                                onClick = { vm.groupId = g.id },
                                onLongClick = { groupMenu = g },
                            )
                        }
                        item {
                            NovaButton(text = "+ Gruppe", onClick = { newGroupFor = "" })
                        }
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                    ) {
                        items(channelsShown, key = { it.url }) { channel ->
                            ChannelCard(
                                channel = channel,
                                onClick = { onOpenChannel(channel) },
                                onLongClick = { channelMenu = channel },
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .then(
                                        if (channel.url == channelsShown.first().url) {
                                            Modifier.focusRequester(firstFocus)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                    }
                    if (group != null && channelsShown.isEmpty()) {
                        Text(
                            "Diese Gruppe ist noch leer. Einen Kanal mit OK lange drücken und der Gruppe zuordnen.",
                            style = Type.body,
                            color = Pal.TextDim,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Neueste Videos", style = Type.rowTitle, color = Pal.Text)
                }
            }
            if (vm.loading && vm.feed.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier.fillMaxWidth().height(80.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spinner()
                    }
                }
            }
            itemsIndexed(feedShown) { _, video ->
                val published = YouTubeRepo.publishedAt(video.id)
                VideoCard(
                    video = video,
                    onClick = { onOpenVideo(video) },
                    modifier = Modifier.fillMaxWidth(),
                    badge = if (published != null && published > vm.seenAt) "NEU" else null,
                )
            }
        }
    }
}

/** Fenster rund um Kanal-Gruppen (Zuordnen, Anlegen, Umbenennen, Löschen). */
@Composable
private fun GroupDialogs(
    channelMenu: ChannelItem?,
    onChannelMenuDismiss: () -> Unit,
    groupMenu: Store.SubGroup?,
    onGroupMenuDismiss: () -> Unit,
    newGroupFor: String?,
    onNewGroupDismiss: () -> Unit,
    onNewGroupFor: (String?) -> Unit,
    renameGroup: Store.SubGroup?,
    onRenameDismiss: () -> Unit,
    onRename: (Store.SubGroup?) -> Unit,
    onGroupDeleted: (String) -> Unit,
) {
    if (channelMenu != null) {
        NovaDialog(channelMenu.name.ifBlank { "Kanal" }, onChannelMenuDismiss) {
            var first = true
            for (g in Store.groups.toList()) {
                DialogItem(
                    text = g.name,
                    onClick = { Store.toggleInGroup(g.id, channelMenu.url) },
                    hint = if (Store.inGroup(g.id, channelMenu.url)) "✓" else null,
                    autoFocus = first,
                )
                first = false
            }
            DialogItem(
                text = "Neue Gruppe …",
                onClick = {
                    onChannelMenuDismiss()
                    onNewGroupFor(channelMenu.url)
                },
                autoFocus = first,
            )
            DialogItem(
                text = "Abo beenden",
                onClick = {
                    Store.toggleSubscription(channelMenu)
                    onChannelMenuDismiss()
                },
            )
            DialogItem(text = "Fertig", onClick = onChannelMenuDismiss)
        }
    }
    if (groupMenu != null) {
        NovaDialog("Gruppe „" + groupMenu.name + "“", onGroupMenuDismiss) {
            DialogItem(
                text = "Umbenennen",
                onClick = {
                    onGroupMenuDismiss()
                    onRename(groupMenu)
                },
                autoFocus = true,
            )
            DialogItem(
                text = "Gruppe löschen (die Kanäle bleiben abonniert)",
                onClick = {
                    Store.deleteGroup(groupMenu.id)
                    onGroupDeleted(groupMenu.id)
                    onGroupMenuDismiss()
                },
            )
            DialogItem(text = "Schließen", onClick = onGroupMenuDismiss)
        }
    }
    if (newGroupFor != null) {
        TextEntryDialog(
            title = "Neue Gruppe",
            initial = "",
            placeholder = "Name, z. B. Musik",
            onDone = { name ->
                val created = Store.createGroup(name)
                if (newGroupFor.isNotEmpty()) Store.toggleInGroup(created.id, newGroupFor)
                onNewGroupDismiss()
            },
            onDismiss = onNewGroupDismiss,
        )
    }
    if (renameGroup != null) {
        TextEntryDialog(
            title = "Gruppe umbenennen",
            initial = renameGroup.name,
            placeholder = "Name",
            onDone = { name ->
                Store.renameGroup(renameGroup.id, name)
                onRenameDismiss()
            },
            onDismiss = onRenameDismiss,
        )
    }
}

// ======================= Verlauf =======================

@Composable
fun HistoryScreen(onOpenVideo: (VideoItem) -> Unit) {
    val history = Store.history
    if (history.isEmpty()) {
        EmptyHint(
            title = "Noch nichts angesehen",
            text = "Hier erscheinen die Videos, die du dir angesehen hast.",
        )
    } else {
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
                        "Verlauf",
                        style = Type.screenTitle,
                        color = Pal.Text,
                        modifier = Modifier.weight(1f),
                    )
                    NovaButton(text = "Verlauf löschen", onClick = { Store.clearHistory() })
                }
            }
            itemsIndexed(history.toList()) { _, entry ->
                VideoCard(
                    video = entry.video,
                    onClick = { onOpenVideo(entry.video) },
                    modifier = Modifier.fillMaxWidth(),
                    progress = entry.progress,
                )
            }
        }
    }
}

// ======================= Einstellungen =======================

private val heightOptions = listOf(480, 720, 1080, 1440, 2160)

private fun heightLabel(h: Int): String = if (h >= 2160) "4K (2160p)" else "${h}p"

private val watchedLabels = listOf("Abdunkeln", "Im Abo-Feed ausblenden", "Nicht markieren")

private val codecLabels = listOf("H.264 zuerst (am kompatibelsten)", "VP9 zuerst (effizienter)", "AV1 zuerst (sparsam, neuere Geräte)")

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupMessage by remember { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var firstPin by remember { mutableStateOf("") }
    val backupFile = remember {
        File(context.getExternalFilesDir(null) ?: context.filesDir, "VexoTube-Backup.json")
    }
    var category by remember { mutableStateOf(SettingsCategory.General) }
    // Der Inhalt rechts folgt der Auswahl erst, wenn sie kurz stillsteht. Wer schnell durch die Kategorien läuft,
    // löst sonst bei jedem Schritt den kompletten Neuaufbau der Zeilen aus, und die Bedienung wird träge.
    var shownCategory by remember { mutableStateOf(SettingsCategory.General) }
    LaunchedEffect(category) {
        delay(110)
        shownCategory = category
    }
    val categoryFocus = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val contentEntry = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(250)
        try {
            categoryFocus.getValue(category).requestFocus()
        } catch (e: Exception) {
            // noch nicht im Baum
        }
    }
    val panelShape = RoundedCornerShape(22.dp)

    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 92.dp, end = 56.dp, top = 24.dp, bottom = 32.dp),
    ) {
        Row(Modifier.padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Einstellungen", style = Type.screenTitle, color = Pal.TextDim)
            Text("  \u203A  ", style = Type.screenTitle, color = Pal.TextDim)
            Text(category.label, style = Type.screenTitle, color = Pal.Text)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Links: Kategorien. Der Inhalt rechts wechselt schon beim Auswählen, Rechts oder OK springt hinein.
            Column(
                Modifier
                    .width(330.dp)
                    .fillMaxHeight()
                    .clip(panelShape)
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x1FFFFFFF), panelShape)
                    // Nach rechts erst, wenn der Inhalt zur Auswahl passt: Sonst würde er unter dem Fokus ausgetauscht.
                    .focusProperties { right = if (shownCategory == category) contentEntry else FocusRequester.Cancel }
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SettingsCategory.entries.forEach { entry ->
                    SettingsCategoryRow(
                        category = entry,
                        hint = settingsHint(entry, context),
                        selected = entry == category,
                        onSelect = { category = entry },
                        onEnter = {
                            if (shownCategory == category) {
                                try {
                                    contentEntry.requestFocus()
                                } catch (e: Exception) {
                                    // noch nicht im Baum
                                }
                            }
                        },
                        modifier = Modifier.focusRequester(categoryFocus.getValue(entry)),
                    )
                }
            }
            // Rechts: die Zeilen der gewählten Kategorie. Links springt zurück zur gewählten Kategorie.
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(panelShape)
                    .background(Color(0x14FFFFFF))
                    .border(1.dp, Color(0x1FFFFFFF), panelShape)
                    .focusRequester(contentEntry)
                    .focusProperties { left = categoryFocus.getValue(category) }
                    .focusGroup(),
            ) {
                key(shownCategory) {
                    val shown = remember { Animatable(if (Motion.enabled) 0f else 1f) }
                    LaunchedEffect(Unit) {
                        if (shown.value < 1f) shown.animateTo(1f, Motion.tween(180, Motion.decelerate))
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = shown.value
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            },
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            Column(Modifier.padding(start = 6.dp, bottom = 4.dp)) {
                                Text(category.label, style = Type.hero, color = Pal.Text)
                                Text(category.blurb, style = Type.meta, color = Pal.TextDim)
                            }
                        }
                        when (shownCategory) {
                            SettingsCategory.General -> {
                                settingsSection("Oberfläche & Design")
                                item {
                                    SettingRow(
                                        title = "Akzentfarbe",
                                        subtitle = "Farbe für Fortschrittsbalken, Markierungen und Auswahl.",
                                        value = Pal.accentNames[Store.accentTheme.coerceIn(0, Pal.accentNames.size - 1)],
                                        onClick = { Store.setAccentTheme((Store.accentTheme + 1) % Pal.accentNames.size) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Reines Schwarz",
                                        subtitle = "Tiefschwarzer Hintergrund, schöner auf OLED-Fernsehern.",
                                        value = if (Store.oledBlack) "An" else "Aus",
                                        toggle = Store.oledBlack,
                                        onClick = { Store.setOledBlack(!Store.oledBlack) },
                                    )
                                }
                                settingsSection("Anzeige am Fernseher")
                                uiSettingItems()
                            }
                            SettingsCategory.Playback -> {
                                settingsSection("Qualität")
                                item {
                                    SettingRow(
                                        title = "Standardqualität",
                                        subtitle = "Höchste Auflösung, mit der Videos starten. Im Player lässt sie sich jederzeit ändern.",
                                        value = heightLabel(Store.maxHeight),
                                        onClick = {
                                            val index = heightOptions.indexOf(Store.maxHeight)
                                            Store.setMaxHeight(heightOptions[(index + 1) % heightOptions.size])
                                        },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Videoformat",
                                        subtitle = "Bei ruckelnden Videos H.264 wählen. Formate, die das Gerät nicht kann, werden nicht angeboten.",
                                        value = codecLabels[Store.codecPreference.coerceIn(0, 2)],
                                        onClick = { Store.setCodecPreference((Store.codecPreference + 1) % 3) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Automatische Qualität",
                                        subtitle = "Ruckelt ein Video wegen langsamem Netz, wird die Auflösung selbst gesenkt und später vorsichtig wieder angehoben. Eine Qualität, die du im Player wählst, bleibt unverändert.",
                                        value = if (Store.autoQuality) "An" else "Aus",
                                        toggle = Store.autoQuality,
                                        onClick = { Store.setAutoQuality(!Store.autoQuality) },
                                    )
                                }
                                hdrSettingItem()
                                item {
                                    SettingRow(
                                        title = "Automatische Bildrate",
                                        subtitle = "Stellt den Fernseher auf die Bildrate des Videos (24/25/30/50/60 Hz). Der Bildschirm kann dabei kurz schwarz werden.",
                                        value = if (Store.autoFrameRate) "An" else "Aus",
                                        toggle = Store.autoFrameRate,
                                        onClick = { Store.setAutoFrameRate(!Store.autoFrameRate) },
                                    )
                                }
                                settingsSection("Abspielen")
                                item {
                                    SettingRow(
                                        title = "Autoplay",
                                        subtitle = "Nach dem Ende automatisch das nächste Video abspielen.",
                                        value = if (Store.autoplay) "An" else "Aus",
                                        toggle = Store.autoplay,
                                        onClick = { Store.setAutoplay(!Store.autoplay) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Hintergrund-Wiedergabe",
                                        subtitle = "Ton läuft weiter, wenn du mit der Home-Taste die App verlässt (z. B. für Musik).",
                                        value = if (Store.backgroundPlay) "An" else "Aus",
                                        toggle = Store.backgroundPlay,
                                        onClick = { Store.setBackgroundPlay(!Store.backgroundPlay) },
                                    )
                                }
                                settingsSection("Überspringen & Infos")
                                item {
                                    SettingRow(
                                        title = "SponsorBlock",
                                        subtitle = "Überspringt automatisch Sponsorenblöcke, Eigenwerbung, Intros und Abspänne.",
                                        value = if (Store.sponsorBlock) "An" else "Aus",
                                        toggle = Store.sponsorBlock,
                                        onClick = { Store.setSponsorBlock(!Store.sponsorBlock) },
                                    )
                                }
                                if (Store.sponsorBlock) {
                                    SponsorBlock.allCategories.forEach { category ->
                                        item {
                                            val on = category in Store.sponsorCategories()
                                            SettingRow(
                                                title = "   · " + SponsorBlock.label(category),
                                                subtitle = null,
                                                value = if (on) "Überspringen" else "Aus",
                                                onClick = { Store.setSponsorCategory(category, !on) },
                                            )
                                        }
                                    }
                                }
                                item {
                                    SettingRow(
                                        title = "Gefällt-nicht-Zahlen",
                                        subtitle = "Zeigt im Player die Anzahl der Dislikes (Daten von Return YouTube Dislike).",
                                        value = if (Store.showDislikes) "An" else "Aus",
                                        toggle = Store.showDislikes,
                                        onClick = { Store.setShowDislikes(!Store.showDislikes) },
                                    )
                                }
                            }
                            SettingsCategory.Audio -> {
                                settingsSection("Ton")
                                audioTrackSettingItem()
                                loudnessSettingItem()
                                settingsSection("Untertitel")
                                item {
                                    SettingRow(
                                        title = "Untertitel automatisch",
                                        subtitle = "Untertitel einschalten, wenn welche vorhanden sind.",
                                        value = if (Store.autoSubtitles) "An" else "Aus",
                                        toggle = Store.autoSubtitles,
                                        onClick = { Store.setAutoSubtitles(!Store.autoSubtitles) },
                                    )
                                }
                                subtitleStyleSettingItems()
                            }
                            SettingsCategory.Content -> {
                                settingsSection("Startseite")
                                item {
                                    SettingRow(
                                        title = "Startseite nach meinem Verlauf",
                                        subtitle = "Zeigt oben „Für dich“, Neues von Kanälen, die du oft schaust, und Vorschläge zu den letzten Videos. Der Verlauf bleibt auf dem Gerät.",
                                        value = if (Store.personalHome) "An" else "Aus",
                                        toggle = Store.personalHome,
                                        onClick = { Store.setPersonalHome(!Store.personalHome) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Weiterschauen auf dem Startbildschirm",
                                        subtitle = "Zeigt angefangene Videos auf dem Android-TV-Startbildschirm (für alle sichtbar, die am Fernseher sind). Nicht jedes Gerät unterstützt das, Fire TV nicht.",
                                        value = if (Store.watchNext) "An" else "Aus",
                                        toggle = Store.watchNext,
                                        onClick = { Store.setWatchNext(!Store.watchNext) },
                                    )
                                }
                                settingsSection("Videos in Listen")
                                item {
                                    SettingRow(
                                        title = "Shorts ausblenden",
                                        subtitle = "Versteckt Shorts in Suche, Kanälen und Vorschlägen.",
                                        value = if (Store.hideShorts) "An" else "Aus",
                                        toggle = Store.hideShorts,
                                        onClick = { Store.setHideShorts(!Store.hideShorts) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Gesehene Videos",
                                        subtitle = "Gesehene Videos erscheinen abgedunkelt mit „GESEHEN“. Im Menü eines Videos (OK lange drücken) lässt sich das von Hand ändern.",
                                        value = watchedLabels[Store.watchedMode.coerceIn(0, 2)],
                                        onClick = { Store.setWatchedMode((Store.watchedMode + 1) % 3) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "DeArrow",
                                        subtitle = "Ersetzt reißerische Titel und Vorschaubilder durch sachliche (Community-Daten von dearrow.ajay.app).",
                                        value = listOf("Aus", "Nur Titel", "Titel und Bilder")[Store.deArrow.coerceIn(0, 2)],
                                        onClick = { Store.setDeArrow((Store.deArrow + 1) % 3) },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Ausgeblendete Kanäle",
                                        subtitle = "Kanäle, die du über das Menü eines Videos ausgeblendet hast (OK lange drücken). OK blendet sie wieder ein.",
                                        value = Store.hidden.size.toString(),
                                        onClick = { dialog = "hidden" },
                                    )
                                }
                            }
                            SettingsCategory.Account -> {
                                settingsSection("Profile")
                                item {
                                    SettingRow(
                                        title = "Profil wechseln",
                                        subtitle = "Aktiv: " + Profiles.active.name + ". Jedes Profil hat eigene Abos, Verlauf, Playlists und Einstellungen.",
                                        value = "Wechseln",
                                        onClick = {
                                            Profiles.cancelable = true
                                            Profiles.picking = true
                                        },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Neues Profil",
                                        subtitle = "Zum Beispiel für Partner oder Kinder. Bis zu " + Profiles.MAX + " Profile.",
                                        value = Profiles.list.size.toString() + " von " + Profiles.MAX,
                                        onClick = {
                                            if (Profiles.list.size < Profiles.MAX) dialog = "new"
                                        },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Profilname ändern",
                                        subtitle = null,
                                        value = Profiles.active.name,
                                        onClick = { dialog = "rename" },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "PIN für dieses Profil",
                                        subtitle = "Fragt beim Öffnen des Profils nach vier Ziffern. Das ist ein Zugangsschutz, kein Jugendschutz: Inhalte werden dadurch nicht gefiltert.",
                                        value = if (Profiles.active.hasPin) "An" else "Aus",
                                        toggle = Profiles.active.hasPin,
                                        onClick = { dialog = if (Profiles.active.hasPin) "pin-off" else "pin-new" },
                                    )
                                }
                                if (Profiles.activeId != Profiles.MAIN) {
                                    item {
                                        SettingRow(
                                            title = "Dieses Profil löschen",
                                            subtitle = "Entfernt das Profil mit allen seinen Abos, Playlists und dem Verlauf.",
                                            value = "Löschen",
                                            onClick = { dialog = "delete" },
                                        )
                                    }
                                }
                            }
                            SettingsCategory.Data -> {
                                settingsSection("Abos & Backup")
                                item {
                                    SettingRow(
                                        title = "Abos importieren",
                                        subtitle = "Aus YouTube (Google Takeout, abos.csv), NewPipe oder FreeTube: Handy-Fernbedienung einschalten, die Seite am Handy öffnen und die Datei unter „Abos importieren“ wählen.",
                                        value = Store.subs.size.toString() + " Abos",
                                        onClick = {
                                            if (!Store.remoteEnabled) {
                                                Store.setRemoteEnabled(true)
                                                RemoteServer.sync()
                                            }
                                            // Mit QR-Code, damit man die Seite am Handy nicht abtippen muss.
                                            dialog = "phone"
                                        },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Backup speichern",
                                        subtitle = backupMessage ?: "Einstellungen, Abos, Verlauf und Playlists in eine Datei sichern (oder per Handy-Fernbedienung laden).",
                                        value = "Speichern",
                                        onClick = {
                                            scope.launch {
                                                val text = Store.exportJson()
                                                backupMessage = try {
                                                    withContext(Dispatchers.IO) { backupFile.writeText(text) }
                                                    "Gespeichert in " + backupFile.absolutePath
                                                } catch (e: Exception) {
                                                    "Speichern fehlgeschlagen"
                            }
                        }
                    },
                )
            }
            item {
                SettingRow(
                    title = "Backup einspielen",
                    subtitle = "Liest " + backupFile.name + " aus demselben Ordner und ersetzt die aktuellen Daten.",
                    value = if (backupFile.exists()) "Einspielen" else "Keine Datei",
                    onClick = {
                        scope.launch {
                            val text = try {
                                withContext(Dispatchers.IO) { if (backupFile.exists()) backupFile.readText() else null }
                            } catch (e: Exception) {
                                null
                            }
                            backupMessage = when {
                                text == null -> "Keine Backup-Datei gefunden"
                                Store.importJson(text) -> "Backup eingespielt"
                                else -> "Das ist kein gültiges VexoTube-Backup"
                            }
                        }
                    },
                )
            }
                settingsSection("Aufräumen")
            item {
                SettingRow(
                    title = "Verlauf löschen",
                    subtitle = "Entfernt alle angesehenen Videos und Fortsetzungs-Positionen.",
                    value = "${Store.history.size} Einträge",
                    onClick = { Store.clearHistory() },
                )
            }
            item {
                SettingRow(
                    title = "Letzte Suchen löschen",
                    subtitle = "Leert die Liste der zuletzt gesuchten Begriffe.",
                    value = "${Store.recentSearches.size} Einträge",
                    onClick = { Store.clearSearches() },
                )
            }
                            }
                            SettingsCategory.Network -> {
                                settingsSection("Verbindung")
                                item {
                                    SettingRow(
                                        title = "Verbindung testen",
                                        subtitle = "Prüft in ein paar Sekunden, ob Videos auf diesem Gerät und in diesem Netz zuverlässig laufen, und erklärt Probleme (z. B. Fehler 403 oder Ruckeln). Das Ergebnis steht auch im Fehlerprotokoll.",
                                        value = "Testen",
                                        onClick = { dialog = "diagnose" },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Internetadresse für YouTube",
                                        subtitle = "Automatisch: IPv4, und bei einer YouTube-Sperre („kein Bot“) probiert die App von selbst IPv6, falls dein Anschluss das hat. " +
                                            "„IPv6 zuerst“ nutzt es sofort. Hilft, wenn YouTube die gemeinsame IPv4-Adresse deines Anbieters sperrt.",
                                        value = AddressOrder.modeLabel(Store.ipMode),
                                        onClick = {
                                            Store.setIpMode(AddressOrder.nextMode(Store.ipMode))
                                            Net.resetConnections()
                                            YouTubeRepo.forgetAll()
                                        },
                                    )
                                }
                                settingsSection("Handy-Fernbedienung")
                                item {
                                    val address = RemoteServer.addresses().firstOrNull()
                                    SettingRow(
                                        title = "Handy-Fernbedienung",
                                        subtitle = if (RemoteServer.running && address != null) {
                                            "Am Handy im selben WLAN öffnen: http://" + address + ":" + RemoteServer.port + "/?pin=" + Store.remotePin
                                        } else if (RemoteServer.running) {
                                            "Läuft, aber der Fernseher hat keine WLAN-Adresse gefunden."
                                        } else {
                                            "Links abspielen, suchen, steuern und Backup laden – vom Handy im WLAN. Geschützt mit einer PIN."
                                        },
                                        value = if (Store.remoteEnabled) "An" else "Aus",
                                        toggle = Store.remoteEnabled,
                                        onClick = {
                                            Store.setRemoteEnabled(!Store.remoteEnabled)
                                            RemoteServer.sync()
                                        },
                                    )
                                }
                                if (Store.remoteEnabled) {
                                    item {
                                        SettingRow(
                                            title = "Neue PIN für die Fernbedienung",
                                            subtitle = "Aktuelle PIN: " + Store.remotePin,
                                            value = "Neu würfeln",
                                            onClick = { Store.newRemotePin() },
                                        )
                                    }
                                }
                                if (RemoteServer.running) {
                                    item {
                                        SettingRow(
                                            title = "Handy verbinden",
                                            subtitle = "Zeigt einen QR-Code mit der Adresse der Fernbedienung. Die PIN gibst du am Handy selbst ein.",
                                            value = "QR-Code zeigen",
                                            onClick = { dialog = "phone" },
                                        )
                                    }
                                }
                            }
                            SettingsCategory.About -> {
                                settingsSection("Version")
                                item {
                                    val update = Updater.available
                                    SettingRow(
                                        title = "Update",
                                        subtitle = Updater.status ?: if (update != null) {
                                            "Neu: " + update.versionName + (if (update.notes.isNotBlank()) " – " + update.notes else "") +
                                                ". Drücken zum Herunterladen und Installieren."
                                        } else {
                                            "Sucht auf GitHub nach einer neueren Version."
                                        },
                                        value = if (update != null) "Installieren" else "Jetzt prüfen",
                                        onClick = {
                                            scope.launch {
                                                if (Updater.available != null) Updater.install(context) else Updater.check(context, silent = false)
                                            }
                                        },
                                    )
                                }
                                settingsSection("Hilfe")
                                item {
                                    SettingRow(
                                        title = "Fehlerprotokoll",
                                        subtitle = if (CrashLog.exists) {
                                            CrashLog.sizeKb().toString() + " KB gespeichert. Am Handy lässt sich die ganze Datei öffnen (Handy-Fernbedienung). Zeigt auch, wo die App ruckelt."
                                        } else {
                                            "Noch nichts aufgezeichnet. Abstürze und Videos, die nicht abspielbar waren, landen hier. Zeigt auch, wo die App ruckelt."
                                        },
                                        value = "Anzeigen",
                                        onClick = { dialog = "log" },
                                    )
                                }
                                item {
                                    SettingRow(
                                        title = "Einrichtung erneut starten",
                                        subtitle = "Der Assistent vom ersten Start: Aussehen, Wiedergabe und Abos übernehmen.",
                                        value = "Starten",
                                        onClick = { Store.setOnboardingDone(false) },
                                    )
                                }
                                item {
                                    Text(
                                        modifier = Modifier.padding(top = 10.dp),
                                        text = "VexoTube " + Updater.installedName(context) + " · Die Inhalte stammen von YouTube und gehören den jeweiligen Rechteinhabern. " +
                                            "VexoTube ist kein Produkt von YouTube oder Google. " +
                                            "Das Überspringen von Abschnitten nutzt die Community-Datenbank von SponsorBlock, die Dislike-Zahlen stammen von Return YouTube Dislike.",
                                        style = Type.meta,
                                        color = Pal.TextDim,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }


    when (dialog) {
        "new" -> TextEntryDialog(
            title = "Neues Profil",
            initial = "",
            placeholder = "Name",
            onDone = { name ->
                val created = Profiles.add(name)
                dialog = null
                if (created != null) Store.switchProfile(created.id)
            },
            onDismiss = { dialog = null },
        )
        "rename" -> TextEntryDialog(
            title = "Profilname ändern",
            initial = Profiles.active.name,
            placeholder = "Name",
            onDone = { name ->
                Profiles.rename(Profiles.activeId, name)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "pin-new" -> key("pin-new") {
            PinDialog(
                title = "Neue PIN",
                subtitle = "Vier Ziffern wählen",
                onComplete = { entered ->
                    firstPin = entered
                    dialog = "pin-again"
                    true
                },
                onDismiss = { dialog = null },
            )
        }
        "pin-again" -> key("pin-again") {
            PinDialog(
                title = "PIN wiederholen",
                errorText = "Stimmt nicht überein",
                onComplete = { entered ->
                    if (entered == firstPin) {
                        Profiles.setPin(Profiles.activeId, entered)
                        firstPin = ""
                        dialog = null
                        true
                    } else {
                        false
                    }
                },
                onDismiss = { dialog = null },
            )
        }
        "pin-off" -> PinDialog(
            title = "PIN entfernen",
            subtitle = "Zur Bestätigung die aktuelle PIN eingeben",
            onComplete = { entered ->
                if (Profiles.checkPin(Profiles.activeId, entered)) {
                    Profiles.setPin(Profiles.activeId, null)
                    dialog = null
                    true
                } else {
                    false
                }
            },
            onDismiss = { dialog = null },
        )
        "delete" -> NovaDialog("Profil „" + Profiles.active.name + "“ löschen?", onDismiss = { dialog = null }) {
            Text(
                "Abos, Playlists und Verlauf dieses Profils gehen verloren.",
                style = Type.body,
                color = Pal.TextDim,
            )
            DialogItem(text = "Abbrechen", onClick = { dialog = null }, autoFocus = true)
            DialogItem(
                text = "Ja, löschen",
                onClick = {
                    val id = Profiles.activeId
                    dialog = null
                    Store.switchProfile(Profiles.MAIN)
                    Profiles.delete(id)
                },
            )
        }
        "hidden" -> HiddenChannelsDialog(onDismiss = { dialog = null })
        "phone" -> PhoneConnectDialog(onDismiss = { dialog = null })
        "diagnose" -> DiagnoseDialog(onDismiss = { dialog = null })
        "log" -> NovaDialog("Fehlerprotokoll", onDismiss = { dialog = null }, width = 760.dp) {
            DialogItem(text = "Schließen", onClick = { dialog = null }, autoFocus = true)
            DialogItem(
                text = "Protokoll löschen",
                onClick = {
                    CrashLog.clear()
                    dialog = null
                },
            )
            // Kurzfassung statt des Endes der Datei: So steht der Fehlername oben und ist auf dem Foto zu lesen.
            if (CrashLog.exists) {
                Text("Letzter Eintrag", style = Type.button, color = Pal.Text)
                Text(CrashLog.summary(), style = Type.meta, color = Pal.TextDim)
                val earlier = CrashLog.headlines(6)
                if (earlier.size > 1) {
                    Text("Alle Einträge (neuester unten)", style = Type.button, color = Pal.Text)
                    Text(earlier.joinToString("\n"), style = Type.meta, color = Pal.TextDim)
                }
            } else {
                Text("Keine Abstürze oder Fehler aufgezeichnet.", style = Type.meta, color = Pal.TextDim)
            }
            // Ruckel-Messung (nur im Speicher, nicht im Protokoll). Beim Öffnen einmal gelesen, damit sich die Zeilen
            // während des Ablesens nicht ändern. Fokussierbar, damit die Fernbedienung bis hierher scrollen kann.
            val jank = remember { JankMeter.report() }
            Column(Modifier.focusable(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ruckeln seit dem App-Start", style = Type.button, color = Pal.Text)
                if (jank.isEmpty()) {
                    Text(
                        "Noch zu wenig Daten. Die App eine Weile benutzen und erneut öffnen.",
                        style = Type.meta,
                        color = Pal.TextDim,
                    )
                } else {
                    Text(JankBook.LEGEND, style = Type.meta, color = Pal.TextDim)
                    Text(jank.joinToString("\n"), style = Type.meta, color = Pal.TextDim)
                }
            }
        }
        else -> Unit
    }
}

/** Kurze Zusammenfassung unter dem Namen einer Kategorie. */
private fun settingsHint(category: SettingsCategory, context: android.content.Context): String = when (category) {
    SettingsCategory.General -> "Animationen: " + UiTuning.motionLabel(Store.motionLevel)
    SettingsCategory.Playback -> "Bis " + heightLabel(Store.maxHeight)
    SettingsCategory.Audio -> if (Store.audioTrackPreference == 1) "Gerätesprache" else "Originalsprache"
    SettingsCategory.Content -> if (Store.personalHome) "Startseite nach Verlauf" else "Standard-Startseite"
    SettingsCategory.Account -> Profiles.active.name
    SettingsCategory.Data -> Store.subs.size.toString() + " Abos"
    SettingsCategory.Network -> if (RemoteServer.running) "Fernbedienung an" else "Fernbedienung aus"
    SettingsCategory.About -> if (Updater.available != null) "Update bereit" else "Version " + Updater.installedName(context)
}
