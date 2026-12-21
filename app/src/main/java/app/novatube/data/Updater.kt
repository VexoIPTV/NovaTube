package app.novatube.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * Prüft, ob auf GitHub eine neuere VexoTube-Version liegt, lädt sie und startet die Installation.
 * Android fragt vor dem Installieren selbst nach; beim ersten Mal muss VexoTube dafür erlaubt werden.
 */
object Updater {

    data class Info(val versionCode: Long, val versionName: String, val notes: String)

    private const val VERSION_URL = "https://raw.githubusercontent.com/VexoIPTV/NovaTube/main/download/version.json"
    private const val APK_URL = "https://github.com/VexoIPTV/NovaTube/raw/main/download/NovaTube.apk"

    var available by mutableStateOf<Info?>(null)
        private set

    /** Kurzer Statustext für die Einstellungen („Prüfe …“, „Aktuell“, Fehler). */
    var status by mutableStateOf<String?>(null)
        private set

    /** Zeigt einmal pro Start einen Hinweis, wenn ein Update bereitsteht. */
    var announce by mutableStateOf(false)

    private var busy = false

    fun installedCode(context: Context): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (e: Exception) {
        0L
    }

    fun installedName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    suspend fun check(context: Context, silent: Boolean) {
        if (busy) return
        busy = true
        if (!silent) status = "Prüfe …"
        try {
            val found = withContext(Dispatchers.IO) {
                val request = Request.Builder().url(VERSION_URL).header("User-Agent", "VexoTube/1.0").build()
                val text = Net.client.newCall(request).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                } ?: return@withContext null
                val o = JSONObject(text)
                Info(o.optLong("versionCode"), o.optString("versionName"), o.optString("notes"))
            }
            if (found == null) {
                if (!silent) status = "Keine Verbindung zu GitHub"
            } else if (found.versionCode > installedCode(context)) {
                available = found
                status = null
                announce = true
            } else {
                available = null
                if (!silent) status = "VexoTube ist aktuell"
            }
        } catch (e: Exception) {
            if (!silent) status = "Update-Prüfung fehlgeschlagen"
        } finally {
            busy = false
        }
    }

    /** Lädt die neue APK und öffnet den Installationsdialog von Android. */
    suspend fun install(context: Context) {
        if (busy) return
        val target = available ?: return

        // Ohne diese Erlaubnis darf Android die Installation nicht starten.
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            status = "Bitte erlaube VexoTube erst „Apps installieren“ (Android-Einstellungen), dann nochmal drücken."
            try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (e: Exception) {
                status = "Erlaube VexoTube in den Android-Einstellungen unter „Sicherheit“ das Installieren unbekannter Apps."
            }
            return
        }

        busy = true
        try {
            status = "Lade ${target.versionName} herunter …"
            val file = withContext(Dispatchers.IO) {
                val dir = File(context.cacheDir, "update").apply { mkdirs() }
                val out = File(dir, "NovaTube.apk")
                // Erst in eine Zwischendatei laden, damit ein abgebrochener Download nie als fertiges Update gilt.
                val temp = File(dir, "NovaTube-neu.apk")
                temp.delete()
                val request = Request.Builder().url(APK_URL).header("User-Agent", "VexoTube/1.0").build()
                var expected = -1L
                var written = 0L
                try {
                    Net.client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                        val body = response.body ?: throw IllegalStateException("leer")
                        expected = body.contentLength()
                        temp.outputStream().use { sink -> written = body.byteStream().copyTo(sink) }
                    }
                    if (!UpdateCheck.complete(expected, written)) throw IllegalStateException("Download unvollständig")
                    out.delete()
                    if (!temp.renameTo(out)) throw IllegalStateException("Datei konnte nicht abgelegt werden")
                } finally {
                    temp.delete()
                }
                out
            }
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            status = "Installation gestartet"
        } catch (e: Exception) {
            status = "Update fehlgeschlagen: " + (e.message ?: e.javaClass.simpleName)
        } finally {
            busy = false
        }
    }
}
