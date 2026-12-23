package app.novatube.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Kategorien der Einstellungen: links die Liste, rechts die Zeilen der gewählten Kategorie.
 * [label] steht in der Liste und als Überschrift, [blurb] erklärt in einem Satz, was darin ist.
 */
internal enum class SettingsCategory(val label: String, val blurb: String) {
    General("Allgemein", "Design, Animationen und Anzeige am Fernseher."),
    Playback("Wiedergabe & Qualität", "Auflösung, Videoformat, Autoplay, SponsorBlock und mehr."),
    Audio("Audio & Untertitel", "Tonspur, Lautstärke und Aussehen der Untertitel."),
    Content("Inhalte & Startseite", "Was auf der Startseite und in Listen erscheint."),
    Account("Profile", "Profile wechseln, anlegen und mit PIN schützen."),
    Data("Daten & Backup", "Abos, Backup, Verlauf und Suchen."),
    Network("Netzwerk & Fernbedienung", "Verbindung testen und den Fernseher vom Handy steuern."),
    About("Über & Update", "Version, Update, Fehlerprotokoll und Einrichtung."),
}

/** Kleine Überschrift über einer Gruppe von Zeilen („OBERFLÄCHE & DESIGN“). */
internal fun LazyListScope.settingsSection(title: String) {
    item {
        Text(
            title.uppercase(),
            style = Type.meta,
            color = Pal.TextDim,
            modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 0.dp),
        )
    }
}

/** Ein Eintrag in der Kategorienliste: gewählt (Balken), fokussiert (Rahmen) und mit kurzer Zusammenfassung. */
@Composable
internal fun SettingsCategoryRow(
    category: SettingsCategory,
    hint: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onEnter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Focusable(
        onClick = onEnter,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.02f,
        onFocusChange = { if (it) onSelect() },
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    when {
                        focused -> Color(0x33FFFFFF)
                        selected -> Color(0x1FFFFFFF)
                        else -> Color(0x08FFFFFF)
                    },
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(32.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (selected) Pal.Accent else Color.Transparent),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(category.label, style = Type.button, color = Pal.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(hint, style = Type.meta, color = Pal.TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Eine Einstellungszeile. [toggle] zeigt einen Schalter (An/Aus), sonst steht [value] rechts in einem Feld.
 * OK schaltet den Wert weiter oder öffnet den Dialog, je nach Zeile.
 */
@Composable
internal fun SettingRow(
    title: String,
    subtitle: String?,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    toggle: Boolean? = null,
) {
    Focusable(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        focusedScale = 1.02f,
    ) { focused ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (focused) Color(0x2EFFFFFF) else Color(0x12FFFFFF))
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.button, color = Pal.Text)
                if (subtitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(subtitle, style = Type.meta, color = Pal.TextDim)
                }
            }
            Spacer(Modifier.width(16.dp))
            if (toggle != null) {
                SettingSwitch(toggle)
            } else {
                Text(
                    value,
                    style = Type.button,
                    color = Pal.AccentSoft,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (focused) Color(0x26FFFFFF) else Color(0x14FFFFFF))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Schalter für An/Aus, mit kurzem Gleiten des Knopfs. */
@Composable
private fun SettingSwitch(on: Boolean) {
    val position by animateFloatAsState(
        targetValue = if (on) 1f else 0f,
        animationSpec = Motion.tween(160, Motion.decelerate),
        label = "settingSwitch",
    )
    val trackWidth = 50.dp
    val knob = 22.dp
    val inset = 3.dp
    Box(
        Modifier
            .size(width = trackWidth, height = 28.dp)
            .clip(CircleShape)
            .background(if (on) Pal.Accent else Color(0x44FFFFFF))
            .padding(inset),
    ) {
        Box(
            Modifier
                .offset { IntOffset(((trackWidth - inset * 2 - knob).toPx() * position).roundToInt(), 0) }
                .size(knob)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
