package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class DiagnoseRulesTest {

    // ---------- Ampel ----------

    @Test
    fun light_worse_nimmtDieSchlechtere() {
        assertEquals(Light.Hint, Light.Ok.worse(Light.Hint))
        assertEquals(Light.Problem, Light.Problem.worse(Light.Ok))
        assertEquals(Light.Hint, Light.Hint.worse(Light.Hint))
        assertEquals(Light.Problem, Light.Hint.worse(Light.Problem))
    }

    // ---------- Adressen ----------

    private fun v4(a: Int, b: Int, c: Int, d: Int): InetAddress =
        InetAddress.getByAddress(byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte()))

    /** Eine IPv6-Adresse: die ersten Bytes aus [head], der Rest Null, das letzte Byte 1. */
    private fun v6(vararg head: Int): InetAddress {
        val bytes = ByteArray(16)
        head.forEachIndexed { i, v -> bytes[i] = v.toByte() }
        bytes[15] = 1
        return InetAddress.getByAddress(bytes)
    }

    @Test
    fun familyOf_unterscheidetIpv4Ipv6UndNull() {
        assertEquals(IpFamily.V4, DiagRules.familyOf(v4(192, 168, 1, 5)))
        assertEquals(IpFamily.V6, DiagRules.familyOf(v6(0x20, 0x01, 0x0d, 0xb8)))
        assertNull(DiagRules.familyOf(null))
    }

    @Test
    fun usableV4_privateAdresseHinterRouterIstNutzbar() {
        assertTrue(DiagRules.usableV4(v4(192, 168, 1, 5)))
        assertTrue(DiagRules.usableV4(v4(10, 0, 0, 2)))
    }

    @Test
    fun usableV4_linkLokalLoopbackUndLeereAdresseNicht() {
        assertFalse(DiagRules.usableV4(v4(169, 254, 1, 1)))
        assertFalse(DiagRules.usableV4(v4(127, 0, 0, 1)))
        assertFalse(DiagRules.usableV4(v4(0, 0, 0, 0)))
        assertFalse(DiagRules.usableV4(v6(0x20, 0x01)))
    }

    @Test
    fun usableV6_oeffentlicheAdresseIstNutzbar() {
        assertTrue(DiagRules.usableV6(v6(0x20, 0x01, 0x0d, 0xb8)))
        assertTrue(DiagRules.usableV6(v6(0x2a, 0x02, 0x81, 0x0d)))
    }

    @Test
    fun usableV6_lokaleArtenNicht() {
        assertFalse("Loopback ::1", DiagRules.usableV6(v6()))
        assertFalse("Link-Local fe80::", DiagRules.usableV6(v6(0xfe, 0x80)))
        assertFalse("Unique-Local fd00::", DiagRules.usableV6(v6(0xfd, 0x00)))
        assertFalse("Unique-Local fc00::", DiagRules.usableV6(v6(0xfc, 0x00)))
        assertFalse("Multicast ff02::", DiagRules.usableV6(v6(0xff, 0x02)))
        assertFalse("Site-Local fec0::", DiagRules.usableV6(v6(0xfe, 0xc0)))
        assertFalse(DiagRules.usableV6(v4(192, 168, 1, 5)))
    }

    // ---------- Texte ----------

    @Test
    fun transportLabel_nenntDieVerbindungsart() {
        assertEquals("WLAN", DiagRules.transportLabel(wifi = true, ethernet = false, cellular = false, bluetooth = false, vpn = false))
        assertEquals("Kabel (Ethernet) + VPN", DiagRules.transportLabel(false, true, false, false, true))
        assertEquals("Mobilfunk", DiagRules.transportLabel(false, false, true, false, false))
        assertEquals("Unbekannte Verbindungsart", DiagRules.transportLabel(false, false, false, false, false))
    }

    @Test
    fun resolutionLabel_kurzeNamen() {
        assertEquals("–", DiagRules.resolutionLabel(0))
        assertEquals("1080p", DiagRules.resolutionLabel(1080))
        assertEquals("1440p", DiagRules.resolutionLabel(1440))
        assertEquals("4K", DiagRules.resolutionLabel(2160))
        assertEquals("4K", DiagRules.resolutionLabel(3000))
        assertEquals("8K", DiagRules.resolutionLabel(4320))
    }

    @Test
    fun hdrNames_ordnetKennungenZuNamen_ohneDoppelteUndUnbekannte() {
        assertEquals(
            listOf("HDR10", "Dolby Vision", "HLG", "HDR10+"),
            DiagRules.hdrNames(intArrayOf(2, 1, 3, 4, 99, 2)),
        )
        assertTrue(DiagRules.hdrNames(IntArray(0)).isEmpty())
    }

    @Test
    fun sizeText_megaUndGigabyte() {
        assertEquals("0 MB", DiagRules.sizeText(0L))
        assertEquals("812 MB", DiagRules.sizeText(812L * 1024L * 1024L))
        assertEquals("1,0 GB", DiagRules.sizeText(1024L * 1024L * 1024L))
        assertEquals("2,1 GB", DiagRules.sizeText((2.1 * 1024.0 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun durationText_stundenMinutenSekunden() {
        assertEquals("5 h 59 min", DiagRules.durationText(21_540L))
        assertEquals("1 h 0 min", DiagRules.durationText(3_600L))
        assertEquals("10 min", DiagRules.durationText(600L))
        assertEquals("45 s", DiagRules.durationText(45L))
        assertEquals("0 s", DiagRules.durationText(-5L))
    }

    @Test
    fun expireText_gueltigOderAbgelaufen() {
        assertEquals("keine Ablaufzeit in der Adresse", DiagRules.expireText(null))
        assertEquals("noch 1 h 0 min gültig", DiagRules.expireText(3_600L))
        assertEquals("seit 2 min abgelaufen", DiagRules.expireText(-120L))
    }

    @Test
    fun codecPrefName_wieInDenEinstellungen() {
        assertEquals("H.264", DiagRules.codecPrefName(0))
        assertEquals("VP9", DiagRules.codecPrefName(1))
        assertEquals("AV1", DiagRules.codecPrefName(2))
        assertEquals("H.264", DiagRules.codecPrefName(7))
    }

    // ---------- Messwerte ----------

    @Test
    fun mbitPerSecond_rechnetBytesProSekundeInMegabit() {
        assertEquals(20.0, DiagRules.mbitPerSecond(2_500_000L, 1_000L), 0.001)
        assertEquals(0.0, DiagRules.mbitPerSecond(0L, 1_000L), 0.0)
    }

    @Test
    fun mbitPerSecond_sehrKurzeZeit_wirdAuf30MillisekundenAngehoben() {
        assertEquals(8.0 / 0.03, DiagRules.mbitPerSecond(1_000_000L, 5L), 0.001)
        assertEquals(8.0 / 0.03, DiagRules.mbitPerSecond(1_000_000L, 0L), 0.001)
    }

    @Test
    fun needMbit_ausBitrate_sonstNachHoehe() {
        assertEquals(5.25, DiagRules.needMbit(5_000_000L, 1080), 0.001)
        assertEquals(22.0, DiagRules.needMbit(0L, 2160), 0.001)
        assertEquals(12.0, DiagRules.needMbit(-1L, 1440), 0.001)
        assertEquals(6.0, DiagRules.needMbit(0L, 1080), 0.001)
        assertEquals(3.5, DiagRules.needMbit(0L, 720), 0.001)
        assertEquals(1.5, DiagRules.needMbit(0L, 360), 0.001)
    }

    @Test
    fun rateDns_schwellen() {
        assertEquals(Light.Ok, DiagRules.rateDns(50L))
        assertEquals(Light.Ok, DiagRules.rateDns(299L))
        assertEquals(Light.Hint, DiagRules.rateDns(300L))
        assertEquals(Light.Hint, DiagRules.rateDns(1_499L))
        assertEquals(Light.Problem, DiagRules.rateDns(1_500L))
    }

    @Test
    fun rateInfoTime_schwellen() {
        assertEquals(Light.Ok, DiagRules.rateInfoTime(7_999L))
        assertEquals(Light.Hint, DiagRules.rateInfoTime(8_000L))
        assertEquals(Light.Problem, DiagRules.rateInfoTime(20_000L))
    }

    @Test
    fun rateSpeed_bezogenAufBenoetigteRate() {
        // Bedarf 6 Mbit/s: ab 12 in Ordnung, ab etwa 7,2 knapp, darunter zu langsam.
        assertEquals(Light.Ok, DiagRules.rateSpeed(20.0, 6.0))
        assertEquals(Light.Hint, DiagRules.rateSpeed(8.0, 6.0))
        assertEquals(Light.Problem, DiagRules.rateSpeed(7.0, 6.0))
    }

    @Test
    fun rateSpeed_sehrKleinerBedarf_wirdAufMindestwertAngehoben() {
        assertEquals(Light.Ok, DiagRules.rateSpeed(4.0, 0.5))
        assertEquals(Light.Hint, DiagRules.rateSpeed(3.0, 0.5))
        assertEquals(Light.Problem, DiagRules.rateSpeed(2.0, 0.5))
    }

    @Test
    fun clockSuspect_abgelaufenOderViel_zuLangGueltig() {
        assertFalse(DiagRules.clockSuspect(null))
        assertTrue(DiagRules.clockSuspect(0L))
        assertTrue(DiagRules.clockSuspect(-1L))
        assertFalse(DiagRules.clockSuspect(21_000L))
        assertFalse(DiagRules.clockSuspect(28_800L))
        assertTrue(DiagRules.clockSuspect(28_801L))
    }

    @Test
    fun rateExpire_stufen() {
        assertEquals(Light.Hint, DiagRules.rateExpire(null))
        assertEquals(Light.Problem, DiagRules.rateExpire(0L))
        assertEquals(Light.Problem, DiagRules.rateExpire(-5L))
        assertEquals(Light.Hint, DiagRules.rateExpire(100_000L))
        assertEquals(Light.Hint, DiagRules.rateExpire(599L))
        assertEquals(Light.Ok, DiagRules.rateExpire(600L))
        assertEquals(Light.Ok, DiagRules.rateExpire(21_540L))
    }

    @Test
    fun rateMemory_stufen() {
        assertEquals(Light.Problem, DiagRules.rateMemory(1_000L, lowMemory = true, lowRamDevice = false))
        assertEquals(Light.Hint, DiagRules.rateMemory(299L, lowMemory = false, lowRamDevice = false))
        assertEquals(Light.Ok, DiagRules.rateMemory(300L, lowMemory = false, lowRamDevice = false))
        assertEquals(Light.Hint, DiagRules.rateMemory(500L, lowMemory = false, lowRamDevice = true))
        assertEquals(Light.Ok, DiagRules.rateMemory(800L, lowMemory = false, lowRamDevice = true))
    }

    @Test
    fun rateDecoder_h264IstDieGrundlage() {
        assertEquals(Light.Ok, DiagRules.rateDecoder("H.264", hasHardware = true, hasSoftware = true, preferred = true))
        assertEquals(Light.Hint, DiagRules.rateDecoder("H.264", hasHardware = false, hasSoftware = true, preferred = true))
        assertEquals(Light.Problem, DiagRules.rateDecoder("H.264", hasHardware = false, hasSoftware = false, preferred = true))
    }

    @Test
    fun rateDecoder_vp9UndAv1_nurWennBevorzugtUndOhneHardware() {
        assertEquals(Light.Ok, DiagRules.rateDecoder("VP9", hasHardware = true, hasSoftware = false, preferred = true))
        assertEquals(Light.Hint, DiagRules.rateDecoder("VP9", hasHardware = false, hasSoftware = true, preferred = true))
        assertEquals(Light.Ok, DiagRules.rateDecoder("VP9", hasHardware = false, hasSoftware = true, preferred = false))
        assertEquals(Light.Hint, DiagRules.rateDecoder("AV1", hasHardware = false, hasSoftware = false, preferred = true))
        assertEquals(Light.Ok, DiagRules.rateDecoder("AV1", hasHardware = false, hasSoftware = false, preferred = false))
    }

    @Test
    fun decoderText_beschreibtDenDecoder() {
        assertEquals("Hardware-Decoder, bis 4K", DiagRules.decoderText("H.264", true, true, 2160))
        assertEquals("nur Software, bis 1080p (kann ruckeln)", DiagRules.decoderText("H.264", false, true, 1080))
        assertEquals("nur Software (wird von VexoTube nicht genutzt)", DiagRules.decoderText("VP9", false, true, 0))
        assertEquals("nicht vorhanden", DiagRules.decoderText("AV1", false, false, 0))
    }

    // ---------- Testvideo aus dem Verlauf ----------

    private fun entry(
        url: String,
        durationSec: Long = 300L,
        durationMs: Long = 0L,
        isLive: Boolean = false,
        isShort: Boolean = false,
    ) = HistoryEntry(
        video = VideoItem(
            url = url,
            id = url.takeLast(5),
            title = "Titel",
            channel = "Kanal",
            channelUrl = null,
            thumbnail = null,
            durationSec = durationSec,
            views = 0L,
            uploaded = null,
            isLive = isLive,
            isShort = isShort,
        ),
        positionMs = 0L,
        durationMs = durationMs,
        timestamp = 0L,
    )

    @Test
    fun pickTestVideoUrl_nimmtDasZuletztGeseheneNormaleVideo() {
        val history = listOf(
            entry("https://www.youtube.com/watch?v=live1", isLive = true),
            entry("https://www.youtube.com/shorts/short", isShort = true),
            entry("https://www.youtube.com/watch?v=kurz1", durationSec = 45L),
            entry("https://www.youtube.com/watch?v=gutes", durationSec = 300L),
            entry("https://www.youtube.com/watch?v=aelter"),
        )
        assertEquals("https://www.youtube.com/watch?v=gutes", DiagRules.pickTestVideoUrl(history))
    }

    @Test
    fun pickTestVideoUrl_leererOderUngeeigneterVerlauf_nimmtTestvideo() {
        assertEquals(DiagRules.FALLBACK_VIDEO, DiagRules.pickTestVideoUrl(emptyList()))
        val onlyShort = listOf(entry("https://www.youtube.com/watch?v=kurz1", durationSec = 20L))
        assertEquals("anderes", DiagRules.pickTestVideoUrl(onlyShort, fallback = "anderes"))
    }

    @Test
    fun pickTestVideoUrl_laengeAusVerlaufOderUnbekannt() {
        // Länge nur im Verlauf bekannt: 60 Sekunden sind zu kurz, 90 reichen.
        val tooShort = entry("https://www.youtube.com/watch?v=kurz2", durationSec = 0L, durationMs = 60_000L)
        val enough = entry("https://www.youtube.com/watch?v=lang2", durationSec = 0L, durationMs = 90_000L)
        assertEquals("https://www.youtube.com/watch?v=lang2", DiagRules.pickTestVideoUrl(listOf(tooShort, enough)))
        // Länge ganz unbekannt: wird zugelassen.
        val unknown = entry("https://www.youtube.com/watch?v=unbek", durationSec = 0L, durationMs = 0L)
        assertEquals("https://www.youtube.com/watch?v=unbek", DiagRules.pickTestVideoUrl(listOf(unknown)))
    }

    // ---------- Empfehlung ----------

    private fun okLines() = listOf(
        DiagLine("Verbindung", "WLAN", Light.Ok),
        DiagLine("Tempo", "40 Mbit/s", Light.Ok),
    )

    /** Ein Netz, in dem alles passt. */
    private fun healthy() = DiagFacts().apply {
        online = true
        hasV4 = true
        hasV6 = false
        dnsOk = true
        dnsMs = 50L
        infoOk = true
        client = "ANDROID"
        hasPot = false
        expireLeft = 21_000L
        boundFamily = IpFamily.V4
        connFamily = IpFamily.V4
        firstCode = 206
        repeatCode = 206
        speedMbit = 40.0
        speedLight = Light.Ok
        h264Hw = true
        h264Any = true
    }

    @Test
    fun summarize_allesGut_gibtGruen() {
        val s = DiagRules.summarize(okLines(), healthy())
        assertEquals(Light.Ok, s.light)
        assertTrue(s.text.startsWith("Alles in Ordnung"))
    }

    @Test
    fun summarize_keinNetz_nenntNurDas() {
        val f = DiagFacts().apply { online = false }
        val s = DiagRules.summarize(listOf(DiagLine("Verbindung", "keine", Light.Problem)), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("keine Internetverbindung"))
        assertFalse(s.text.contains("DNS"))
    }

    @Test
    fun summarize_dnsFehler() {
        val f = healthy().apply { dnsOk = false }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("DNS"))
    }

    @Test
    fun summarize_videoinfosFehlen_nenntDenGrund() {
        val f = healthy().apply {
            infoOk = false
            infoError = "Keine Internetverbindung"
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("Videoinfos"))
        assertTrue(s.text.contains("(Keine Internetverbindung)"))
    }

    @Test
    fun summarize_ipBindungPasstNicht_erklaertDen403() {
        val f = healthy().apply {
            boundFamily = IpFamily.V4
            connFamily = IpFamily.V6
            firstCode = 403
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("an IPv4 gebunden"))
        assertTrue(s.text.contains("über IPv6"))
        assertTrue(s.text.contains("403"))
        assertFalse(s.text.contains("YouTube hat den Videoabruf abgelehnt"))
    }

    @Test
    fun summarize_403BeiIpv6ImNetzUndIpv4Adresse_nenntDieUrsache() {
        val f = healthy().apply {
            hasV6 = true
            firstCode = 403
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("HTTP 403"))
        assertTrue(s.text.contains("das Netz hat IPv6, die Stream-Adresse ist aber an IPv4 gebunden, das kann 403 auslösen"))
    }

    @Test
    fun summarize_403MitVpn_nenntDasVpn() {
        val f = healthy().apply {
            vpn = true
            firstCode = 403
        }
        val s = DiagRules.summarize(okLines(), f)
        assertTrue(s.text.contains("ein VPN ist aktiv"))
    }

    @Test
    fun summarize_403MitFalscherUhr_nenntDieUhr() {
        val f = healthy().apply {
            expireLeft = -3_000L
            firstCode = 403
        }
        val s = DiagRules.summarize(okLines(), f)
        assertTrue(s.text.contains("Uhrzeit"))
    }

    @Test
    fun summarize_wiederholungWirdAbgelehnt_erkenntDas403NachEinerWeile() {
        val f = healthy().apply { repeatCode = 403 }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("Wiederholung nach 2 Sekunden"))
        assertTrue(s.text.contains("HTTP 403"))
    }

    @Test
    fun summarize_keineVerbindungZumVideoserver() {
        val f = healthy().apply {
            firstCode = -1
            repeatCode = null
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("Videoserver"))
    }

    @Test
    fun summarize_zuLangsam_gibtRot_undKnapp_gibtGelb() {
        val slow = healthy().apply {
            speedMbit = 3.0
            speedLight = Light.Problem
        }
        val slowResult = DiagRules.summarize(okLines(), slow)
        assertEquals(Light.Problem, slowResult.light)
        assertTrue(slowResult.text.contains("zu langsam"))

        val tight = healthy().apply {
            speedMbit = 9.0
            speedLight = Light.Hint
        }
        val tightResult = DiagRules.summarize(okLines(), tight)
        assertEquals(Light.Hint, tightResult.light)
        assertTrue(tightResult.text.contains("nur knapp"))
    }

    @Test
    fun summarize_uhrGehtFalsch_ohne403_istNurEinHinweis() {
        val f = healthy().apply { expireLeft = -100L }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Hint, s.light)
        assertTrue(s.text.contains("Uhr des Geräts"))
    }

    @Test
    fun summarize_ausweichAufAndereAnfrageart_istEinHinweis() {
        val f = healthy().apply { fallbackMode = "Parameter" }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Hint, s.light)
        assertTrue(s.text.contains("„Parameter“"))
    }

    @Test
    fun summarize_vp9BevorzugtOhneHardware_raetZuH264() {
        val f = healthy().apply {
            codecPref = 1
            vp9Hw = false
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Hint, s.light)
        assertTrue(s.text.contains("VP9"))
        assertTrue(s.text.contains("H.264"))
    }

    @Test
    fun summarize_keinH264Decoder_istEinProblem() {
        val f = healthy().apply {
            h264Hw = false
            h264Any = false
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.contains("keinen H.264-Decoder"))
    }

    @Test
    fun summarize_webAdresseOhnePoToken_istEinHinweis() {
        val f = healthy().apply {
            client = "WEB"
            hasPot = false
        }
        val s = DiagRules.summarize(okLines(), f)
        assertEquals(Light.Hint, s.light)
        assertTrue(s.text.contains("PO-Token"))
    }

    @Test
    fun summarize_hoechstensDreiSaetze_diewichtigstenZuerst() {
        val f = healthy().apply {
            dnsOk = false
            infoOk = false
            infoError = "Zeitüberschreitung"
            firstCode = 403
            h264Any = false
        }
        val s = DiagRules.summarize(okLines(), f)
        assertTrue(s.text.contains("DNS"))
        assertTrue(s.text.contains("Videoinfos"))
        assertTrue(s.text.contains("HTTP 403"))
        assertFalse("der vierte Punkt wird abgeschnitten", s.text.contains("H.264-Decoder"))
    }

    @Test
    fun summarize_ampelKommtAuchAusDenZeilen() {
        val lines = listOf(DiagLine("Etwas", "schlecht", Light.Problem))
        val s = DiagRules.summarize(lines, DiagFacts())
        assertEquals(Light.Problem, s.light)
        assertTrue(s.text.startsWith("Einzelne Punkte sind auffällig"))
    }

    @Test
    fun reportText_listetAlleZeilenMitMarkierung() {
        val lines = listOf(
            DiagLine("A", "x", Light.Ok),
            DiagLine("B", "y", Light.Hint),
            DiagLine("C", "z", Light.Problem),
        )
        val text = DiagRules.reportText(lines, DiagSummary(Light.Problem, "Text"))
        assertEquals("Gesamt: Problem\nText\n[OK] A: x\n[HINWEIS] B: y\n[PROBLEM] C: z", text)
    }
}
