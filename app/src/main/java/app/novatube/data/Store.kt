package app.novatube.data

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lokaler Speicher: Verlauf, Abos, letzte Suchen und Einstellungen.
 * Alles liegt in SharedPreferences, die Listen sind Compose-State und aktualisieren die Oberfläche selbst.
 */
object Store {
    private lateinit var prefs: SharedPreferences

    /** Einstellungen, die zum Gerät gehören und für alle Profile gleich sind (Handy-Fernbedienung). */
    private lateinit var devicePrefs: SharedPreferences
    private lateinit var appContext: Context

    val history = mutableStateListOf<HistoryEntry>()
    val subs = mutableStateListOf<ChannelItem>()
    val recentSearches = mutableStateListOf<String>()

    // ---------- Einstellungen ----------

    private val prefList = ArrayList<Pref>()

    abstract class Pref {
        internal abstract fun load(p: SharedPreferences)
    }

    class BoolPref(private val key: String, private val default: Boolean, private val device: Boolean = false) : Pref() {
        private val state = mutableStateOf(default)
        var value: Boolean
            get() = state.value
            set(v) {
                state.value = v
                (if (device) devicePrefs else prefs).edit().putBoolean(key, v).apply()
            }

        init {
            prefList.add(this)
        }

        override fun load(p: SharedPreferences) {
            state.value = (if (device) devicePrefs else p).getBoolean(key, default)
        }
    }

    class IntPref(private val key: String, private val default: Int, private val device: Boolean = false) : Pref() {
        private val state = mutableIntStateOf(default)
        var value: Int
            get() = state.intValue
            set(v) {
                state.intValue = v
                (if (device) devicePrefs else prefs).edit().putInt(key, v).apply()
            }

        init {
            prefList.add(this)
        }

        override fun load(p: SharedPreferences) {
            state.intValue = (if (device) devicePrefs else p).getInt(key, default)
        }
    }

    class StringPref(private val key: String, private val default: String, private val device: Boolean = false) : Pref() {
        private val state = mutableStateOf(default)
        var value: String
            get() = state.value
            set(v) {
                state.value = v
                (if (device) devicePrefs else prefs).edit().putString(key, v).apply()
            }

        init {
            prefList.add(this)
        }

        override fun load(p: SharedPreferences) {
            state.value = (if (device) devicePrefs else p).getString(key, default) ?: default
        }
    }

    private val maxHeightPref = IntPref("maxHeight", 1080)
    private val sponsorPref = BoolPref("sponsorBlock", true)
    private val autoplayPref = BoolPref("autoplay", true)
    private val subtitlesPref = BoolPref("autoSubtitles", false)
    private val subtitleScalePref = IntPref("subtitleScale", 100)
    private val dislikesPref = BoolPref("showDislikes", true)
    private val hideShortsPref = BoolPref("hideShorts", true)
    private val codecPref = IntPref("codecPreference", 0)
    private val sbCategoriesPref = StringPref(
        "sbCategories",
        "sponsor,selfpromo,interaction,intro,outro,preview",
    )
    private val deArrowPref = IntPref("deArrow", 0)
    private val backgroundPref = BoolPref("backgroundPlay", false)
    private val frameRatePref = BoolPref("autoFrameRate", false)
    private val aspectPref = IntPref("aspectMode", 0)
    private val watchedModePref = IntPref("watchedMode", 0)
    private val watchNextPref = BoolPref("watchNext", true)
    private val personalHomePref = BoolPref("personalHome", true)
    private val accentPref = IntPref("accentTheme", 0)
    private val oledPref = BoolPref("oledBlack", false)
    // Darstellung am Fernseher: gehört zum Gerät, nicht zum Profil, und kommt nicht ins Backup.
    private val motionLevelPref = IntPref("motionLevel", 0, device = true)
    // Welche Internetadresse-Art (IPv4/IPv6) für YouTube zuerst probiert wird: gehört zum Anschluss, nicht zum Profil.
    private val ipModePref = IntPref("ipMode", 0, device = true)
    private val uiScalePref = IntPref("uiScalePercent", 100, device = true)
    private val overscanPref = IntPref("overscanDp", 0, device = true)
    private val confirmExitPref = BoolPref("confirmExit", true, device = true)
    private val autoQualityPref = BoolPref("autoQuality", true)
    private val remotePref = BoolPref("remoteEnabled", false, device = true)
    private val remotePinPref = StringPref("remotePin", "", device = true)

    val maxHeight: Int get() = maxHeightPref.value
    val sponsorBlock: Boolean get() = sponsorPref.value
    val autoplay: Boolean get() = autoplayPref.value
    val autoSubtitles: Boolean get() = subtitlesPref.value

    /** Untertitelgröße in Prozent (100 = normal). */
    val subtitleScale: Int get() = subtitleScalePref.value
    val showDislikes: Boolean get() = dislikesPref.value
    val hideShorts: Boolean get() = hideShortsPref.value

    /** Gesehene Videos: 0 = abdunkeln und markieren, 1 = zusätzlich im Abo-Feed ausblenden, 2 = nicht markieren. */
    val watchedMode: Int get() = watchedModePref.value

    /** Bei Rucklern durch langsames Netz die Auflösung selbst senken (und später vorsichtig wieder anheben). */
    val autoQuality: Boolean get() = autoQualityPref.value

    fun setAutoQuality(value: Boolean) {
        autoQualityPref.value = value
    }

    /** Startseite nach dem Verlauf ausrichten („Für dich“ und Co.). */
    val personalHome: Boolean get() = personalHomePref.value

    fun setPersonalHome(value: Boolean) {
        personalHomePref.value = value
    }

    /** Akzentfarbe: 0 Rot, 1 Blau, 2 Grün, 3 Orange, 4 Violett. */
    val accentTheme: Int get() = accentPref.value

    fun setAccentTheme(value: Int) {
        accentPref.value = value
    }

    /** Reines Schwarz als Hintergrund (spart bei OLED-Fernsehern Strom, mehr Kontrast). */
    val oledBlack: Boolean get() = oledPref.value

    fun setOledBlack(value: Boolean) {
        oledPref.value = value
    }

    /** Adressart für YouTube: 0 Automatisch, 1 IPv6 zuerst, 2 IPv4 zuerst. */
    val ipMode: Int get() = ipModePref.value

    fun setIpMode(value: Int) {
        ipModePref.value = value
    }

    /** Animations-Stufe: 0 Voll, 1 Reduziert, 2 Aus. */
    val motionLevel: Int get() = motionLevelPref.value

    fun setMotionLevel(value: Int) {
        motionLevelPref.value = value
    }

    /** Größe der Oberfläche in Prozent (90, 100, 115 oder 130). */
    val uiScalePercent: Int get() = uiScalePref.value

    fun setUiScalePercent(value: Int) {
        uiScalePref.value = value
    }

    /** Randabstand in dp (0, 16, 32 oder 48) für Fernseher, die an den Bildkanten abschneiden. */
    val overscanDp: Int get() = overscanPref.value

    fun setOverscanDp(value: Int) {
        overscanPref.value = value
    }

    /** Auf der Startseite zweimal Zurück drücken, um die App zu beenden. */
    val confirmExit: Boolean get() = confirmExitPref.value

    fun setConfirmExit(value: Boolean) {
        confirmExitPref.value = value
    }

    /** Angefangene Videos auf dem Startbildschirm von Android TV zeigen. */
    val watchNext: Boolean get() = watchNextPref.value

    fun setWatchNext(value: Boolean) {
        watchNextPref.value = value
    }

    fun setWatchedMode(value: Int) {
        watchedModePref.value = value
    }

    /** 0 = H.264 zuerst (am kompatibelsten), 1 = VP9 zuerst, 2 = AV1 zuerst. */
    val codecPreference: Int get() = codecPref.value

    /** 0 = aus, 1 = nur Titel, 2 = Titel und Vorschaubilder (DeArrow). */
    val deArrow: Int get() = deArrowPref.value
    val backgroundPlay: Boolean get() = backgroundPref.value
    val autoFrameRate: Boolean get() = frameRatePref.value

    /** 0 = einpassen, 1 = Zoom (zuschneiden), 2 = strecken. */
    val aspectMode: Int get() = aspectPref.value
    val remoteEnabled: Boolean get() = remotePref.value

    /** PIN der Handy-Fernbedienung (wird beim ersten Start erzeugt). */
    val remotePin: String
        get() {
            var pin = remotePinPref.value
            if (pin.isBlank()) {
                pin = (1000..9999).random().toString()
                remotePinPref.value = pin
            }
            return pin
        }

    /** Einrichtungs-Assistent beim ersten Start schon gezeigt oder übersprungen? Gilt fürs ganze Gerät (alle Profile). */
    private val onboardingPref = BoolPref("onboardingDone", false, device = true)
    val onboardingDone: Boolean get() = onboardingPref.value

    fun setOnboardingDone(value: Boolean) {
        onboardingPref.value = value
    }

    /**
     * Bestehende Installationen kennen die App schon: Wer Abos oder Verlauf hat (oder mehrere Profile bzw. eine
     * Profil-PIN), bekommt den Einrichtungs-Assistenten nicht zu sehen.
     */
    private fun markOnboardingForExistingInstall() {
        if (onboardingPref.value) return
        if (history.isNotEmpty() || subs.isNotEmpty() || Profiles.list.size > 1 || Profiles.list.any { it.hasPin }) {
            onboardingPref.value = true
        }
    }

    fun sponsorCategories(): Set<String> =
        sbCategoriesPref.value.split(',').filter { it.isNotBlank() }.toSet()

    fun init(context: Context) {
        appContext = context.applicationContext
        devicePrefs = appContext.getSharedPreferences("novatube_device", Context.MODE_PRIVATE)
        Profiles.init(appContext)
        prefs = appContext.getSharedPreferences(Profiles.fileFor(Profiles.activeId), Context.MODE_PRIVATE)
        migrateDeviceSettings()
        reloadAll()
        markOnboardingForExistingInstall()
    }

    /** Früher lagen die Fernbedienungs-Einstellungen im (einzigen) Profil; jetzt gehören sie zum Gerät. */
    private fun migrateDeviceSettings() {
        if (devicePrefs.contains("migrated")) return
        val legacy = appContext.getSharedPreferences("novatube", Context.MODE_PRIVATE)
        val e = devicePrefs.edit()
        if (legacy.contains("remoteEnabled")) e.putBoolean("remoteEnabled", legacy.getBoolean("remoteEnabled", false))
        legacy.getString("remotePin", null)?.let { e.putString("remotePin", it) }
        e.putBoolean("migrated", true).apply()
    }

    /** Liest alle Daten des aktiven Profils neu aus dem Speicher. */
    private fun reloadAll() {
        prefList.forEach { it.load(prefs) }
        history.clear()
        history.addAll(readHistory())
        historyDirty = false
        subs.clear()
        subs.addAll(readSubs())
        recentSearches.clear()
        recentSearches.addAll(readStrings("recentSearches"))
        playlists.clear()
        playlists.addAll(readPlaylists())
        ensureLaterPlaylist()
        hidden.clear()
        hidden.addAll(readHidden())
        groups.clear()
        groups.addAll(readGroups())
    }

    /** Wechselt das Profil: alle Daten und Einstellungen werden die des neuen Profils. */
    fun switchProfile(id: String) {
        flushHistory()
        PlayQueue.clear()
        Profiles.select(id)
        prefs = appContext.getSharedPreferences(Profiles.fileFor(id), Context.MODE_PRIVATE)
        reloadAll()
    }

    fun setMaxHeight(value: Int) {
        maxHeightPref.value = value
    }

    fun setSponsorBlock(value: Boolean) {
        sponsorPref.value = value
    }

    fun setAutoplay(value: Boolean) {
        autoplayPref.value = value
    }

    fun setAutoSubtitles(value: Boolean) {
        subtitlesPref.value = value
    }

    fun setSubtitleScale(value: Int) {
        subtitleScalePref.value = value
    }

    fun setShowDislikes(value: Boolean) {
        dislikesPref.value = value
    }

    fun setHideShorts(value: Boolean) {
        hideShortsPref.value = value
    }

    fun setCodecPreference(value: Int) {
        codecPref.value = value
    }

    // ---------- Player-Komfort (Untertitel-Stil, Tonspur, Lautstärke, HDR) ----------

    private val subtitleBackgroundPref = IntPref("subtitleBackground", 1)
    private val subtitleColorPref = IntPref("subtitleColor", 0)
    private val audioTrackPref = IntPref("audioTrackPreference", 0)
    private val loudnessPref = BoolPref("loudnessEq", false)
    private val hdrPref = BoolPref("preferHdr", false)

    /** Untertitel-Hintergrund: 0 = keiner, 1 = halbtransparent, 2 = schwarz. */
    val subtitleBackground: Int get() = subtitleBackgroundPref.value

    /** Untertitel-Schriftfarbe: 0 = weiß, 1 = gelb. */
    val subtitleColor: Int get() = subtitleColorPref.value

    /** Vorgabe für die Tonspur: 0 = Original, 1 = Gerätesprache (wenn es sie gibt). */
    val audioTrackPreference: Int get() = audioTrackPref.value

    /** Lautstärke angleichen (Kompressor und Begrenzer auf dem Ton des Players). */
    val loudnessEq: Boolean get() = loudnessPref.value

    /** HDR bevorzugen, wenn Fernseher und Gerät es können. */
    val preferHdr: Boolean get() = hdrPref.value

    fun setSubtitleBackground(value: Int) {
        subtitleBackgroundPref.value = value
    }

    fun setSubtitleColor(value: Int) {
        subtitleColorPref.value = value
    }

    fun setAudioTrackPreference(value: Int) {
        audioTrackPref.value = value
    }

    fun setLoudnessEq(value: Boolean) {
        loudnessPref.value = value
    }

    fun setPreferHdr(value: Boolean) {
        hdrPref.value = value
    }

    fun setDeArrow(value: Int) {
        deArrowPref.value = value
    }

    fun setBackgroundPlay(value: Boolean) {
        backgroundPref.value = value
    }

    fun setAutoFrameRate(value: Boolean) {
        frameRatePref.value = value
    }

    fun setAspectMode(value: Int) {
        aspectPref.value = value
    }

    fun setRemoteEnabled(value: Boolean) {
        remotePref.value = value
    }

    /** Würfelt eine neue PIN für die Handy-Fernbedienung. */
    fun newRemotePin() {
        remotePinPref.value = (1000..9999).random().toString()
    }

    fun setSponsorCategory(category: String, enabled: Boolean) {
        val set = sponsorCategories().toMutableSet()
        if (enabled) set.add(category) else set.remove(category)
        sbCategoriesPref.value = set.joinToString(",")
    }

    // ---------- Playlists ----------

    const val LATER_ID = "later"

    val playlists = mutableStateListOf<LocalPlaylist>()

    private fun ensureLaterPlaylist() {
        if (playlists.none { it.id == LATER_ID }) {
            playlists.add(0, LocalPlaylist(LATER_ID, "Später ansehen", emptyList()))
            persistPlaylists()
        }
    }

    fun playlist(id: String): LocalPlaylist? = playlists.firstOrNull { it.id == id }

    fun inPlaylist(id: String, videoId: String): Boolean =
        playlist(id)?.videos?.any { it.id == videoId } == true

    fun createPlaylist(name: String? = null): LocalPlaylist {
        val number = playlists.size
        val p = LocalPlaylist(
            id = "pl" + System.currentTimeMillis(),
            name = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Playlist $number",
            videos = emptyList(),
        )
        playlists.add(p)
        persistPlaylists()
        return p
    }

    fun renamePlaylist(id: String, name: String) {
        val index = playlists.indexOfFirst { it.id == id }
        if (index < 0 || id == LATER_ID || name.isBlank()) return
        playlists[index] = playlists[index].copy(name = name.trim())
        persistPlaylists()
    }

    fun deletePlaylist(id: String) {
        if (id == LATER_ID) return
        playlists.removeAll { it.id == id }
        persistPlaylists()
    }

    /** Fügt das Video hinzu, wenn es noch fehlt, sonst entfernt es es. Liefert true, wenn es danach drin ist. */
    fun togglePlaylistVideo(id: String, video: VideoItem): Boolean {
        val index = playlists.indexOfFirst { it.id == id }
        if (index < 0) return false
        val p = playlists[index]
        val present = p.videos.any { it.id == video.id }
        val updated = if (present) p.videos.filter { it.id != video.id } else p.videos + video
        playlists[index] = p.copy(videos = updated)
        persistPlaylists()
        return !present
    }

    fun removeFromPlaylist(id: String, videoId: String) {
        val index = playlists.indexOfFirst { it.id == id }
        if (index < 0) return
        val p = playlists[index]
        playlists[index] = p.copy(videos = p.videos.filter { it.id != videoId })
        persistPlaylists()
    }

    private fun persistPlaylists() {
        val arr = JSONArray()
        playlists.forEach { p ->
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            val vs = JSONArray()
            p.videos.forEach { vs.put(videoToJson(it)) }
            o.put("videos", vs)
            arr.put(o)
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    private fun readPlaylists(): List<LocalPlaylist> = readList("playlists") { arr, i ->
        val o = arr.getJSONObject(i)
        val vs = o.optJSONArray("videos") ?: JSONArray()
        LocalPlaylist(
            id = o.getString("id"),
            name = o.optString("name"),
            videos = (0 until vs.length()).mapNotNull {
                try {
                    jsonToVideo(vs.getJSONObject(it))
                } catch (e: Exception) {
                    null
                }
            },
        )
    }

    // ---------- Backup ----------

    /** Diese Werte gehören zum Gerät und kommen nicht ins Backup (PIN, Fernbedienung). */
    private val localOnlyKeys = setOf("remotePin", "remoteEnabled")

    /** Alle Daten (Einstellungen, Abos, Verlauf, Playlists, Suchen) als JSON-Text. */
    fun exportJson(): String {
        val o = JSONObject()
        o.put("app", "NovaTube")
        o.put("version", 1)
        val data = JSONObject()
        for ((key, value) in prefs.all) {
            if (key in localOnlyKeys || key.endsWith(DAMAGED_SUFFIX)) continue
            when (value) {
                is String -> data.put(key, value)
                is Int -> data.put(key, value)
                is Long -> data.put(key, value)
                is Boolean -> data.put(key, value)
                is Float -> data.put(key, value.toDouble())
                else -> {}
            }
        }
        o.put("data", data)
        return o.toString()
    }

    /** Spielt ein Backup ein. Liefert true, wenn der Text ein gültiges VexoTube-Backup war. */
    fun importJson(text: String): Boolean {
        return try {
            val o = JSONObject(text)
            if (o.optString("app") != "NovaTube") return false
            val data = o.getJSONObject("data")
            val editor = prefs.edit()
            val keys = data.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key in localOnlyKeys || key.endsWith(DAMAGED_SUFFIX)) continue
                when (val value = data.get(key)) {
                    is String -> editor.putString(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    else -> {}
                }
            }
            editor.apply()
            // Alles neu aus dem Speicher lesen.
            reloadAll()
            true
        } catch (e: Exception) {
            false
        }
    }

    // ---------- Verlauf ----------

    fun progressFor(videoId: String): HistoryEntry? = history.firstOrNull { it.video.id == videoId }

    /**
     * Merkt sich die Position im Verlauf. Die Liste wird nicht bei jedem Aufruf (alle 5 Sekunden beim Schauen) komplett
     * neu geschrieben, sondern höchstens alle 15 Sekunden; mit [flush] sofort. Beim Verlassen des Players, beim
     * Wechsel in den Hintergrund und beim Profilwechsel wird immer sofort geschrieben.
     */
    fun touchHistory(video: VideoItem, positionMs: Long, durationMs: Long, flush: Boolean = false) {
        val index = history.indexOfFirst { it.video.id == video.id }
        if (index >= 0) history.removeAt(index)
        history.add(0, HistoryEntry(video, positionMs, durationMs, System.currentTimeMillis()))
        while (history.size > 120) history.removeAt(history.lastIndex)
        historyDirty = true
        if (flush || SystemClock.elapsedRealtime() - historyWrittenAt >= HISTORY_WRITE_GAP_MS) flushHistory()
    }

    /** Schreibt einen noch nicht gespeicherten Verlauf jetzt. */
    fun flushHistory() {
        if (!historyDirty) return
        historyDirty = false
        historyWrittenAt = SystemClock.elapsedRealtime()
        persistHistory()
    }

    private var historyDirty = false
    private var historyWrittenAt = 0L
    private const val HISTORY_WRITE_GAP_MS = 15_000L

    fun isWatched(videoId: String): Boolean = history.firstOrNull { it.video.id == videoId }?.watched == true

    /** Markiert ein Video von Hand als gesehen (es erscheint dann auch im Verlauf). */
    fun markWatched(video: VideoItem) {
        val total = (video.durationSec * 1000L).coerceAtLeast(60_000L)
        touchHistory(video, total, total, flush = true)
    }

    fun removeFromHistory(videoId: String) {
        if (history.removeAll { it.video.id == videoId }) persistHistory()
    }

    fun clearHistory() {
        history.clear()
        persistHistory()
    }

    // ---------- Abos ----------

    fun isSubscribed(channelUrl: String?): Boolean =
        channelUrl != null && subs.any { it.url == channelUrl }

    fun toggleSubscription(channel: ChannelItem) {
        val index = subs.indexOfFirst { it.url == channel.url }
        if (index >= 0) subs.removeAt(index) else subs.add(0, channel)
        persistSubs()
    }

    /** Fügt Kanäle hinzu, die noch nicht abonniert sind (neue ans Ende). Liefert die Zahl der neuen Abos. */
    fun addSubscriptions(channels: List<ChannelItem>): Int {
        val known = subs.map { it.url }.toHashSet()
        var added = 0
        for (c in channels) {
            if (known.add(c.url)) {
                subs.add(c)
                added++
            }
        }
        if (added > 0) persistSubs()
        return added
    }

    /** Ersetzt die gespeicherten Angaben zu einem Kanal (z. B. nach dem Import mit Namen und Bild). */
    fun updateSubscription(channel: ChannelItem) {
        val i = subs.indexOfFirst { it.url == channel.url }
        if (i < 0) return
        subs[i] = channel
        persistSubs()
    }

    /** Zeitpunkt, bis zu dem der Abo-Feed zuletzt gesehen wurde (für den „Neu“-Punkt). 0 = noch nie. */
    val subsSeen: Long get() = prefs.getLong("subsSeen", 0L)

    fun markSubsSeen() {
        prefs.edit().putLong("subsSeen", System.currentTimeMillis()).apply()
    }

    // ---------- Kanal-Gruppen ----------

    data class SubGroup(val id: String, val name: String, val urls: List<String>)

    val groups = mutableStateListOf<SubGroup>()

    fun createGroup(name: String): SubGroup {
        val group = SubGroup("g" + System.currentTimeMillis(), name.trim().ifBlank { "Gruppe" }.take(24), emptyList())
        groups.add(group)
        persistGroups()
        return group
    }

    fun renameGroup(id: String, name: String) {
        val i = groups.indexOfFirst { it.id == id }
        val clean = name.trim().take(24)
        if (i < 0 || clean.isEmpty()) return
        groups[i] = groups[i].copy(name = clean)
        persistGroups()
    }

    fun deleteGroup(id: String) {
        if (groups.removeAll { it.id == id }) persistGroups()
    }

    fun inGroup(id: String, channelUrl: String): Boolean =
        groups.firstOrNull { it.id == id }?.urls?.contains(channelUrl) == true

    /** Nimmt einen Kanal in die Gruppe auf oder wieder heraus. Liefert true, wenn er danach drin ist. */
    fun toggleInGroup(id: String, channelUrl: String): Boolean {
        val i = groups.indexOfFirst { it.id == id }
        if (i < 0) return false
        val old = groups[i]
        val inside = old.urls.contains(channelUrl)
        groups[i] = old.copy(urls = if (inside) old.urls - channelUrl else old.urls + channelUrl)
        persistGroups()
        return !inside
    }

    private fun persistGroups() {
        val arr = JSONArray()
        groups.forEach { g ->
            val o = JSONObject()
            o.put("id", g.id)
            o.put("name", g.name)
            val urls = JSONArray()
            g.urls.forEach { urls.put(it) }
            o.put("urls", urls)
            arr.put(o)
        }
        prefs.edit().putString("groups", arr.toString()).apply()
    }

    private fun readGroups(): List<SubGroup> = readList("groups") { arr, i ->
        val o = arr.getJSONObject(i)
        val urls = o.optJSONArray("urls")
        SubGroup(
            o.getString("id"),
            o.optString("name", "Gruppe"),
            if (urls == null) emptyList() else (0 until urls.length()).mapNotNull { k -> urls.optString(k).ifBlank { null } },
        )
    }

    // ---------- Ausgeblendete Kanäle ----------

    data class HiddenChannel(val url: String, val name: String)

    val hidden = mutableStateListOf<HiddenChannel>()

    fun isHidden(channelUrl: String?): Boolean = channelUrl != null && hidden.any { it.url == channelUrl }

    fun hideChannel(url: String, name: String) {
        if (isHidden(url)) return
        hidden.add(HiddenChannel(url, name))
        persistHidden()
    }

    fun unhideChannel(url: String) {
        if (hidden.removeAll { it.url == url }) persistHidden()
    }

    private fun persistHidden() {
        val arr = JSONArray()
        hidden.forEach {
            val o = JSONObject()
            o.put("url", it.url)
            o.put("name", it.name)
            arr.put(o)
        }
        prefs.edit().putString("hidden", arr.toString()).apply()
    }

    private fun readHidden(): List<HiddenChannel> = readList("hidden") { arr, i ->
        val o = arr.getJSONObject(i)
        HiddenChannel(o.getString("url"), o.optString("name"))
    }

    // ---------- Letzte Suchen ----------

    fun addSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        recentSearches.remove(q)
        recentSearches.add(0, q)
        while (recentSearches.size > 12) recentSearches.removeAt(recentSearches.lastIndex)
        prefs.edit().putString("recentSearches", JSONArray(recentSearches.toList()).toString()).apply()
    }

    fun clearSearches() {
        recentSearches.clear()
        prefs.edit().remove("recentSearches").apply()
    }

    // ---------- Persistenz ----------

    private fun persistHistory() {
        val arr = JSONArray()
        history.forEach { e ->
            val o = JSONObject()
            o.put("video", videoToJson(e.video))
            o.put("pos", e.positionMs)
            o.put("dur", e.durationMs)
            o.put("ts", e.timestamp)
            arr.put(o)
        }
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun persistSubs() {
        val arr = JSONArray()
        subs.forEach { c ->
            val o = JSONObject()
            o.put("url", c.url)
            o.put("name", c.name)
            o.put("avatar", c.avatar ?: "")
            o.put("subs", c.subscribers)
            o.put("desc", c.description ?: "")
            arr.put(o)
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    private fun readHistory(): List<HistoryEntry> = readList("history") { arr, i ->
        val o = arr.getJSONObject(i)
        HistoryEntry(
            video = jsonToVideo(o.getJSONObject("video")),
            positionMs = o.optLong("pos", 0),
            durationMs = o.optLong("dur", 0),
            timestamp = o.optLong("ts", 0),
        )
    }

    private fun readSubs(): List<ChannelItem> = readList("subs") { arr, i ->
        val o = arr.getJSONObject(i)
        ChannelItem(
            url = o.getString("url"),
            name = o.optString("name"),
            avatar = o.optString("avatar").ifBlank { null },
            subscribers = o.optLong("subs", -1),
            description = o.optString("desc").ifBlank { null },
        )
    }

    private fun readStrings(key: String): List<String> = readList(key) { arr, i -> arr.getString(i) }

    /**
     * Liest eine gespeicherte Liste Eintrag für Eintrag. Ist etwas beschädigt, wird der Rohtext unverändert unter
     * „<name>.defekt“ aufgehoben (bevor das nächste Speichern ihn überschreibt) und im Fehlerprotokoll vermerkt.
     */
    private fun <T> readList(key: String, parse: (JSONArray, Int) -> T?): List<T> {
        val raw = prefs.getString(key, null)
        val result = SafeJson.list(raw, parse)
        if (result.damaged && raw != null) {
            prefs.edit().putString(key + DAMAGED_SUFFIX, raw).apply()
            CrashLog.note(
                "Gespeicherte Liste „$key“ war beschädigt",
                "Übersprungene Einträge: ${result.skipped}" + if (result.unreadable) ", Liste nicht lesbar" else "",
            )
        }
        return result.items
    }

    private const val DAMAGED_SUFFIX = ".defekt"

    private fun videoToJson(v: VideoItem): JSONObject {
        val o = JSONObject()
        o.put("url", v.url)
        o.put("id", v.id)
        o.put("title", v.title)
        o.put("channel", v.channel)
        o.put("channelUrl", v.channelUrl ?: "")
        o.put("thumb", v.thumbnail ?: "")
        o.put("dur", v.durationSec)
        o.put("views", v.views)
        o.put("up", v.uploaded ?: "")
        o.put("live", v.isLive)
        o.put("short", v.isShort)
        v.channelAvatar?.let { o.put("ava", it) }
        return o
    }

    private fun jsonToVideo(o: JSONObject): VideoItem = VideoItem(
        url = o.getString("url"),
        id = o.getString("id"),
        title = o.optString("title"),
        channel = o.optString("channel"),
        channelUrl = o.optString("channelUrl").ifBlank { null },
        thumbnail = o.optString("thumb").ifBlank { null },
        durationSec = o.optLong("dur", 0),
        views = o.optLong("views", -1),
        uploaded = o.optString("up").ifBlank { null },
        isLive = o.optBoolean("live", false),
        isShort = o.optBoolean("short", false),
        channelAvatar = o.optString("ava").ifBlank { null },
    )
}
