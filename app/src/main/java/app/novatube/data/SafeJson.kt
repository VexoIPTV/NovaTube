package app.novatube.data

import org.json.JSONArray

/**
 * Liest gespeicherte JSON-Listen Eintrag für Eintrag. Ist ein einzelner Eintrag kaputt, wird nur er übersprungen,
 * die übrigen bleiben erhalten. Vorher machte ein einziger beschädigter Eintrag die ganze Liste leer, und das
 * nächste Speichern hätte den Rest endgültig überschrieben.
 */
object SafeJson {

    class Parsed<T>(val items: List<T>, val skipped: Int, val unreadable: Boolean) {
        /** Etwas ging beim Lesen verloren oder der Text war gar keine Liste. */
        val damaged: Boolean get() = skipped > 0 || unreadable
    }

    /** [parse] bekommt die Liste und die Stelle und liefert den Eintrag oder null (dann wird er übersprungen). */
    fun <T> list(text: String?, parse: (JSONArray, Int) -> T?): Parsed<T> {
        if (text.isNullOrBlank()) return Parsed(emptyList(), 0, false)
        val array = try {
            JSONArray(text)
        } catch (e: Exception) {
            return Parsed(emptyList(), 0, true)
        }
        val out = ArrayList<T>(array.length())
        var skipped = 0
        for (i in 0 until array.length()) {
            val item = try {
                parse(array, i)
            } catch (e: Exception) {
                null
            }
            if (item == null) skipped += 1 else out.add(item)
        }
        return Parsed(out, skipped, false)
    }
}
