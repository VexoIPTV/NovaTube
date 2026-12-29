package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** Prüft die Sperren-Merkerei, das gedrosselte Vorladen und die Reihenfolge der Adressarten. */
class BlockGuardTest {
    private fun v4(last: Int): InetAddress = InetAddress.getByAddress(byteArrayOf(142.toByte(), 250.toByte(), 1, last.toByte()))
    private fun v6(last: Int): InetAddress =
        InetAddress.getByAddress(ByteArray(16) { if (it == 15) last.toByte() else if (it == 0) 0x20.toByte() else 0.toByte() })

    @Test
    fun sperre_gilt_nurFuerDieAbkuehlzeit() {
        val t = BlockTracker(coolDownMs = 1000L)
        assertFalse(t.isBlocked(5000L))
        t.noteBlocked(5000L)
        assertTrue(t.isBlocked(5500L))
        assertFalse(t.isBlocked(6000L))
        assertEquals(1, t.strikes())
    }

    @Test
    fun erfolg_hebtDieSperreAuf() {
        val t = BlockTracker(coolDownMs = 10_000L)
        t.noteBlocked(1000L)
        t.noteBlocked(2000L)
        assertEquals(2, t.strikes())
        t.noteSuccess()
        assertFalse(t.isBlocked(2500L))
        assertEquals(0, t.strikes())
    }

    @Test
    fun vorladen_nurEinsZugleich() {
        val g = PrefetchGate(limit = 1)
        assertTrue(g.tryStart(blocked = false))
        assertFalse(g.tryStart(blocked = false))
        g.finish()
        assertTrue(g.tryStart(blocked = false))
    }

    @Test
    fun vorladen_ruhtBeiSperre() {
        val g = PrefetchGate()
        assertFalse(g.tryStart(blocked = true))
        // Die gesperrte Anfrage hat keinen Platz belegt.
        assertTrue(g.tryStart(blocked = false))
    }

    @Test
    fun zuvielFertigmeldungen_machenNichtsKaputt() {
        val g = PrefetchGate(limit = 1)
        g.finish()
        g.finish()
        assertTrue(g.tryStart(false))
        assertFalse(g.tryStart(false))
    }

    @Test
    fun adressreihenfolge_beachtetDieGewuenschteArt() {
        val all = listOf(v6(1), v4(1), v6(2), v4(2))
        val first4 = AddressOrder.order(all, ipv6First = false)
        assertTrue(first4[0] is Inet4Address && first4[1] is Inet4Address)
        assertTrue(first4[2] is Inet6Address && first4[3] is Inet6Address)
        val first6 = AddressOrder.order(all, ipv6First = true)
        assertTrue(first6[0] is Inet6Address && first6[1] is Inet6Address)
        assertTrue(first6[2] is Inet4Address && first6[3] is Inet4Address)
    }

    @Test
    fun adressreihenfolge_nurEineArt_bleibtUnveraendert() {
        val only4 = listOf(v4(1), v4(2))
        assertEquals(only4, AddressOrder.order(only4, ipv6First = true))
        val only6 = listOf(v6(1), v6(2))
        assertEquals(only6, AddressOrder.order(only6, ipv6First = false))
        assertEquals(emptyList<InetAddress>(), AddressOrder.order(emptyList(), true))
    }

    @Test
    fun ipv6Erkennung() {
        assertTrue(AddressOrder.hasIpv6(listOf(v4(1), v6(1))))
        assertFalse(AddressOrder.hasIpv6(listOf(v4(1))))
        assertFalse(AddressOrder.hasIpv6(emptyList()))
    }

    @Test
    fun einstellung_automatikFolgtDemMerker_festeWerteGewinnen() {
        assertFalse(AddressOrder.ipv6First(mode = 0, autoV6 = false))
        assertTrue(AddressOrder.ipv6First(mode = 0, autoV6 = true))
        assertTrue(AddressOrder.ipv6First(mode = 1, autoV6 = false))
        assertFalse(AddressOrder.ipv6First(mode = 2, autoV6 = true))
    }

    @Test
    fun einstellung_wechseltReihumUndHatBeschriftungen() {
        assertEquals(1, AddressOrder.nextMode(0))
        assertEquals(2, AddressOrder.nextMode(1))
        assertEquals(0, AddressOrder.nextMode(2))
        assertEquals("Automatisch", AddressOrder.modeLabel(0))
        assertEquals("IPv6 zuerst", AddressOrder.modeLabel(1))
        assertEquals("IPv4 zuerst", AddressOrder.modeLabel(2))
        assertEquals("Automatisch", AddressOrder.modeLabel(7))
    }
}
