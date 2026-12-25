package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prüft die Kurzfassung des Fehlerprotokolls für den Fernseher. */
class CrashSummaryTest {
    private val crash = """
        === 2026-12-25 20:05:11  ABSTURZ in Thread main
        VexoTube 2.0.6  Android 7.1.2  Acme TV-Box
        java.lang.IllegalStateException: Etwas ging schief
        	at app.novatube.ui.Foo.bar(Foo.kt:12)
        	at app.novatube.ui.Foo.baz(Foo.kt:30)
        	at androidx.compose.runtime.A.a(A.kt:1)
        	at androidx.compose.runtime.B.b(B.kt:2)
        	at androidx.compose.runtime.C.c(C.kt:3)
        	at app.novatube.ui.Tief.tief(Tief.kt:99)
        	at android.os.Looper.loop(Looper.java:164)
        	... 12 more
        Caused by: java.lang.NullPointerException
        	at app.novatube.data.Store.x(Store.kt:5)
        	at android.os.Handler.handleCallback(Handler.java:789)
        	at android.os.Handler.dispatchMessage(Handler.java:98)
        	at android.os.Looper.loop(Looper.java:164)
        	at android.app.ActivityThread.main(ActivityThread.java:6566)
    """.trimIndent() + "\n\n"

    @Test
    fun letzterEintragWirdGefunden() {
        val log = "=== alt  ABSTURZ\nVexoTube 2.0.5\nalter Fehler\n\n" + crash
        val last = CrashSummary.lastEntry(log)
        assertTrue(last.startsWith("=== 2026-12-25"))
        assertFalse(last.contains("alter Fehler"))
        assertEquals("", CrashSummary.lastEntry("keine Einträge"))
    }

    @Test
    fun einBindestrichMitteImTextIstKeinEintragsanfang() {
        val log = "=== a  Titel\nVexoTube 1\nText mit === mittendrin\n"
        assertTrue(CrashSummary.lastEntry(log).startsWith("=== a"))
    }

    @Test
    fun kopfzeilenUndFehlernamenBleiben() {
        val text = CrashSummary.summarize(crash)
        assertTrue(text.contains("ABSTURZ in Thread main"))
        assertTrue(text.contains("Android 7.1.2"))
        assertTrue(text.contains("java.lang.IllegalStateException: Etwas ging schief"))
        assertTrue(text.contains("Caused by: java.lang.NullPointerException"))
    }

    @Test
    fun nurDieErstenAufrufzeilenUndEigenerCode() {
        val text = CrashSummary.summarize(crash)
        // erste drei Aufrufzeilen nach dem Fehlernamen
        assertTrue(text.contains("at app.novatube.ui.Foo.bar"))
        assertTrue(text.contains("at androidx.compose.runtime.A.a"))
        // vierte und fünfte Systemzeile fliegen raus, tiefer liegender eigener Code bleibt
        assertFalse(text.contains("runtime.B.b"))
        assertFalse(text.contains("runtime.C.c"))
        assertTrue(text.contains("app.novatube.ui.Tief.tief"))
        assertFalse(text.contains("... 12 more"))
        assertFalse(text.contains("ActivityThread"))
    }

    @Test
    fun zeilenzahlUndZeilenlaengeWerdenBegrenzt() {
        val long = "=== x  Titel\nVexoTube 1\n" + "z".repeat(500) + "\n" + (1..100).joinToString("\n") { "Zeile $it" }
        val text = CrashSummary.summarize(long, maxLines = 10, maxLineChars = 50)
        val lines = text.lines()
        assertEquals(10, lines.size)
        assertTrue(lines.all { it.length <= 50 })
        assertTrue(lines[2].endsWith("…"))
    }

    @Test
    fun einfacheHinweiseBleibenGanzErhalten() {
        val note = "=== 2026-12-25 20:00:00  Speicher knapp\nVexoTube 2.0.6  Android 9\nStufe 15"
        assertEquals("=== 2026-12-25 20:00:00  Speicher knapp\nVexoTube 2.0.6  Android 9\nStufe 15", CrashSummary.summarize(note))
    }

    @Test
    fun leereEingabeGibtLeeresErgebnis() {
        assertEquals("", CrashSummary.summarize(""))
        assertEquals("", CrashSummary.summarize("\n \n"))
    }

    @Test
    fun ueberschriftenDerLetztenEintraege() {
        val log = "=== A  eins\nx\n\n=== B  zwei\ny\n\n=== C  drei\nz\n"
        assertEquals(listOf("B  zwei", "C  drei"), CrashSummary.headlines(log, 2))
        assertEquals(listOf("A  eins", "B  zwei", "C  drei"), CrashSummary.headlines(log, 10))
        assertTrue(CrashSummary.headlines(log, 0).isEmpty())
        assertTrue(CrashSummary.headlines("", 3).isEmpty())
    }
}
