package app.novatube.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubsImportTest {

    private val a = "UC" + "a".repeat(22)
    private val b = "UC" + "b".repeat(22)

    @Test
    fun channelUrl_baueAdresseAusId() {
        assertEquals("https://www.youtube.com/channel/$a", SubsImport.channelUrl(a))
    }

    @Test
    fun csvAusTakeout_mitKommaImTitel() {
        val csv = """
            Channel Id,Channel Url,Channel Title
            $a,http://www.youtube.com/channel/$a,Erster Kanal
            $b,http://www.youtube.com/channel/$b,"Zweiter, mit Komma"
        """.trimIndent()
        val list = SubsImport.parse(csv)
        assertEquals(2, list.size)
        assertEquals("Erster Kanal", list[0].name)
        assertEquals(SubsImport.channelUrl(a), list[0].url)
        assertEquals("Zweiter, mit Komma", list[1].name)
        assertEquals(SubsImport.channelUrl(b), list[1].url)
    }

    @Test
    fun opml_liestNamenUndEntschluesseltZeichen() {
        val opml = """<opml><body><outline text="Abos" title="Abos">""" +
            """<outline type="rss" text="Tom &amp; Jerry" title="Tom &amp; Jerry" """ +
            """xmlUrl="https://www.youtube.com/feeds/videos.xml?channel_id=$a"/>""" +
            """</outline></body></opml>"""
        val list = SubsImport.parse(opml)
        assertEquals(1, list.size)
        assertEquals("Tom & Jerry", list[0].name)
        assertEquals(SubsImport.channelUrl(a), list[0].url)
    }

    @Test
    fun newPipeJson_findetKanaeleInVerschachtelterListe() {
        val json = """{"app_version":"0.26","subscriptions":[""" +
            """{"service_id":0,"url":"https://www.youtube.com/channel/$a","name":"Kanal A"},""" +
            """{"service_id":0,"url":"https://www.youtube.com/channel/$b","name":"Kanal B"}]}"""
        val list = SubsImport.parse(json)
        assertEquals(listOf("Kanal A", "Kanal B"), list.map { it.name })
        assertEquals(listOf(SubsImport.channelUrl(a), SubsImport.channelUrl(b)), list.map { it.url })
    }

    @Test
    fun bomAmAnfang_wirdIgnoriert() {
        val json = "\uFEFF" + """[{"url":"https://www.youtube.com/channel/$a","name":"Kanal A"}]"""
        val list = SubsImport.parse(json)
        assertEquals(1, list.size)
        assertEquals("Kanal A", list[0].name)
    }

    @Test
    fun doppelteKanaele_werdenZusammengelegt_undBekommenDenNamenNach() {
        val csv = "$a,http://www.youtube.com/channel/$a,\n$a,http://www.youtube.com/channel/$a,Spaeter benannt"
        val list = SubsImport.parse(csv)
        assertEquals(1, list.size)
        assertEquals("Spaeter benannt", list[0].name)
    }

    @Test
    fun nurKanalIds_ohneNamen_bekommenEinenPlatzhalter() {
        val list = SubsImport.parse("$a\n$b")
        assertEquals(2, list.size)
        assertTrue(list.all { it.name == "Neuer Kanal" })
        assertTrue(list.all { it.subscribers == -1L && it.avatar == null })
    }

    @Test
    fun kaputtesJson_faelltAufTextZurueck() {
        val list = SubsImport.parse("{ kaputt $a")
        assertEquals(1, list.size)
        assertEquals(SubsImport.channelUrl(a), list[0].url)
    }

    @Test
    fun leererOderFremderText_ergibtNichts() {
        assertTrue(SubsImport.parse("").isEmpty())
        assertTrue(SubsImport.parse("Hallo Welt, hier steht keine Kanal-ID.").isEmpty())
    }
}
