package app.novatube.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Einfaches Fehlerprotokoll in einer Textdatei im App-Ordner: Abstürze und endgültige Wiedergabefehler.
 * Zu sehen in den Einstellungen und über die Handy-Seite (Download). Es enthält keine Konto- oder Profildaten,
 * Webadressen werden ohne ihre Parameter gespeichert.
 */
object CrashLog {
    private const val MAX_BYTES = 120_000
    private const val KEEP_BYTES = 70_000

    private lateinit var file: File
    private var version = ""

    fun install(context: Context) {
        val app = context.applicationContext
        file = File(app.getExternalFilesDir(null) ?: app.filesDir, "VexoTube-Fehlerprotokoll.txt")
        version = Updater.installedName(app)

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            StartGuard.noteCrash()
            try {
                append("ABSTURZ in Thread " + thread.name, stack(error))
            } catch (e: Throwable) {
                // das Protokoll darf den Absturz nicht verschlimmern
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Hält ein Ereignis fest, das die App überlebt hat (z. B. ein Video, das nicht abspielbar war). */
    fun note(title: String, details: String = "") {
        try {
            append(title, details)
        } catch (e: Throwable) {
            // egal
        }
    }

    val path: String get() = if (this::file.isInitialized) file.absolutePath else ""

    val exists: Boolean get() = this::file.isInitialized && file.exists() && file.length() > 0

    fun sizeKb(): Int = if (exists) ((file.length() + 1023) / 1024).toInt() else 0

    fun read(): String = if (exists) file.readText() else ""

    /** Kurzfassung des letzten Eintrags (Fehlername, Gerät, eigene Aufrufzeilen) für den Fernseher. */
    fun summary(): String = CrashSummary.summarize(CrashSummary.lastEntry(read()))

    /** Zeit und Titel der letzten [count] Einträge, älteste zuerst. */
    fun headlines(count: Int): List<String> = CrashSummary.headlines(read(), count)

    /** Die letzten [chars] Zeichen, für die Anzeige auf dem Fernseher. */
    fun tail(chars: Int): String {
        val text = read()
        return if (text.length <= chars) text else "…\n" + text.takeLast(chars)
    }

    fun clear() {
        if (this::file.isInitialized) file.delete()
    }

    private fun stack(error: Throwable): String {
        val out = StringWriter()
        error.printStackTrace(PrintWriter(out))
        return out.toString()
    }

    private val urlWithParams = Regex("(https?://[^\\s?\"']+)\\?[^\\s\"']*")

    @Synchronized
    private fun append(title: String, details: String) {
        if (!this::file.isInitialized) return
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val body = urlWithParams.replace(details.trim(), "$1?…")
        val entry = buildString {
            append("=== ").append(time).append("  ").append(title).append('\n')
            append("VexoTube ").append(version).append("  Android ").append(Build.VERSION.RELEASE)
            append("  ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
            if (body.isNotEmpty()) append(body).append('\n')
            append('\n')
        }
        file.appendText(entry)
        if (file.length() > MAX_BYTES) {
            val all = file.readText()
            val cut = all.length - KEEP_BYTES
            val start = all.indexOf("=== ", cut.coerceAtLeast(0))
            file.writeText(if (start >= 0) all.substring(start) else all.takeLast(KEEP_BYTES))
        }
    }
}
