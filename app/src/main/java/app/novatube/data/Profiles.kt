package app.novatube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Ein Profil: eigener Name, optionale PIN. Die Daten selbst (Abos, Verlauf …) liegen je Profil in einer eigenen Datei. */
data class Profile(val id: String, val name: String, val pinHash: String?) {
    val hasPin: Boolean get() = pinHash != null
}

/**
 * Verwaltet die Profile. Das Standardprofil „main“ nutzt die bisherige Datei, es gehen also keine Daten verloren.
 * Die PIN schützt vor neugierigen Kindern, nicht vor Technikprofis: sie wird nur gehasht auf dem Gerät gespeichert.
 */
object Profiles {
    const val MAIN = "main"
    const val MAX = 5

    private lateinit var registry: SharedPreferences
    private lateinit var appContext: Context

    val list = mutableStateListOf<Profile>()

    var activeId by mutableStateOf(MAIN)
        private set

    /** true, solange die Profilauswahl angezeigt wird (beim Start, wenn es mehrere Profile oder eine PIN gibt). */
    var picking by mutableStateOf(false)

    /** true, wenn die Auswahl aus den Einstellungen kam und mit „Zurück“ abgebrochen werden darf. */
    var cancelable by mutableStateOf(false)

    val active: Profile get() = list.firstOrNull { it.id == activeId } ?: list.first()

    fun init(context: Context) {
        appContext = context.applicationContext
        registry = appContext.getSharedPreferences("novatube_profiles", Context.MODE_PRIVATE)
        list.clear()
        list.addAll(read())
        if (list.none { it.id == MAIN }) list.add(0, Profile(MAIN, "Ich", null))
        activeId = registry.getString("active", MAIN)?.takeIf { id -> list.any { it.id == id } } ?: MAIN
        picking = list.size > 1 || list.any { it.hasPin }
        cancelable = false
    }

    fun fileFor(id: String): String = if (id == MAIN) "novatube" else "novatube_$id"

    fun select(id: String) {
        if (list.none { it.id == id }) return
        activeId = id
        registry.edit().putString("active", id).apply()
    }

    fun add(name: String): Profile? {
        if (list.size >= MAX) return null
        val clean = name.trim().ifBlank { "Profil ${list.size + 1}" }.take(20)
        val p = Profile("p" + System.currentTimeMillis(), clean, null)
        list.add(p)
        save()
        return p
    }

    fun rename(id: String, name: String) {
        val i = list.indexOfFirst { it.id == id }
        val clean = name.trim().take(20)
        if (i < 0 || clean.isEmpty()) return
        list[i] = list[i].copy(name = clean)
        save()
    }

    /** Löscht ein Profil samt seinen Daten. Das Standardprofil lässt sich nicht löschen. */
    fun delete(id: String) {
        if (id == MAIN) return
        if (list.removeAll { it.id == id }) {
            appContext.getSharedPreferences(fileFor(id), Context.MODE_PRIVATE).edit().clear().commit()
            if (activeId == id) select(MAIN)
            save()
        }
    }

    fun setPin(id: String, pin: String?) {
        val i = list.indexOfFirst { it.id == id }
        if (i < 0) return
        list[i] = list[i].copy(pinHash = pin?.let { hash(id, it) })
        save()
    }

    fun checkPin(id: String, pin: String): Boolean {
        val p = list.firstOrNull { it.id == id } ?: return false
        val expected = p.pinHash ?: return true
        return MessageDigest.isEqual(expected.toByteArray(), hash(id, pin).toByteArray())
    }

    private fun hash(id: String, pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("$id:$pin").toByteArray()).joinToString("") { "%02x".format(it) }

    private fun save() {
        val arr = JSONArray()
        list.forEach {
            val o = JSONObject()
            o.put("id", it.id)
            o.put("name", it.name)
            o.put("pin", it.pinHash ?: "")
            arr.put(o)
        }
        registry.edit().putString("list", arr.toString()).apply()
    }

    private fun read(): List<Profile> = try {
        val arr = JSONArray(registry.getString("list", "[]") ?: "[]")
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Profile(o.getString("id"), o.optString("name", "Profil"), o.optString("pin").ifBlank { null })
        }
    } catch (e: Exception) {
        emptyList()
    }
}
