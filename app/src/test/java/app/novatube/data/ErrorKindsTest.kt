package app.novatube.data

import app.novatube.data.ErrorKinds.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

// Die Einordnung läuft über Klassennamen; diese Klassen heißen wie die des Extraktors.
private class AgeRestrictedContentException(m: String) : Exception(m)
private class GeographicRestrictionException(m: String) : Exception(m)
private class PrivateContentException(m: String) : Exception(m)
private class PaidContentException(m: String) : Exception(m)
private class ReCaptchaException(m: String) : IOException(m)
private class SignInConfirmNotBotException(m: String) : Exception(m)
private class ParsingException(m: String, cause: Throwable? = null) : Exception(m, cause)
private class ExtractionException(m: String, cause: Throwable? = null) : Exception(m, cause)
private class ContentNotAvailableException(m: String) : Exception(m)

class ErrorKindsTest {

    @Test
    fun inhaltsfehler_werdenErkannt() {
        assertEquals(Kind.AgeRestricted, ErrorKinds.classify(AgeRestrictedContentException("x")))
        assertEquals(Kind.Geographic, ErrorKinds.classify(GeographicRestrictionException("x")))
        assertEquals(Kind.Private, ErrorKinds.classify(PrivateContentException("x")))
        assertEquals(Kind.Paid, ErrorKinds.classify(PaidContentException("x")))
    }

    @Test
    fun bestaetigungsabfrage_istKeinNetzfehler_obwohlSieEinIOFehlerIst() {
        assertEquals(Kind.Captcha, ErrorKinds.classify(ReCaptchaException("x")))
    }

    @Test
    fun youtubeSperre_wirdAlsEigeneArtErkanntUndNichtWiederholt() {
        val e = SignInConfirmNotBotException("YouTube probably temporarily blocked this IP, got error LOGIN_REQUIRED")
        assertEquals(Kind.Blocked, ErrorKinds.classify(e))
        // auch wenn der Extraktor sie in einen anderen Fehler einpackt
        assertEquals(Kind.Blocked, ErrorKinds.classify(ExtractionException("Abruf", e)))
        assertFalse(ErrorKinds.isTransient(e))
        val text = ErrorKinds.message(Kind.Blocked, e)
        assertTrue(text.contains("IP-Sperre"))
        assertTrue(text.contains("Router"))
    }

    @Test
    fun keinNetz_wirdErkannt() {
        assertEquals(Kind.Offline, ErrorKinds.classify(UnknownHostException("x")))
        assertEquals(Kind.Offline, ErrorKinds.classify(ConnectException("x")))
        assertEquals(Kind.Offline, ErrorKinds.classify(SocketTimeoutException("x")))
        assertEquals(Kind.Network, ErrorKinds.classify(IOException("unexpected end of stream")))
    }

    @Test
    fun ursacheInDerKette_zaehlt() {
        assertEquals(Kind.Offline, ErrorKinds.classify(RuntimeException("außen", UnknownHostException("innen"))))
        // Ein Extraktor-Fehler, der einen Netzfehler umhüllt, ist ein Netzfehler und keine YouTube-Änderung.
        assertEquals(Kind.Network, ErrorKinds.classify(ExtractionException("Abruf", IOException("weg"))))
    }

    @Test
    fun youtubeAenderung_wirdErkannt() {
        assertEquals(Kind.Changed, ErrorKinds.classify(ParsingException("Konnte nicht lesen")))
        assertEquals(Kind.Changed, ErrorKinds.classify(ExtractionException("Konnte nicht lesen")))
    }

    @Test
    fun andereFehler_bleibenSonstige_undZeigenIhrenText() {
        val e = ContentNotAvailableException("Dieses Video wurde entfernt")
        assertEquals(Kind.Other, ErrorKinds.classify(e))
        assertEquals("Dieses Video wurde entfernt", ErrorKinds.message(Kind.Other, e))
        assertEquals("Unbekannter Fehler", ErrorKinds.message(Kind.Other, IllegalStateException()))
    }

    @Test
    fun langerText_wirdGekuerzt() {
        val msg = ErrorKinds.message(Kind.Other, IllegalStateException("x".repeat(500)))
        assertEquals(160, msg.length)
    }

    @Test
    fun aenderungsmeldung_nenntDasUpdate() {
        val text = ErrorKinds.message(Kind.Changed, ParsingException("x"))
        assertTrue(text.contains("Update"))
    }

    @Test
    fun kurzerAussetzer_lohntEinenZweitenVersuch() {
        assertTrue(ErrorKinds.isTransient(IOException("unexpected end of stream")))
        assertTrue(ErrorKinds.isTransient(UnknownHostException("x")))
        assertTrue(ErrorKinds.isTransient(ConnectException("x")))
        assertTrue(ErrorKinds.isTransient(RuntimeException("außen", ConnectException("innen"))))
    }

    @Test
    fun zeitueberschreitung_undAbfrage_werdenNichtWiederholt() {
        assertFalse(ErrorKinds.isTransient(SocketTimeoutException("timeout")))
        assertFalse(ErrorKinds.isTransient(ReCaptchaException("x")))
        assertFalse(ErrorKinds.isTransient(ParsingException("x")))
        assertFalse(ErrorKinds.isTransient(IllegalStateException("x")))
    }

    @Test
    fun zyklischeUrsachenkette_haengtNicht() {
        val a = RuntimeException("a")
        val b = RuntimeException("b", a)
        a.initCause(b)
        assertEquals(Kind.Other, ErrorKinds.classify(a))
    }

    @Test
    fun abstandssperre_laesstZuerstDurch_dannWartet_dannWieder() {
        val gap = CheckCooldown(1_000L)
        assertTrue(gap.due(10_000L))
        assertFalse(gap.due(10_500L))
        assertFalse(gap.due(10_999L))
        assertTrue(gap.due(11_000L))
        assertFalse(gap.due(11_001L))
    }
}
