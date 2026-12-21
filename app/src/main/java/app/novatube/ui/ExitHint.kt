package app.novatube.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Kleiner Hinweis unten in der Mitte: „Zurück noch einmal drücken zum Beenden“.
 * Er ist kein Toast, nimmt keinen Fokus und reagiert auf keine Taste, er zeigt nur an.
 */
@Composable
fun ExitHint(visible: Boolean, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = Motion.hintEnter(),
        exit = Motion.hintExit(),
    ) {
        val shape = RoundedCornerShape(50)
        Text(
            "Zurück noch einmal drücken zum Beenden",
            style = Type.button,
            color = Pal.Text,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .clip(shape)
                .background(Pal.Surface)
                .border(1.dp, Color(0x26FFFFFF), shape)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
    }
}
