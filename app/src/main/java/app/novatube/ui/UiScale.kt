package app.novatube.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.novatube.data.Store

/**
 * Die echte Bildschirmdichte des Geräts, ohne die eingestellte Oberflächengröße.
 * Fenster wie [NovaDialog] bekommen von Compose wieder die Gerätedichte und müssen die Größe neu setzen;
 * deshalb liegt die ungeänderte Dichte hier bereit.
 */
val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }

/**
 * Skaliert die ganze Oberfläche (Klein, Normal, Groß, Sehr groß), indem die Dichte mit einem Faktor
 * multipliziert wird: dp und sp werden gleichmäßig größer oder kleiner, alle Abstände bleiben im Verhältnis.
 */
@Composable
fun ProvideUiScale(content: @Composable () -> Unit) {
    val base = LocalBaseDensity.current ?: LocalDensity.current
    val factor = UiTuning.scaleFactor(Store.uiScalePercent)
    val scaled = remember(base.density, base.fontScale, factor) {
        Density(base.density * factor, base.fontScale)
    }
    CompositionLocalProvider(
        LocalBaseDensity provides base,
        LocalDensity provides scaled,
        content = content,
    )
}

/**
 * Randabstand für Fernseher mit Overscan, in der aktuellen (eventuell skalierten) Einheit.
 * Er ist am Bildschirm immer gleich breit, egal welche Oberflächengröße gewählt ist.
 */
@Composable
fun rememberOverscanPadding(): Dp {
    val factor = UiTuning.scaleFactor(Store.uiScalePercent)
    return UiTuning.compensatedMarginDp(Store.overscanDp, factor).dp
}
