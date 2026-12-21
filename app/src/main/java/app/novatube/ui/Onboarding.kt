package app.novatube.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.novatube.data.Store
import app.novatube.remote.RemoteServer
import kotlinx.coroutines.delay

/** Anzahl der Seiten des Einrichtungs-Assistenten. */
private const val PAGE_COUNT = 5

private const val PAGE_WELCOME = 0
private const val PAGE_LOOK = 1
private const val PAGE_PLAYBACK = 2
private const val PAGE_SUBS = 3
private const val PAGE_DONE = 4

/**
 * Spiegel der Akzentfarben aus [Pal] (Theme.kt, gleiche Reihenfolge wie [Pal.accentNames]), damit die
 * Auswahl die Farben zeigen kann, bevor sie gewählt sind.
 */
private val accentSwatches = listOf(
    Color(0xFFFF0000),
    Color(0xFF3EA6FF),
    Color(0xFF2BA640),
    Color(0xFFFF8A00),
    Color(0xFFA56BFF),
)

/** Wählbare Höchstauflösungen im Assistenten (Höhe in Pixeln, Beschriftung). */
private val heightChoices = listOf(720 to "720p", 1080 to "1080p", 1440 to "1440p", 2160 to "4K")

/** Etwas größere Texte als in den Listen: Der Assistent wird vom Sofa aus gelesen. */
private val bodyLarge = TextStyle(
    fontSize = 16.sp,
    lineHeight = 23.sp,
    fontWeight = Type.body.fontWeight,
)
private val pageTitle = Type.hero.copy(fontSize = 36.sp, lineHeight = 40.sp)

/**
 * Einrichtungs-Assistent beim ersten Start: Willkommen, Aussehen, Wiedergabe, Abos übernehmen, Fertig.
 * Komplett mit der Fernbedienung bedienbar. Am Ende (oder bei „Überspringen“) wird [Store.onboardingDone] gesetzt;
 * die Oberfläche wechselt dann von selbst in die App.
 */
@Composable
fun Onboarding(onFinished: () -> Unit = {}) {
    var page by remember { mutableIntStateOf(PAGE_WELCOME) }
    var forward by remember { mutableStateOf(true) }
    // Seite „Abos“: Wurde „Handy verbinden“ schon gedrückt? Und ein Zähler, um die WLAN-Adresse neu zu suchen.
    var phoneTried by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    val primaryFocus = remember { FocusRequester() }
    // Je Seite ein Ziel für „nach oben“ aus der Knopfleiste (die aktuelle Auswahl der Seite).
    val optionFocus = remember { List(PAGE_COUNT) { FocusRequester() } }

    val url = rememberRemoteUrl(refresh)
    val connected = url != null

    fun finish() {
        Store.setOnboardingDone(true)
        onFinished()
    }

    fun go(to: Int) {
        val target = to.coerceIn(0, PAGE_COUNT - 1)
        if (target == page) return
        forward = target > page
        page = target
    }

    // Zurück geht eine Seite zurück; auf der ersten Seite passiert nichts (der Assistent lässt sich nur überspringen).
    BackHandler { if (page > PAGE_WELCOME) go(page - 1) }

    // Beim Öffnen jeder Seite bekommt der Haupt-Knopf den Fokus (das Ziel braucht einen Moment, bis es platziert ist).
    LaunchedEffect(page) {
        repeat(15) {
            delay(70)
            val ok = try {
                primaryFocus.requestFocus()
            } catch (e: Exception) {
                false
            }
            if (ok) return@LaunchedEffect
        }
    }

    val primaryLabel: String
    val primaryAction: () -> Unit
    when (page) {
        PAGE_WELCOME -> {
            primaryLabel = "Los geht's"
            primaryAction = { go(page + 1) }
        }
        PAGE_SUBS -> {
            if (connected) {
                primaryLabel = "Weiter"
                primaryAction = { go(page + 1) }
            } else if (RemoteServer.running) {
                primaryLabel = "Adresse neu suchen"
                primaryAction = { refresh++ }
            } else {
                primaryLabel = "Handy verbinden"
                primaryAction = {
                    enableRemote()
                    phoneTried = true
                    refresh++
                }
            }
        }
        PAGE_DONE -> {
            primaryLabel = "VexoTube starten"
            primaryAction = { finish() }
        }
        else -> {
            primaryLabel = "Weiter"
            primaryAction = { go(page + 1) }
        }
    }

    val upTarget = if (page == PAGE_LOOK || page == PAGE_PLAYBACK) optionFocus[page] else null
    val navFocus = if (upTarget != null) Modifier.focusProperties { up = upTarget } else Modifier

    Box(Modifier.fillMaxSize()) {
        Aurora()
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 72.dp, vertical = 32.dp),
        ) {
            StepDots(page)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                // Jede Seite blendet weich ein und gleitet dabei ein Stück aus der Richtung herein, aus der man kommt.
                key(page) {
                    PageEnter(forward) {
                        when (page) {
                            PAGE_WELCOME -> WelcomePage()
                            PAGE_LOOK -> LookPage(optionFocus[PAGE_LOOK])
                            PAGE_PLAYBACK -> PlaybackPage(optionFocus[PAGE_PLAYBACK])
                            PAGE_SUBS -> SubsPage(connected, phoneTried, refresh)
                            else -> DonePage(connected)
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (page > PAGE_WELCOME) {
                    NovaButton(text = "Zurück", onClick = { go(page - 1) }, modifier = navFocus)
                    Spacer(Modifier.width(12.dp))
                }
                if (page < PAGE_DONE) {
                    NovaButton(text = "Einrichtung überspringen", onClick = { finish() }, modifier = navFocus)
                }
                Spacer(Modifier.weight(1f))
                NovaButton(
                    text = primaryLabel,
                    onClick = primaryAction,
                    primary = true,
                    modifier = Modifier
                        .focusRequester(primaryFocus)
                        .then(navFocus),
                )
            }
        }
    }
}

// ---------- Rahmen ----------

/** Punkte oben: Die aktuelle Seite ist ein breiter Strich in der Akzentfarbe, die Breite federt weich nach. */
@Composable
private fun StepDots(page: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(PAGE_COUNT) { i ->
            val dotWidth by animateDpAsState(
                if (i == page) 30.dp else 8.dp,
                spring(dampingRatio = 0.72f, stiffness = 420f),
                label = "dotWidth",
            )
            val color by animateColorAsState(
                when {
                    i == page -> Pal.Accent
                    i < page -> Color(0x80FFFFFF)
                    else -> Color(0x33FFFFFF)
                },
                tween(240),
                label = "dotColor",
            )
            Box(
                Modifier
                    .padding(end = 6.dp)
                    .height(8.dp)
                    .width(dotWidth)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text("Schritt " + (page + 1) + " von " + PAGE_COUNT, style = Type.meta, color = Pal.TextDim)
    }
}

/** Neue Seite: blendet ein und gleitet aus der Richtung herein, aus der man gekommen ist. */
@Composable
private fun PageEnter(forward: Boolean, content: @Composable () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(420, easing = Motion.decelerate)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = progress.value
                translationX = (1f - progress.value) * 48.dp.toPx() * (if (forward) 1f else -1f)
            },
    ) {
        content()
    }
}

/** Seite mit Titel, kurzem Text, Inhalt links und optional einer Fläche rechts (Vorschau, QR-Code). */
@Composable
private fun PageLayout(
    title: String,
    subtitle: String?,
    side: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = pageTitle, color = Pal.Text)
            if (subtitle != null) {
                Spacer(Modifier.height(10.dp))
                Text(subtitle, style = bodyLarge, color = Pal.TextDim, modifier = Modifier.widthIn(max = 640.dp))
            }
            Spacer(Modifier.height(22.dp))
            content()
        }
        if (side != null) {
            Spacer(Modifier.width(40.dp))
            Box(Modifier.width(340.dp), contentAlignment = Alignment.Center) { side() }
        }
    }
}

// ---------- Bausteine ----------

/** Auswahl-Kapsel (z. B. 1080p): die gewählte ist in der Akzentfarbe, die fokussierte weiß. */
@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Focusable(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        focusedScale = 1.07f,
        ring = false,
    ) { focused ->
        val bg by animateColorAsState(
            when {
                focused -> Color.White
                selected -> Pal.Accent
                else -> Color(0x26FFFFFF)
            },
            tween(140),
            label = "chipBg",
        )
        val fg = if (focused) Color(0xFF0B0B14) else Color.White
        Row(
            Modifier
                .background(bg)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Text("✓", style = Type.button, color = fg)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = Type.button.copy(fontSize = 16.sp), color = fg, maxLines = 1)
        }
    }
}

/** Runde Farbfläche zur Wahl der Akzentfarbe. */
@Composable
private fun AccentSwatch(color: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Focusable(
        onClick = onClick,
        modifier = modifier.size(56.dp),
        shape = CircleShape,
        focusedScale = 1.14f,
    ) { _ ->
        Box(Modifier.fillMaxSize().background(color), contentAlignment = Alignment.Center) {
            if (selected) Text("✓", style = Type.rowTitle, color = Color.White)
        }
    }
}

/** Kleiner Schalter, dessen Knopf mit einer leichten Feder hin und her gleitet. */
@Composable
private fun MiniSwitch(on: Boolean) {
    val x by animateDpAsState(if (on) 22.dp else 0.dp, spring(dampingRatio = 0.7f, stiffness = 520f), label = "switchX")
    val bg by animateColorAsState(if (on) Pal.Accent else Color(0x40FFFFFF), tween(180), label = "switchBg")
    Box(
        Modifier
            .size(width = 54.dp, height = 31.dp)
            .clip(CircleShape)
            .background(bg)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(25.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** Zeile mit Titel, Erklärung und Schalter (An/Aus). */
@Composable
private fun SwitchRow(title: String, subtitle: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Focusable(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 700.dp),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.02f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x2EFFFFFF) else Color(0x12FFFFFF))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.rowTitle, color = Pal.Text)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = Type.body, color = Pal.TextDim)
            }
            Spacer(Modifier.width(18.dp))
            MiniSwitch(on)
        }
    }
}

/** Kleine Karte mit einer Bedienhilfe (Taste + Wirkung). */
@Composable
private fun HintCard(keyText: String, text: String) {
    Column(
        Modifier
            .width(350.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Pal.Surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Pal.SurfaceHi)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(keyText, style = Type.button, color = Pal.Text)
        }
        Text(text, style = Type.body, color = Pal.TextDim)
    }
}

// ---------- Seiten ----------

/** a) Willkommen: Logo, ein Satz, und die zwei wichtigsten Handgriffe. */
@Composable
private fun WelcomePage() {
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f)) }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .size(80.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Pal.Accent),
            contentAlignment = Alignment.Center,
        ) {
            PlayGlyph(Color.White, Modifier.size(48.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Willkommen bei VexoTube",
            style = Type.hero.copy(fontSize = 40.sp, lineHeight = 44.sp),
            color = Pal.Text,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "VexoTube bringt YouTube auf deinen Fernseher: Videos suchen, Kanäle abonnieren und ansehen, " +
                "ganz ohne Google-Konto und mit der Fernbedienung.",
            style = bodyLarge,
            color = Pal.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 640.dp),
        )
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            HintCard(
                "OK lange drücken",
                "Öffnet das Menü zu einem Video: später ansehen, zur Playlist, zum Kanal und mehr.",
            )
            HintCard(
                "Im Player nach unten",
                "Zeigt ähnliche Videos zu dem, was gerade läuft.",
            )
        }
    }
}

/** b) Aussehen: Akzentfarbe und Reines Schwarz, mit Vorschau (alles hier liest die Farben live aus dem Store). */
@Composable
private fun LookPage(optionFocus: FocusRequester) {
    val selected = Store.accentTheme.coerceIn(0, accentSwatches.size - 1)
    PageLayout(
        title = "So soll es aussehen",
        subtitle = "Wähle eine Akzentfarbe. Die Vorschau ändert sich sofort.",
        side = { LookPreview() },
    ) {
        Text("Akzentfarbe", style = Type.rowTitle, color = Pal.Text)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            accentSwatches.forEachIndexed { i, color ->
                AccentSwatch(
                    color = color,
                    selected = i == selected,
                    onClick = { Store.setAccentTheme(i) },
                    modifier = if (i == selected) Modifier.focusRequester(optionFocus) else Modifier,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Gewählt: " + Pal.accentNames.getOrElse(selected) { "" },
            style = Type.body,
            color = Pal.TextDim,
        )
        Spacer(Modifier.height(18.dp))
        SwitchRow(
            title = "Reines Schwarz",
            subtitle = "Tiefschwarzer Hintergrund, schöner auf OLED-Fernsehern.",
            on = Store.oledBlack,
            onClick = { Store.setOledBlack(!Store.oledBlack) },
        )
    }
}

/** Kleine Nachbildung einer Videokarte, damit man Farbe und Hintergrund gleich sieht. */
@Composable
private fun LookPreview() {
    val accent by animateColorAsState(Pal.Accent, tween(260), label = "previewAccent")
    val surface by animateColorAsState(Pal.Surface, tween(260), label = "previewSurface")
    val bg by animateColorAsState(Pal.Bg, tween(260), label = "previewBg")
    val bar by animateColorAsState(Pal.SurfaceHi, tween(260), label = "previewBar")
    Column(
        Modifier
            .width(320.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Vorschau", style = Type.meta, color = Pal.TextDim)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(bg),
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Color(0x66FFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                PlayGlyph(Color.White, Modifier.size(28.dp))
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color(0x40FFFFFF)),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.6f)
                    .height(5.dp)
                    .background(accent),
            )
        }
        Box(
            Modifier
                .fillMaxWidth(0.9f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(bar),
        )
        Box(
            Modifier
                .fillMaxWidth(0.55f)
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(bar),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Abonniert", style = Type.button, color = Color.White)
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x26FFFFFF))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text("Später ansehen", style = Type.button, color = Pal.Text)
            }
        }
    }
}

/** c) Wiedergabe: höchste Auflösung und automatische Qualität. */
@Composable
private fun PlaybackPage(optionFocus: FocusRequester) {
    val current = Store.maxHeight
    val selectedIndex = heightChoices.indexOfFirst { it.first == current }.let { if (it < 0) 1 else it }
    PageLayout(
        title = "Wiedergabe",
        subtitle = "Wie scharf sollen Videos höchstens starten? Im Player lässt sich das jederzeit ändern.",
    ) {
        Text("Höchste Auflösung", style = Type.rowTitle, color = Pal.Text)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            heightChoices.forEachIndexed { i, (pixels, label) ->
                Chip(
                    text = label,
                    selected = current == pixels,
                    onClick = { Store.setMaxHeight(pixels) },
                    modifier = if (i == selectedIndex) Modifier.focusRequester(optionFocus) else Modifier,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            when (current) {
                720 -> "Spart Daten, das Bild ist etwas weicher."
                1080 -> "Ein guter Wert für die meisten Fernseher und Netze."
                1440 -> "Schärfer, braucht aber ein schnelleres Netz."
                2160 -> "Sehr scharf. Braucht ein schnelles Netz und einen Fernseher, der 4K flüssig abspielt."
                else -> "Eigener Wert aus den Einstellungen: " + current + "p."
            },
            style = Type.body,
            color = Pal.TextDim,
        )
        Spacer(Modifier.height(24.dp))
        SwitchRow(
            title = "Automatische Qualität",
            subtitle = "Ruckelt ein Video wegen langsamem Netz, wird die Auflösung selbst gesenkt und später vorsichtig wieder angehoben.",
            on = Store.autoQuality,
            onClick = { Store.setAutoQuality(!Store.autoQuality) },
        )
    }
}

/** d) Abos übernehmen: Erklärung und Knopf „Handy verbinden“ mit QR-Code. */
@Composable
private fun SubsPage(connected: Boolean, phoneTried: Boolean, refresh: Int) {
    PageLayout(
        title = "Abos übernehmen",
        subtitle = "Du hast Abos bei YouTube, NewPipe oder FreeTube? Lade sie als Datei in VexoTube.",
        side = {
            Column(
                Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Pal.Surface)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when {
                    connected -> {
                        PhoneConnectInfo(horizontal = false, qrSize = 190.dp, refresh = refresh)
                        Text(
                            "Abos in VexoTube: " + Store.subs.size,
                            style = Type.button,
                            color = Pal.AccentSoft,
                        )
                    }
                    RemoteServer.running -> PhoneConnectInfo(refresh = refresh)
                    phoneTried -> Text(
                        "Die Fernbedienung ließ sich nicht starten, weil alle Ports (8765 bis 8775) belegt sind. " +
                            "Du kannst die Abos später in den Einstellungen übernehmen.",
                        style = Type.body,
                        color = Pal.TextDim,
                    )
                    else -> Text(
                        "Hier erscheint der QR-Code, sobald du „Handy verbinden“ drückst.",
                        style = Type.body,
                        color = Pal.TextDim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(vertical = 70.dp),
                    )
                }
            }
        },
    ) {
        val steps = listOf(
            "„Handy verbinden“ drücken und den QR-Code scannen.",
            "Am Handy die PIN eingeben.",
            "Unter „Abos importieren“ die Datei wählen (YouTube: Abo-Datei aus Google Takeout, NewPipe und FreeTube: Export-Datei).",
        )
        steps.forEachIndexed { i, step ->
            Row(Modifier.padding(bottom = 6.dp)) {
                Text((i + 1).toString() + ".", style = bodyLarge, color = Pal.AccentSoft, modifier = Modifier.width(26.dp))
                Text(step, style = bodyLarge, color = Pal.Text)
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x14FFFFFF))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Gut zu wissen", style = Type.button, color = Pal.Text)
            Text(
                "Das ist ein Import, keine Anmeldung: Dein Google-Konto wird nicht verbunden, die Abos werden einmal " +
                    "kopiert. Was du später bei YouTube abonnierst, musst du erneut importieren. " +
                    "Die Fernbedienung bleibt an, bis du sie in den Einstellungen ausschaltest.",
                style = Type.body,
                color = Pal.TextDim,
            )
        }
    }
}

/** e) Fertig: kurze Zusammenfassung dessen, was gewählt wurde. */
@Composable
private fun DonePage(connected: Boolean) {
    val pop = remember { Animatable(0.5f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 240f)) }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .size(64.dp)
                .clip(CircleShape)
                .background(Pal.Accent),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(38.dp)) {
                val stroke = 5.dp.toPx()
                val a = Offset(size.width * 0.14f, size.height * 0.54f)
                val b = Offset(size.width * 0.40f, size.height * 0.78f)
                val c = Offset(size.width * 0.88f, size.height * 0.24f)
                drawLine(Color.White, a, b, stroke, StrokeCap.Round)
                drawLine(Color.White, b, c, stroke, StrokeCap.Round)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Alles bereit", style = Type.hero.copy(fontSize = 40.sp, lineHeight = 44.sp), color = Pal.Text)
        Spacer(Modifier.height(6.dp))
        Text(
            "Alles lässt sich später in den Einstellungen ändern, auch die Einrichtung selbst.",
            style = bodyLarge,
            color = Pal.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 760.dp),
        )
        Spacer(Modifier.height(18.dp))
        val resolution = heightChoices.firstOrNull { it.first == Store.maxHeight }?.second ?: (Store.maxHeight.toString() + "p")
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Pal.Surface)
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SummaryLine("Akzentfarbe", Pal.accentNames.getOrElse(Store.accentTheme) { "" })
            SummaryLine("Reines Schwarz", if (Store.oledBlack) "An" else "Aus")
            SummaryLine("Höchste Auflösung", resolution)
            SummaryLine("Automatische Qualität", if (Store.autoQuality) "An" else "Aus")
            SummaryLine("Handy-Fernbedienung", if (connected) "An" else if (RemoteServer.running) "An, ohne WLAN-Adresse" else "Aus")
            SummaryLine("Abos", Store.subs.size.toString())
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.body, color = Pal.TextDim, modifier = Modifier.weight(1f))
        Text(value, style = Type.button, color = Pal.Text)
    }
}
