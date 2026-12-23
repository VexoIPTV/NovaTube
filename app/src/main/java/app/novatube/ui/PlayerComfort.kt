package app.novatube.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.novatube.data.Store
import app.novatube.player.HdrSupport
import app.novatube.player.LoudnessSupport
import app.novatube.player.PlayerController
import app.novatube.player.PlaylistRepeat
import app.novatube.player.RepeatKind
import app.novatube.player.RepeatLogic
import app.novatube.player.SubtitleStyleLogic

/*
 * Einträge für das Player-Menü „Mehr“, die Tonspur-Liste, den Untertitel-Bereich und die Einstellungen.
 * Sie liegen hier, damit WatchScreen.kt und LibraryScreens.kt nur je eine kurze Zeile brauchen.
 */

/** Wiederholen, Tonspur, Lautstärke angleichen und HDR im Menü „Mehr“. */
fun LazyListScope.comfortMoreItems(
    controller: PlayerController,
    playlistKey: String?,
    onOpenAudio: () -> Unit,
) {
    // Wiederholen: Aus, Dieses Video, Playlist (nur wenn eine Playlist läuft)
    item {
        val kind = when {
            controller.repeatOne -> RepeatKind.ONE
            PlaylistRepeat.isActive(playlistKey) -> RepeatKind.PLAYLIST
            else -> RepeatKind.OFF
        }
        PanelItem(
            "Wiederholen: " + RepeatLogic.label(kind),
            kind != RepeatKind.OFF,
            {
                val next = RepeatLogic.next(kind, canOne = !controller.isLive, canPlaylist = playlistKey != null)
                controller.changeRepeatOne(next == RepeatKind.ONE)
                PlaylistRepeat.set(if (next == RepeatKind.PLAYLIST) playlistKey else null)
                if (next == RepeatKind.PLAYLIST && !Store.autoplay) {
                    controller.announce("Autoplay ist aus: die Playlist läuft nicht von selbst weiter")
                }
            },
            null,
        )
    }

    // Tonspur: nur bei Videos mit mehreren Tonspuren
    val plan = controller.plan
    val tracks = plan?.audioTracks.orEmpty()
    if (tracks.size > 1) {
        item {
            val currentId = controller.plan?.audio?.audioTrackId
            val current = tracks.firstOrNull { it.id == currentId }?.label ?: "Automatisch"
            PanelItem("Tonspur: $current", false, onOpenAudio, null)
        }
    }

    // Lautstärke angleichen: nur, wenn der Effekt auf diesem Gerät geht
    if (LoudnessSupport.supported) {
        item {
            val on = Store.loudnessEq
            PanelItem(
                "Lautstärke angleichen: " + if (on) "An" else "Aus",
                on,
                { controller.setLoudness(!Store.loudnessEq) },
                null,
            )
        }
        item {
            Text(
                "Macht laute Stellen leiser und leise Stellen lauter.",
                style = Type.meta,
                color = Pal.TextDim,
                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
            )
        }
    }

    // HDR: nur, wenn dieses Video HDR hat und Fernseher und Gerät es können
    if (plan != null && plan.hdrAvailable && !plan.isLive) {
        item {
            val on = Store.preferHdr
            PanelItem(
                "HDR bevorzugen: " + if (on) "An" else "Aus",
                on,
                { controller.setPreferHdr(!Store.preferHdr) },
                null,
            )
        }
    }
}

/** Die Liste der Tonspuren (Sprache und Art). */
fun LazyListScope.comfortAudioItems(
    controller: PlayerController,
    initial: FocusRequester,
    startIndex: Int,
    onClose: () -> Unit,
) {
    val plan = controller.plan
    val tracks = plan?.audioTracks.orEmpty()
    val currentId = plan?.audio?.audioTrackId
    itemsIndexed(tracks) { index, option ->
        PanelItem(
            text = option.label,
            selected = option.id == currentId,
            onClick = {
                controller.selectAudioTrack(option)
                onClose()
            },
            focusRequester = if (index == startIndex) initial else null,
        )
    }
    item {
        Text(
            "Beim Wechsel startet die Wiedergabe kurz neu, die Stelle bleibt.",
            style = Type.meta,
            color = Pal.TextDim,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Welcher Eintrag der Tonspur-Liste ist gerade aktiv (dorthin springt der Fokus)? */
fun comfortAudioStartIndex(controller: PlayerController): Int {
    val plan = controller.plan ?: return 0
    val currentId = plan.audio?.audioTrackId
    return plan.audioTracks.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
}

/** Größe, Hintergrund und Farbe der Untertitel, am Ende der Untertitel-Liste. */
fun LazyListScope.comfortSubtitleStyleItems() {
    item {
        Text(
            "Aussehen",
            style = Type.button,
            color = Pal.Text,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )
    }
    item {
        PanelItem(
            "Größe: " + SubtitleStyleLogic.sizeName(Store.subtitleScale),
            false,
            { Store.setSubtitleScale(SubtitleStyleLogic.nextSize(Store.subtitleScale)) },
            null,
        )
    }
    item {
        PanelItem(
            "Hintergrund: " + SubtitleStyleLogic.backgroundName(Store.subtitleBackground),
            false,
            {
                Store.setSubtitleBackground(
                    SubtitleStyleLogic.nextIndex(Store.subtitleBackground, SubtitleStyleLogic.backgroundNames.size),
                )
            },
            null,
        )
    }
    item {
        PanelItem(
            "Farbe: " + SubtitleStyleLogic.colorName(Store.subtitleColor),
            false,
            {
                Store.setSubtitleColor(
                    SubtitleStyleLogic.nextIndex(Store.subtitleColor, SubtitleStyleLogic.colorNames.size),
                )
            },
            null,
        )
    }
}

/** Einstellungszeile für die Tonspur-Vorliebe. */
fun LazyListScope.audioTrackSettingItem() {
    item {
        SettingRow(
            title = "Tonspur",
            subtitle = "Bei Videos mit mehreren Sprachen: „Original“ nimmt die Originalsprache, „Gerätesprache“ die Sprache des Geräts (wenn es sie gibt). Im Player lässt sich die Tonspur jederzeit ändern.",
            value = if (Store.audioTrackPreference == 1) "Gerätesprache" else "Original",
            onClick = { Store.setAudioTrackPreference(if (Store.audioTrackPreference == 1) 0 else 1) },
        )
    }
}

/** Einstellungszeile „Lautstärke angleichen“ (nur auf Geräten, die es können). */
fun LazyListScope.loudnessSettingItem() {
    if (LoudnessSupport.supported) {
        item {
            SettingRow(
                title = "Lautstärke angleichen",
                subtitle = "Macht laute Stellen leiser und leise Stellen lauter, damit man weniger an der Lautstärke drehen muss. Wirkt nur auf den Ton des Players und geht nicht auf jedem Gerät.",
                value = if (Store.loudnessEq) "An" else "Aus",
                toggle = Store.loudnessEq,
                onClick = { Store.setLoudnessEq(!Store.loudnessEq) },
            )
        }
    }
}

/** Einstellungszeilen für Größe, Hintergrund und Farbe der Untertitel. */
fun LazyListScope.subtitleStyleSettingItems() {
    item {
        SettingRow(
            title = "Untertitel-Größe",
            subtitle = "Größe des Untertiteltexts im Player.",
            value = SubtitleStyleLogic.sizeName(Store.subtitleScale),
            onClick = { Store.setSubtitleScale(SubtitleStyleLogic.nextSize(Store.subtitleScale)) },
        )
    }
    item {
        SettingRow(
            title = "Untertitel-Hintergrund",
            subtitle = "Ohne Hintergrund bekommt die Schrift einen dunklen Rand.",
            value = SubtitleStyleLogic.backgroundName(Store.subtitleBackground),
            onClick = {
                Store.setSubtitleBackground(
                    SubtitleStyleLogic.nextIndex(Store.subtitleBackground, SubtitleStyleLogic.backgroundNames.size),
                )
            },
        )
    }
    item {
        SettingRow(
            title = "Untertitel-Farbe",
            subtitle = "Farbe der Untertitel-Schrift.",
            value = SubtitleStyleLogic.colorName(Store.subtitleColor),
            onClick = {
                Store.setSubtitleColor(
                    SubtitleStyleLogic.nextIndex(Store.subtitleColor, SubtitleStyleLogic.colorNames.size),
                )
            },
        )
    }
}

/** Einstellungszeile „HDR bevorzugen“. */
fun LazyListScope.hdrSettingItem() {
    item {
        val context = LocalContext.current
        HdrSupport.init(context)
        val capable = HdrSupport.displayCapable()
        SettingRow(
            title = "HDR bevorzugen (Test)",
            subtitle = "Spielt HDR-Videos ab 1080p in HDR, wenn Fernseher und Gerät es können. Neu und noch nicht am Fernseher erprobt, darum aus. Sonst läuft alles in SDR." +
                if (capable) "" else " Der Fernseher meldet gerade kein HDR, die Einstellung hat dann keine Wirkung.",
            value = if (Store.preferHdr) "An" else "Aus",
            toggle = Store.preferHdr,
            onClick = { Store.setPreferHdr(!Store.preferHdr) },
        )
    }
}
