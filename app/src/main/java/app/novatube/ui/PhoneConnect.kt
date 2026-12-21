package app.novatube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.novatube.data.Store
import app.novatube.remote.RemoteServer

/**
 * Adresse der Handy-Fernbedienung im WLAN, z. B. "http://192.168.1.20:8765". Der QR-Code enthält nur diese Adresse,
 * niemals die PIN. Rein, damit sich die Funktion leicht prüfen lässt.
 */
fun remoteUrl(address: String?, port: Int): String? =
    if (address.isNullOrBlank() || port <= 0) null else "http://" + address + ":" + port

/**
 * Die aktuelle Adresse der Fernbedienung (null, solange der Server aus ist oder das Gerät keine WLAN-Adresse hat).
 * Die Adresse wird wie in den Einstellungen bestimmt: erste lokale IPv4-Adresse des Geräts plus der Port des Servers.
 * Mit [refresh] lässt sich eine neue Suche anstoßen (z. B. wenn das WLAN erst später da ist).
 */
@Composable
fun rememberRemoteUrl(refresh: Int = 0): String? {
    val running = RemoteServer.running
    val port = RemoteServer.port
    return remember(running, port, refresh) {
        if (running) remoteUrl(RemoteServer.addresses().firstOrNull(), port) else null
    }
}

/** Schaltet die Handy-Fernbedienung ein, genau wie der Schalter in den Einstellungen. */
fun enableRemote() {
    if (!Store.remoteEnabled) Store.setRemoteEnabled(true)
    RemoteServer.sync()
}

/**
 * QR-Code mit der Adresse der Handy-Fernbedienung, daneben die Adresse als Text und die PIN.
 * Ist die Fernbedienung aus oder ohne WLAN-Adresse, erscheint stattdessen ein kurzer Hinweis.
 */
@Composable
fun PhoneConnectInfo(
    modifier: Modifier = Modifier,
    horizontal: Boolean = true,
    qrSize: Dp = 220.dp,
    refresh: Int = 0,
) {
    val url = rememberRemoteUrl(refresh)
    if (url == null) {
        Text(
            if (RemoteServer.running) {
                "Die Fernbedienung läuft, aber der Fernseher hat keine WLAN-Adresse gefunden. Ist er mit dem Heimnetz verbunden?"
            } else {
                "Die Handy-Fernbedienung ist ausgeschaltet. In den Einstellungen lässt sie sich einschalten."
            },
            style = Type.body,
            color = Pal.TextDim,
            modifier = modifier,
        )
        return
    }

    if (horizontal) {
        Row(
            modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            QrCode(url, size = qrSize)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Mit der Kamera des Handys scannen", style = Type.rowTitle, color = Pal.Text)
                Text("Oder im Browser des Handys eintippen:", style = Type.meta, color = Pal.TextDim)
                Text(url, style = Type.rowTitle, color = Pal.Text, maxLines = 1)
                Spacer(Modifier.height(6.dp))
                Text("PIN am Handy eingeben:", style = Type.meta, color = Pal.TextDim)
                Text(Store.remotePin, style = Type.hero.copy(letterSpacing = 6.sp), color = Pal.Text)
                Text(
                    "Handy und Fernseher müssen im selben WLAN sein. Die PIN steckt nicht im QR-Code.",
                    style = Type.meta,
                    color = Pal.TextDim,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
            }
        }
    } else {
        // Schmale Ausführung (Einrichtungs-Assistent): QR-Code oben, darunter Adresse und PIN in je einer Zeile.
        Column(
            modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QrCode(url, size = qrSize)
            Text(url, style = Type.rowTitle.copy(fontSize = 18.sp), color = Pal.Text, maxLines = 1)
            Text(
                "PIN: " + Store.remotePin,
                style = Type.hero.copy(fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = 3.sp),
                color = Pal.Text,
            )
            Text(
                "Handy und Fernseher im selben WLAN. Die PIN steckt nicht im QR-Code.",
                style = Type.meta,
                color = Pal.TextDim,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Fenster „Handy verbinden“: QR-Code, Adresse und PIN. Zurück schließt es. */
@Composable
fun PhoneConnectDialog(onDismiss: () -> Unit) {
    NovaDialog("Handy verbinden", onDismiss, width = 780.dp) {
        PhoneConnectInfo()
        DialogItem(text = "Schließen", onClick = onDismiss, autoFocus = true)
    }
}
