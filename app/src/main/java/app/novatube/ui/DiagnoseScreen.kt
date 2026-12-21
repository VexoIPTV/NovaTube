package app.novatube.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.novatube.data.DiagLine
import app.novatube.data.DiagSummary
import app.novatube.data.Diagnose
import app.novatube.data.Light
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val AmberColor = Color(0xFFFFB020)
private val RedColor = Color(0xFFFF5A52)

private fun lightColor(light: Light): Color = when (light) {
    Light.Ok -> Pal.Green
    Light.Hint -> AmberColor
    Light.Problem -> RedColor
}

private fun headline(light: Light): String = when (light) {
    Light.Ok -> "Alles in Ordnung"
    Light.Hint -> "Hinweis"
    Light.Problem -> "Problem gefunden"
}

/**
 * „Verbindung testen“: Vollbild-Fenster, in dem die Prüfungen Zeile für Zeile erscheinen.
 * Links steht die Gesamt-Ampel mit der Empfehlung und den Knöpfen, rechts die einzelnen Ergebnisse.
 * „Erneut testen“ hat beim Öffnen den Fokus, Zurück schließt das Fenster.
 */
@Composable
fun DiagnoseDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val lines = remember { mutableStateListOf<DiagLine>() }
    var summary by remember { mutableStateOf<DiagSummary?>(null) }
    var stepText by remember { mutableStateOf("Starte …") }
    var progress by remember { mutableFloatStateOf(0f) }
    var round by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val again = remember { FocusRequester() }
    // Zeilen, die schon eingeblendet wurden: beim Zurückscrollen soll nichts erneut einfliegen.
    val shown = remember { HashSet<String>() }

    LaunchedEffect(round) {
        lines.clear()
        shown.clear()
        summary = null
        progress = 0f
        stepText = "Starte …"
        var lastReveal = 0L
        val result = try {
            Diagnose.run(
                context = context,
                onStep = { text, fraction ->
                    stepText = text
                    progress = fraction
                },
                onLine = { line ->
                    // Zeile für Zeile: mindestens 150 ms Abstand, damit man den Ablauf verfolgen kann.
                    val wait = 150L - (android.os.SystemClock.elapsedRealtime() - lastReveal)
                    if (wait > 0L) delay(wait)
                    lines.add(line)
                    lastReveal = android.os.SystemClock.elapsedRealtime()
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            DiagSummary(Light.Hint, "Der Test ist unerwartet abgebrochen. Bitte noch einmal versuchen.")
        }
        summary = result
    }

    val running = summary == null

    // Während des Tests mit der neuesten Zeile mitscrollen, danach wieder nach oben.
    LaunchedEffect(lines.size, running) {
        if (running) {
            delay(60)
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            if (last != null) {
                val overflow = last.offset + last.size - info.viewportEndOffset
                if (overflow > 0) {
                    listState.animateScrollBy(overflow.toFloat(), tween(320, easing = Motion.decelerate))
                }
            }
        } else {
            listState.animateScrollToItem(0)
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalFocusMemory provides null) {
            val appear = remember { Animatable(0f) }
            LaunchedEffect(Unit) { appear.animateTo(1f, tween(300, easing = Motion.decelerate)) }
            // Der Fokus soll gleich beim Öffnen auf „Erneut testen“ liegen (das Fenster braucht einen Moment).
            LaunchedEffect(Unit) {
                repeat(15) {
                    delay(70)
                    try {
                        again.requestFocus()
                        return@LaunchedEffect
                    } catch (e: Exception) {
                        // noch nicht bereit, nächster Versuch
                    }
                }
            }
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = appear.value }
                    .background(Pal.Bg.copy(alpha = 0.97f))
                    .padding(horizontal = 56.dp, vertical = 32.dp),
            ) {
                // ---------- links: Ergebnis und Knöpfe ----------
                Column(
                    Modifier
                        .width(340.dp)
                        .fillMaxHeight(),
                ) {
                    Text("Verbindung testen", style = Type.hero, color = Pal.Text)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Prüft Netz, Videoadresse, Tempo und Gerät. Das dauert einige Sekunden.",
                        style = Type.body,
                        color = Pal.TextDim,
                    )
                    Spacer(Modifier.height(22.dp))
                    SummaryBlock(summary = summary, step = stepText, progress = progress)
                    Spacer(Modifier.weight(1f))
                    NovaButton(
                        text = "Erneut testen",
                        onClick = { round += 1 },
                        primary = true,
                        modifier = Modifier.focusRequester(again),
                    )
                    Spacer(Modifier.height(10.dp))
                    NovaButton(text = "Schließen", onClick = onDismiss)
                }

                Spacer(Modifier.width(36.dp))

                // ---------- rechts: die einzelnen Prüfungen ----------
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(count = lines.size, key = { "$round-$it" }) { index ->
                        val line = lines.getOrNull(index)
                        if (line != null) {
                            val key = "$round-$index"
                            val first = remember(key) { shown.add(key) }
                            LineRow(line = line, animate = first)
                        }
                    }
                    if (running) {
                        item(key = "pending-$round") { PendingRow(stepText) }
                    }
                }
            }
        }
    }
}

/** Die Gesamt-Ampel mit Empfehlung; solange der Test läuft, ein Ladekreis mit Fortschrittsbalken. */
@Composable
private fun SummaryBlock(summary: DiagSummary?, step: String, progress: Float) {
    val target = if (summary != null) lightColor(summary.light) else Color(0xFF8A8A8A)
    val tint by animateColorAsState(target, tween(400), label = "summaryTint")
    val fraction by animateFloatAsState(progress, tween(450, easing = Motion.decelerate), label = "diagProgress")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (summary != null) {
                LightIcon(summary.light, 34.dp)
            } else {
                SpinnerIcon(34.dp, tint)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                if (summary != null) headline(summary.light) else "Prüfung läuft",
                style = Type.rowTitle,
                color = Pal.Text,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (summary != null) summary.text else step,
            style = Type.body,
            color = if (summary != null) Pal.Text else Pal.TextDim,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0x26FFFFFF)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(tint),
            )
        }
        if (summary != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Das Ergebnis steht auch im Fehlerprotokoll (Einstellungen).",
                style = Type.meta,
                color = Pal.TextDim,
            )
        }
    }
}

/** Eine Ergebniszeile: Ampel, Name und Wert. Sie gleitet beim Erscheinen sanft von rechts herein. */
@Composable
private fun LineRow(line: DiagLine, animate: Boolean) {
    val appear = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (appear.value < 1f) appear.animateTo(1f, tween(340, easing = Motion.decelerate))
    }
    Focusable(
        onClick = {},
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = appear.value
                translationX = (1f - appear.value) * 36.dp.toPx()
            },
        shape = RoundedCornerShape(12.dp),
        focusedScale = 1.01f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x2EFFFFFF) else Color(0x12FFFFFF))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LightIcon(line.light, 22.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                line.title,
                style = Type.button,
                color = Pal.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(190.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                line.value,
                style = Type.body,
                color = if (line.light == Light.Ok) Pal.TextDim else lightColor(line.light),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Platzhalter für die Prüfung, die gerade läuft. */
@Composable
private fun PendingRow(step: String) {
    val transition = rememberInfiniteTransition(label = "pending")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "pendingPulse",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = pulse }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpinnerIcon(22.dp, Color(0xFF8A8A8A))
        Spacer(Modifier.width(12.dp))
        Text(step, style = Type.body, color = Pal.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Runde Ampel mit Zeichen (Haken, Ausrufezeichen, Kreuz), damit sie auch ohne Farbe lesbar ist. */
@Composable
private fun LightIcon(light: Light, size: Dp) {
    val color = lightColor(light)
    Canvas(Modifier.size(size)) {
        drawCircle(color)
        val s = this.size.minDimension
        val ink = Color(0xFF101010)
        val stroke = Stroke(width = s * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (light) {
            Light.Ok -> {
                val check = Path().apply {
                    moveTo(s * 0.28f, s * 0.52f)
                    lineTo(s * 0.44f, s * 0.68f)
                    lineTo(s * 0.74f, s * 0.34f)
                }
                drawPath(check, ink, style = stroke)
            }
            Light.Hint -> {
                drawLine(ink, Offset(s * 0.5f, s * 0.24f), Offset(s * 0.5f, s * 0.56f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
                drawCircle(ink, radius = s * 0.07f, center = Offset(s * 0.5f, s * 0.73f))
            }
            Light.Problem -> {
                drawLine(ink, Offset(s * 0.32f, s * 0.32f), Offset(s * 0.68f, s * 0.68f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
                drawLine(ink, Offset(s * 0.68f, s * 0.32f), Offset(s * 0.32f, s * 0.68f), strokeWidth = s * 0.12f, cap = StrokeCap.Round)
            }
        }
    }
}

/** Drehender Bogen für „läuft gerade“. */
@Composable
private fun SpinnerIcon(size: Dp, color: Color) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "spinnerAngle",
    )
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension
        val width = s * 0.12f
        drawArc(
            color = color.copy(alpha = 0.25f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(width / 2f, width / 2f),
            size = androidx.compose.ui.geometry.Size(s - width, s - width),
            style = Stroke(width = width),
        )
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 100f,
            useCenter = false,
            topLeft = Offset(width / 2f, width / 2f),
            size = androidx.compose.ui.geometry.Size(s - width, s - width),
            style = Stroke(width = width, cap = StrokeCap.Round),
        )
    }
}
