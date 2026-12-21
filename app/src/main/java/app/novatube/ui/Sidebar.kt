package app.novatube.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.novatube.data.NewSubs

enum class Tab(val title: String) {
    Home("Start"),
    Search("Suche"),
    Subs("Abos"),
    Playlists("Playlists"),
    History("Verlauf"),
    Settings("Einstellungen"),
}

/**
 * Seitenleiste: schmal mit Symbolen, klappt beim Fokussieren über den Inhalt auf.
 */
@Composable
fun Sidebar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    /** Wird bei „Rechts“ aufgerufen und bringt den Fokus in den Inhalt; true, wenn das geklappt hat. */
    onEnterContent: () -> Boolean = { false },
) {
    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(
        if (expanded) 236.dp else 76.dp,
        Motion.spring(dampingRatio = 0.9f, stiffness = 420f),
        label = "sidebarWidth",
    )
    val backdrop by animateFloatAsState(if (expanded) 1f else 0f, Motion.tween(260, Motion.decelerate), label = "sidebarBackdrop")

    val brandAlpha by animateFloatAsState(
        if (expanded) 1f else 0f,
        Motion.tween(if (expanded) 220 else 80, delayMs = if (expanded) 70 else 0),
        label = "sidebarBrand",
    )

    Column(
        modifier
            .fillMaxHeight()
            .width(width)
            .background(
                Brush.horizontalGradient(
                    0f to Pal.Bg.copy(alpha = 0.98f * backdrop),
                    0.82f to Pal.Bg.copy(alpha = 0.92f * backdrop),
                    1f to Color.Transparent,
                ),
            )
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) {
                    onEnterContent()
                } else {
                    false
                }
            }
            .onFocusChanged { expanded = it.hasFocus }
            // Bei sehr großer Oberfläche auf kleiner Bildhöhe würden die unteren Einträge abgeschnitten: dann scrollbar.
            // Passt alles auf den Bildschirm, ändert das nichts.
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 12.dp, top = 26.dp, bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Pal.Accent),
                contentAlignment = Alignment.Center,
            ) {
                PlayGlyph(Color.White, Modifier.size(22.dp))
            }
            if (brandAlpha > 0.01f) {
                Spacer(Modifier.width(10.dp))
                Text(
                    "VexoTube",
                    style = Type.rowTitle,
                    color = Pal.Text,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer { alpha = brandAlpha },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Tab.values().forEach { tab ->
            SidebarItem(
                tab = tab,
                selected = tab == selected,
                expanded = expanded,
                onClick = { onSelect(tab) },
            )
        }
    }
}

@Composable
private fun SidebarItem(
    tab: Tab,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    Focusable(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = RoundedCornerShape(23.dp),
        focusedScale = 1.0f,
        ring = false,
    ) { focused ->
        val bg by animateColorAsState(
            when {
                focused -> Color.White
                selected -> Color(0x26FFFFFF)
                else -> Color.Transparent
            },
            Motion.tween(140),
            label = "sidebarItemBg",
        )
        val fg = when {
            focused -> Color(0xFF0B0B14)
            selected -> Pal.AccentSoft
            else -> Pal.TextDim
        }
        Row(
            Modifier
                .fillMaxSize()
                .background(bg)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val fresh = if (tab == Tab.Subs) NewSubs.count else 0
            val labelAlpha by animateFloatAsState(
                if (expanded) 1f else 0f,
                Motion.tween(if (expanded) 220 else 80, delayMs = if (expanded) 70 else 0),
                label = "sidebarLabel",
            )
            Box {
                TabIcon(tab, fg)
                if (fresh > 0 && labelAlpha < 0.5f) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Pal.Accent),
                    )
                }
            }
            if (labelAlpha > 0.01f) {
                Spacer(Modifier.width(12.dp))
                Text(
                    tab.title,
                    style = Type.nav,
                    color = fg,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        alpha = labelAlpha
                        translationX = (1f - labelAlpha) * -8.dp.toPx()
                    },
                )
                if (fresh > 0) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (fresh > 99) "99+" else fresh.toString(),
                        style = Type.badge,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .graphicsLayer { alpha = labelAlpha }
                            .clip(CircleShape)
                            .background(Pal.Accent)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: Tab, tint: Color) {
    val size = Modifier.size(24.dp)
    when (tab) {
        Tab.Home -> Icon(Icons.Filled.Home, contentDescription = null, modifier = size, tint = tint)
        Tab.Search -> Icon(Icons.Filled.Search, contentDescription = null, modifier = size, tint = tint)
        Tab.Subs -> Icon(Icons.Filled.Favorite, contentDescription = null, modifier = size, tint = tint)
        Tab.Playlists -> ListGlyph(tint, size)
        Tab.History -> ClockGlyph(tint, size)
        Tab.Settings -> Icon(Icons.Filled.Settings, contentDescription = null, modifier = size, tint = tint)
    }
}
