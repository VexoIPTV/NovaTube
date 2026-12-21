package app.novatube.ui

import androidx.compose.animation.core.LinearEasing
import kotlinx.coroutines.delay
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.compositionLocalOf
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest

/**
 * Basis für alles, was per Fernbedienung fokussiert werden kann:
 * sanfter Zoom, leuchtender Rand und Schatten im Akzentton, sobald der Fokus draufliegt.
 */
/**
 * Merkt sich, welches Element in einem Bildschirm zuletzt den Fokus hatte, damit der Fokus dorthin zurückkehrt,
 * wenn man aus einem Video oder Kanal wieder zurückgeht.
 */
class FocusMemory {
    var last: FocusRequester? = null

    suspend fun restore() {
        repeat(8) {
            val target = last ?: return
            val ok = try {
                target.requestFocus()
            } catch (e: Exception) {
                false
            }
            if (ok) return
            delay(80)
        }
    }
}

val LocalFocusMemory = compositionLocalOf<FocusMemory?> { null }

@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.06f,
    ring: Boolean = true,
    onFocusChange: (Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    content: @Composable BoxScope.(Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    // Merkt sich, dass ein langer Druck schon behandelt wurde, damit beim Loslassen kein Klick folgt.
    val longHandled = remember { BooleanArray(1) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, Motion.focusScale, label = "focusScale")
    val glow by animateFloatAsState(if (focused) 1f else 0f, Motion.tween(200, Motion.decelerate), label = "focusGlow")
    val interaction = remember { MutableInteractionSource() }
    val memory = LocalFocusMemory.current
    val ownRequester = remember { FocusRequester() }

    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            // Schatten nur beim vergrößerten, fokussierten Element und mit fester Stärke:
            // ein ständig animierter Schatten ist auf schwächeren Fernsehern der größte Ruckler.
            .then(
                if (focused && focusedScale > 1f && Motion.shadows) {
                    Modifier.shadow(
                        elevation = 14.dp,
                        shape = shape,
                        ambientColor = Color.Black,
                        spotColor = Color.Black,
                    )
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .then(
                if (ring) {
                    Modifier.border(3.dp, Color.White.copy(alpha = glow), shape)
                } else {
                    Modifier
                },
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) memory?.last = ownRequester
                onFocusChange(it.isFocused)
            }
            .then(
                if (onLongClick != null) {
                    Modifier.onPreviewKeyEvent { e ->
                        val code = e.nativeKeyEvent.keyCode
                        val center = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                            code == AndroidKeyEvent.KEYCODE_ENTER ||
                            code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                        val down = e.type == KeyEventType.KeyDown
                        when {
                            down && center && e.nativeKeyEvent.repeatCount == 0 -> {
                                longHandled[0] = false
                                false
                            }
                            down && (code == AndroidKeyEvent.KEYCODE_MENU || (center && e.nativeKeyEvent.isLongPress)) -> {
                                longHandled[0] = true
                                onLongClick()
                                true
                            }
                            down && center && longHandled[0] -> true
                            e.type == KeyEventType.KeyUp && center && longHandled[0] -> {
                                longHandled[0] = false
                                true
                            }
                            else -> false
                        }
                    }
                } else {
                    Modifier
                },
            )
            .focusRequester(ownRequester)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        content(focused)
    }
}

/** Runder Knopf mit Text, bei Fokus weiß. */
@Composable
fun NovaButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    leading: (@Composable (Color) -> Unit)? = null,
    onFocusChange: (Boolean) -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    Focusable(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(50),
        focusedScale = 1.05f,
        ring = false,
        onFocusChange = onFocusChange,
        onLongClick = onLongClick,
    ) { focused ->
        val bg by animateColorAsState(
            when {
                focused -> Color.White
                primary -> Pal.Accent
                else -> Color(0x33FFFFFF)
            },
            Motion.tween(140),
            label = "buttonBg",
        )
        val fg = if (focused) Color(0xFF0B0B14) else Pal.Text
        Row(
            Modifier
                .background(bg)
                .padding(horizontal = 18.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading(fg)
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = Type.button, color = fg, maxLines = 1)
        }
    }
}

@Composable
fun Thumb(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    AsyncImage(
        model = ImageRequest.Builder(context).data(url).crossfade(Motion.duration(260)).build(),
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier.background(Pal.SurfaceHi),
    )
}

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Pal.Live)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text("LIVE", style = Type.badge, color = Color.White)
    }
}

@Composable
fun DurationBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0xCC000000))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, style = Type.badge, color = Color.White)
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier = modifier.size(36.dp),
        color = Pal.AccentSoft,
        strokeWidth = 3.dp,
    )
}

@Composable
fun rememberPulse(): State<Float> {
    val transition = rememberInfiniteTransition(label = "pulse")
    return transition.animateFloat(
        initialValue = 0.30f,
        targetValue = 0.70f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulseValue",
    )
}

/** Ladeplatzhalter mit einem hellen Streifen, der von links nach rechts wandert. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(12.dp)) {
    // Bei „Reduziert“ und „Aus“ bleibt der Platzhalter ruhig, ohne wandernden Streifen.
    if (!Motion.shimmer) {
        Box(
            modifier
                .clip(shape)
                .background(Pal.Surface),
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    val sweep by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeat(),
        label = "shimmerValue",
    )
    Box(
        modifier
            .clip(shape)
            .background(Pal.Surface)
            .drawBehind {
                val w = size.width
                drawRect(
                    Brush.linearGradient(
                        colors = listOf(Color.Transparent, Color(0x33FFFFFF), Color.Transparent),
                        start = Offset(w * sweep, 0f),
                        end = Offset(w * (sweep + 0.6f), size.height * 0.4f),
                    ),
                )
            },
    )
}

private fun infiniteRepeat() = infiniteRepeatable<Float>(tween(1300, easing = LinearEasing), RepeatMode.Restart)

@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    title: String = "Das hat nicht geklappt",
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = Type.screenTitle, color = Pal.Text)
        Spacer(Modifier.height(8.dp))
        Text(
            message,
            style = Type.body,
            color = Pal.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 80.dp),
        )
        if (onRetry != null) {
            Spacer(Modifier.height(20.dp))
            NovaButton("Erneut versuchen", onRetry, primary = true)
        }
    }
}

/** Ruhiger, einfarbiger Hintergrund. */
@Composable
fun Aurora(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxSize()
            .background(Pal.Bg),
    )
}

// ---------- Selbst gezeichnete Symbole ----------

@Composable
fun PlayGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val p = Path().apply {
            moveTo(size.width * 0.30f, size.height * 0.18f)
            lineTo(size.width * 0.82f, size.height * 0.50f)
            lineTo(size.width * 0.30f, size.height * 0.82f)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
fun PauseGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val barWidth = size.width * 0.20f
        val radius = CornerRadius(barWidth / 3f)
        drawRoundRect(
            color,
            Offset(size.width * 0.27f, size.height * 0.20f),
            Size(barWidth, size.height * 0.60f),
            radius,
        )
        drawRoundRect(
            color,
            Offset(size.width * 0.53f, size.height * 0.20f),
            Size(barWidth, size.height * 0.60f),
            radius,
        )
    }
}

@Composable
fun ClockGlyph(color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val stroke = 2.dp.toPx()
        val r = size.minDimension / 2f - stroke
        drawCircle(color, radius = r, style = Stroke(width = stroke))
        val c = center
        drawLine(color, c, Offset(c.x, c.y - r * 0.55f), stroke, StrokeCap.Round)
        drawLine(color, c, Offset(c.x + r * 0.42f, c.y + r * 0.22f), stroke, StrokeCap.Round)
    }
}

/** Listen-Symbol (drei Zeilen mit Punkten), z. B. für Playlists. */
@Composable
fun ListGlyph(color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val stroke = 2.4.dp.toPx()
        for (i in 0..2) {
            val y = size.height * (0.26f + 0.24f * i)
            drawCircle(color, radius = stroke * 0.8f, center = Offset(size.width * 0.14f, y))
            drawLine(color, Offset(size.width * 0.32f, y), Offset(size.width * 0.9f, y), stroke, StrokeCap.Round)
        }
    }
}

/** Leerer Zustand mit Überschrift und Hinweis. */
@Composable
fun EmptyHint(title: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = Type.screenTitle, color = Pal.Text)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            style = Type.body,
            color = Pal.TextDim,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 100.dp),
        )
    }
}
