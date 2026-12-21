package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUrlInfoTest {

    private val base = "https://rr3---sn-abc.googlevideo.com/videoplayback"
    private val full = "$base?expire=2000&ip=1.2.3.4&c=ANDROID&pot=XYZ&id=o-abc%3D&flag"

    @Test
    fun param_liestWerte() {
        assertEquals("2000", StreamUrlInfo.param(full, "expire"))
        assertEquals("ANDROID", StreamUrlInfo.param(full, "c"))
    }

    @Test
    fun param_entschluesseltProzentZeichen() {
        assertEquals("o-abc=", StreamUrlInfo.param(full, "id"))
    }

    @Test
    fun param_ohneGleichheitszeichen_istLeer_fehlendes_istNull() {
        assertEquals("", StreamUrlInfo.param(full, "flag"))
        assertNull(StreamUrlInfo.param(full, "gibtsnicht"))
    }

    @Test
    fun param_ohneAbfrage_istNull() {
        assertNull(StreamUrlInfo.param(base, "expire"))
    }

    @Test
    fun param_ersterTrefferGewinnt_undFragmentZaehltNicht() {
        assertEquals("1", StreamUrlInfo.param("https://x/y?a=1&a=2", "a"))
        assertNull(StreamUrlInfo.param("https://x/y?a=1#b=2", "b"))
    }

    @Test
    fun param_plusIstLeerzeichen_kaputteProzentFolgeBleibtStehen() {
        assertEquals("a b", StreamUrlInfo.param("https://x/y?q=a+b", "q"))
        assertEquals("%zz", StreamUrlInfo.param("https://x/y?q=%zz", "q"))
    }

    @Test
    fun expireLeftSeconds_rechnetRestzeit() {
        assertEquals(1000L, StreamUrlInfo.expireLeftSeconds(full, nowSeconds = 1000L))
        assertEquals(-500L, StreamUrlInfo.expireLeftSeconds(full, nowSeconds = 2500L))
    }

    @Test
    fun expireLeftSeconds_ohneOderMitKaputtemWert_istNull() {
        assertNull(StreamUrlInfo.expireLeftSeconds(base, nowSeconds = 1000L))
        assertNull(StreamUrlInfo.expireLeftSeconds("$base?expire=abc", nowSeconds = 1000L))
    }

    @Test
    fun boundFamily_erkenntIpv4UndIpv6() {
        assertEquals(IpFamily.V4, StreamUrlInfo.boundFamily(full))
        assertEquals(IpFamily.V6, StreamUrlInfo.boundFamily("$base?ip=2a02%3A810d%3A1%3A%3A1"))
        assertEquals(IpFamily.V6, StreamUrlInfo.boundFamily("$base?ip=2a02:810d:1::1"))
    }

    @Test
    fun boundFamily_ohneIp_istNull() {
        assertNull(StreamUrlInfo.boundFamily(base))
        assertNull(StreamUrlInfo.boundFamily("$base?ip="))
    }

    @Test
    fun poTokenUndClient() {
        assertTrue(StreamUrlInfo.hasPoToken(full))
        assertFalse(StreamUrlInfo.hasPoToken(base))
        assertEquals("ANDROID", StreamUrlInfo.client(full))
        assertNull(StreamUrlInfo.client(base))
    }

    @Test
    fun clientNeedsPoToken_nurWebClients() {
        assertTrue(StreamUrlInfo.clientNeedsPoToken("WEB"))
        assertTrue(StreamUrlInfo.clientNeedsPoToken("mweb"))
        assertTrue(StreamUrlInfo.clientNeedsPoToken("WEB_EMBEDDED_PLAYER"))
        assertFalse(StreamUrlInfo.clientNeedsPoToken("ANDROID"))
        assertFalse(StreamUrlInfo.clientNeedsPoToken("IOS"))
        assertFalse(StreamUrlInfo.clientNeedsPoToken("TVHTML5"))
        assertFalse(StreamUrlInfo.clientNeedsPoToken(null))
    }

    @Test
    fun poTokenMissing_nurBeiWebClientOhneToken() {
        assertTrue(StreamUrlInfo.poTokenMissing("WEB", hasPot = false))
        assertFalse(StreamUrlInfo.poTokenMissing("WEB", hasPot = true))
        assertFalse(StreamUrlInfo.poTokenMissing("ANDROID", hasPot = false))
    }

    @Test
    fun describe_gueltigeAdresse() {
        val url = "$base?expire=4600&ip=1.2.3.4&c=ANDROID&pot=x"
        assertEquals(
            "Client ANDROID, noch 60 min gültig, an IPv4 gebunden, mit PO-Token",
            StreamUrlInfo.describe(url, nowSeconds = 1000L),
        )
    }

    @Test
    fun describe_abgelaufeneIpv6Adresse_ohneToken() {
        val url = "$base?expire=400&ip=2a02%3A810d%3A1%3A%3A1&c=WEB"
        assertEquals(
            "Client WEB, seit 10 min abgelaufen, an IPv6 gebunden, ohne PO-Token",
            StreamUrlInfo.describe(url, nowSeconds = 1000L),
        )
    }

    @Test
    fun describe_ohneAngaben() {
        assertEquals(
            "Client ?, ohne Ablaufzeit, IP unbekannt, ohne PO-Token",
            StreamUrlInfo.describe(base, nowSeconds = 1000L),
        )
    }
}
