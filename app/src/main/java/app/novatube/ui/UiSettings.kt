package app.novatube.ui

import androidx.compose.foundation.lazy.LazyListScope
import app.novatube.data.Store

/**
 * Einstellungszeilen zur Darstellung am Fernseher: Animationen, Größe der Oberfläche, Bildrand und Beenden.
 * Sie stehen als ein Block in den Einstellungen (vor der Akzentfarbe). OK schaltet jeweils zum nächsten Wert weiter.
 */
fun LazyListScope.uiSettingItems() {
    item {
        SettingRow(
            title = "Animationen",
            subtitle = "Voll: weiche Übergänge. Reduziert: kürzer, ohne Federn und ohne Schimmer. Aus: alles erscheint sofort. " +
                "Bei ruckelnder Oberfläche auf Reduziert oder Aus stellen.",
            value = UiTuning.motionLabel(Store.motionLevel),
            onClick = { Store.setMotionLevel(UiTuning.nextMotion(Store.motionLevel)) },
        )
    }
    item {
        SettingRow(
            title = "Größe der Oberfläche",
            subtitle = "Macht Texte, Karten und Menüs kleiner oder größer. Bei größerer Oberfläche passen weniger Karten in eine Reihe.",
            value = UiTuning.sizeLabel(Store.uiScalePercent),
            onClick = { Store.setUiScalePercent(UiTuning.nextSize(Store.uiScalePercent)) },
        )
    }
    item {
        SettingRow(
            title = "Bildrand",
            subtitle = "Rückt Menü und Inhalte vom Bildschirmrand nach innen. Hilft, wenn der Fernseher das Bild an den Kanten abschneidet. " +
                "Das Video füllt weiter den ganzen Bildschirm.",
            value = UiTuning.overscanLabel(Store.overscanDp),
            onClick = { Store.setOverscanDp(UiTuning.nextOverscan(Store.overscanDp)) },
        )
    }
    item {
        SettingRow(
            title = "Zurück zum Beenden doppelt bestätigen",
            subtitle = "Auf der Startseite erscheint beim ersten Zurück ein Hinweis. Erst das zweite Zurück beendet die App.",
            value = if (Store.confirmExit) "An" else "Aus",
            toggle = Store.confirmExit,
            onClick = { Store.setConfirmExit(!Store.confirmExit) },
        )
    }
}
