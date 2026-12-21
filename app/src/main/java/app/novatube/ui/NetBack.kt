package app.novatube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.novatube.data.NetWatch
import app.novatube.data.StartGuard
import kotlinx.coroutines.delay

/**
 * Führt [action] aus, wenn das Netz nach einem Ausfall zurückkommt und [active] gerade gilt (z. B. eine Fehlerseite
 * steht). Beim ersten Anzeigen passiert nichts.
 */
@Composable
fun OnNetworkBack(active: Boolean, action: () -> Unit) {
    val isActive by rememberUpdatedState(active)
    val run by rememberUpdatedState(action)
    var seen by remember { mutableIntStateOf(NetWatch.returns) }
    val now = NetWatch.returns
    LaunchedEffect(now) {
        if (now != seen) {
            seen = now
            // Dem Netz einen Moment Zeit lassen, bis DNS und Verbindung wirklich stehen.
            delay(1_200)
            if (isActive) run()
        }
    }
}

/** Kurzer Hinweis nach einem Absturz oder sicheren Start (verschwindet nach zehn Sekunden). */
@Composable
fun StartNotice(modifier: Modifier = Modifier) {
    val text = StartGuard.notice
    var last by remember { mutableStateOf("") }
    if (text != null) last = text
    LaunchedEffect(text) {
        if (text != null) {
            delay(10_000)
            StartGuard.notice = null
        }
    }
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = Motion.hintEnter(),
        exit = Motion.hintExit(),
    ) {
        val shape = RoundedCornerShape(24.dp)
        Text(
            last,
            style = Type.meta,
            color = Pal.Text,
            textAlign = TextAlign.Center,
            maxLines = 3,
            modifier = Modifier
                .clip(shape)
                .background(Pal.Surface)
                .border(1.dp, Color(0x26FFFFFF), shape)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}
