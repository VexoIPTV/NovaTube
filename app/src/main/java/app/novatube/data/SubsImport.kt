package app.novatube.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Liest Abo-Listen aus Google Takeout (subscriptions.csv), NewPipe/FreeTube (JSON) und OPML (z. B. aus anderen
 * YouTube-Apps). Gebraucht wird nur die Kanal-ID; alles Weitere holt die App später selbst.
 */
object SubsImport {

    private val idRx = Regex("UC[A-Za-z0-9_-]{22}")

    fun channelUrl(id: String) = "https://www.youtube.com/channel/$id"

    fun parse(text: String): List<ChannelItem> {
        val t = text.trim().removePrefix("﻿")
        val found = LinkedHashMap<String, String>() // ID -> Name

        fun add(id: String, name: String?) {
            val clean = name?.trim().orEmpty()
            if (!found.containsKey(id) || (found[id].isNullOrBlank() && clean.isNotBlank())) found[id] = clean
        }

        if (t.startsWith("{") || t.startsWith("[")) {
            try {
                walk(if (t.startsWith("[")) JSONArray(t) else JSONObject(t), ::add)
            } catch (e: Exception) {
                // dann als Text weiter unten
            }
        }

        if (found.isEmpty() && t.contains("<outline", ignoreCase = true)) {
            for (m in Regex("<outline\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(t)) {
                val tagText = m.value
                val id = idRx.find(tagText)?.value ?: continue
                val name = Regex("(?:title|text)=\"([^\"]*)\"").find(tagText)?.groupValues?.get(1)
                add(id, name?.let { Rss.unescape(it) })
            }
        }

        if (found.isEmpty()) {
            for (line in t.lines()) {
                val id = idRx.find(line)?.value ?: continue
                // CSV: ID,Adresse,Titel (der Titel kann Kommas und Anführungszeichen enthalten)
                val parts = line.split(',', limit = 3)
                val name = if (parts.size >= 3) parts[2].trim().removeSurrounding("\"").replace("\"\"", "\"") else null
                add(id, name)
            }
        }

        if (found.isEmpty()) {
            for (m in idRx.findAll(t)) add(m.value, null)
        }

        return found.map { (id, name) ->
            ChannelItem(
                url = channelUrl(id),
                name = name.ifBlank { "Neuer Kanal" },
                avatar = null,
                subscribers = -1L,
                description = null,
            )
        }
    }

    private fun walk(node: Any?, add: (String, String?) -> Unit) {
        when (node) {
            is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i), add)
            is JSONObject -> {
                var id: String? = null
                for (key in listOf("url", "channelUrl", "xmlUrl", "id", "channelId", "channel_id")) {
                    val v = node.optString(key, "")
                    val m = idRx.find(v)
                    if (m != null) {
                        id = m.value
                        break
                    }
                }
                if (id != null) {
                    val name = listOf("name", "title", "channelTitle", "text").map { node.optString(it, "") }.firstOrNull { it.isNotBlank() }
                    add(id, name)
                }
                val keys = node.keys()
                while (keys.hasNext()) walk(node.opt(keys.next()), add)
            }
            else -> {}
        }
    }
}
