package app.novatube.remote

import app.novatube.data.CrashLog
import app.novatube.data.JankBook
import app.novatube.ui.JankMeter
import app.novatube.data.SubsEnrich
import app.novatube.data.SubsImport
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.novatube.data.Store
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Kleiner Webserver im WLAN: Mit dem Handy lassen sich Links abspielen, Videos suchen, steuern und
 * das Backup laden. Ist standardmäßig aus; jede Anfrage braucht die PIN aus den Einstellungen.
 */
object RemoteServer {

    var running by mutableStateOf(false)
        private set
    var port by mutableStateOf(0)
        private set

    private var server: ServerSocket? = null
    private val main = Handler(Looper.getMainLooper())
    private val failures = ArrayDeque<Long>()

    /** Startet oder stoppt den Server passend zur Einstellung. */
    fun sync() {
        if (Store.remoteEnabled) start() else stop()
    }

    @Synchronized
    private fun start() {
        if (server != null) return
        var socket: ServerSocket? = null
        var chosen = 0
        for (p in 8765..8775) {
            try {
                socket = ServerSocket(p)
                chosen = p
                break
            } catch (e: IOException) {
                // Port belegt, nächsten probieren
            }
        }
        val s = socket ?: return
        server = s
        port = chosen
        running = true
        val thread = Thread { acceptLoop(s) }
        thread.isDaemon = true
        thread.name = "NovaRemote"
        thread.start()
    }

    @Synchronized
    private fun stop() {
        try {
            server?.close()
        } catch (e: IOException) {
            // egal
        }
        server = null
        running = false
        port = 0
    }

    /** Adressen des Geräts im lokalen Netz (nur IPv4). */
    fun addresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .map { it.hostAddress ?: "" }
            .filter { it.isNotBlank() }
    } catch (e: Exception) {
        emptyList()
    }

    private fun acceptLoop(s: ServerSocket) {
        val pool = Executors.newFixedThreadPool(4)
        while (!s.isClosed) {
            try {
                val client = s.accept()
                pool.execute { handle(client) }
            } catch (e: IOException) {
                break
            }
        }
        pool.shutdown()
    }

    // ---------- HTTP ----------

    private class Request(val method: String, val target: String, val body: ByteArray)

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
            if (sb.length > 8192) return null
        }
        return sb.toString()
    }

    private fun readRequest(input: InputStream): Request? {
        val first = readLine(input) ?: return null
        val parts = first.split(' ')
        if (parts.size < 2) return null
        var length = 0
        while (true) {
            val line = readLine(input) ?: return null
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals("content-length", ignoreCase = true)) {
                length = line.substring(colon + 1).trim().toIntOrNull() ?: 0
            }
        }
        if (length < 0 || length > MAX_BODY) return null
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        return Request(parts[0].uppercase(), parts[1], body)
    }

    private fun respond(
        socket: Socket,
        status: String,
        type: String,
        body: ByteArray,
        extraHeader: String = "",
    ) {
        val head = "HTTP/1.1 $status\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n$extraHeader\r\n"
        val out = socket.getOutputStream()
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    private fun json(socket: Socket, status: String, o: JSONObject) =
        respond(socket, status, "application/json; charset=utf-8", o.toString().toByteArray(Charsets.UTF_8))

    private fun pinAllowed(pin: String?): Boolean? {
        val now = System.currentTimeMillis()
        synchronized(failures) {
            while (failures.isNotEmpty() && now - failures.first() > 60_000L) failures.removeFirst()
            if (failures.size >= 8) return null // vorübergehend gesperrt
        }
        val expected = Store.remotePin.toByteArray()
        val given = (pin ?: "").toByteArray()
        val ok = MessageDigest.isEqual(expected, given)
        if (!ok) synchronized(failures) { failures.addLast(now) }
        return ok
    }

    private fun <T> onMain(block: () -> T): T? {
        val task = FutureTask(block)
        main.post(task)
        return try {
            task.get(4, TimeUnit.SECONDS)
        } catch (e: Exception) {
            null
        }
    }

    private fun handle(socket: Socket) {
        try {
            socket.soTimeout = 6000
            val request = readRequest(socket.getInputStream()) ?: return
            val uri = Uri.parse("http://device" + request.target)
            val path = uri.path ?: "/"
            val pin = uri.getQueryParameter("pin")

            val allowed = pinAllowed(pin)
            if (allowed == null) {
                respond(socket, "429 Too Many Requests", "text/plain; charset=utf-8", "Zu viele Versuche. Bitte eine Minute warten.".toByteArray())
                return
            }
            if (!allowed) {
                if (path == "/" ) {
                    respond(socket, "200 OK", "text/html; charset=utf-8", LOGIN_PAGE.toByteArray(Charsets.UTF_8))
                } else {
                    json(socket, "403 Forbidden", JSONObject().put("ok", false).put("error", "PIN falsch"))
                }
                return
            }

            when {
                path == "/" -> respond(socket, "200 OK", "text/html; charset=utf-8", PAGE.toByteArray(Charsets.UTF_8))
                path == "/api/status" -> json(socket, "200 OK", status())
                path == "/api/open" -> json(socket, "200 OK", open(uri.getQueryParameter("q") ?: ""))
                path == "/api/cmd" -> json(socket, "200 OK", command(uri.getQueryParameter("c") ?: "", uri.getQueryParameter("v")))
                path == "/api/backup" -> {
                    val text = onMain { Store.exportJson() } ?: "{}"
                    respond(
                        socket,
                        "200 OK",
                        "application/json; charset=utf-8",
                        text.toByteArray(Charsets.UTF_8),
                        "Content-Disposition: attachment; filename=\"VexoTube-Backup.json\"\r\n",
                    )
                }
                path == "/api/restore" && request.method == "POST" -> {
                    val ok = onMain { Store.importJson(String(request.body, Charsets.UTF_8)) } ?: false
                    json(socket, "200 OK", JSONObject().put("ok", ok))
                }
                path == "/api/log" -> {
                    // Die Ruckel-Messung (nur im Speicher) steht am Ende der Antwort, nicht in der Datei.
                    val jank = JankMeter.report()
                    val jankText = if (jank.isEmpty()) {
                        ""
                    } else {
                        "\n--- Ruckeln seit dem App-Start ---\n" + JankBook.LEGEND + "\n" + jank.joinToString("\n") + "\n"
                    }
                    val text = CrashLog.read().ifBlank { "Noch keine Einträge im Fehlerprotokoll." } + jankText
                    respond(socket, "200 OK", "text/plain; charset=utf-8", text.toByteArray(Charsets.UTF_8))
                }
                path == "/api/import-subs" && request.method == "POST" -> {
                    val parsed = try {
                        SubsImport.parse(String(request.body, Charsets.UTF_8))
                    } catch (e: Exception) {
                        emptyList()
                    }
                    if (parsed.isEmpty()) {
                        json(socket, "200 OK", JSONObject().put("ok", false).put("error", "Keine Kanäle in der Datei gefunden"))
                    } else {
                        val added = onMain { Store.addSubscriptions(parsed) } ?: 0
                        val total = onMain { Store.subs.size } ?: 0
                        SubsEnrich.start(parsed)
                        json(
                            socket,
                            "200 OK",
                            JSONObject().put("ok", true).put("found", parsed.size).put("added", added).put("total", total),
                        )
                    }
                }
                else -> respond(socket, "404 Not Found", "text/plain; charset=utf-8", "Nicht gefunden".toByteArray())
            }
        } catch (e: Exception) {
            // Verbindung abgebrochen oder fehlerhafte Anfrage
        } finally {
            try {
                socket.close()
            } catch (e: IOException) {
                // egal
            }
        }
    }

    // ---------- Befehle ----------

    private fun status(): JSONObject {
        val o = JSONObject()
        val p = RemoteBus.player
        if (p == null) {
            o.put("watching", false)
        } else {
            onMain {
                o.put("watching", true)
                o.put("title", p.currentTitle)
                o.put("playing", p.isPlaying)
                o.put("position", p.positionMs)
                o.put("duration", p.durationMs)
                o.put("speed", p.speed.toDouble())
            }
        }
        return o
    }

    private val idPattern = Regex("(?:youtu\\.be/|[?&]v=|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{11})")
    private val barePattern = Regex("^[A-Za-z0-9_-]{11}$")

    private fun open(input: String): JSONObject {
        val q = input.trim()
        if (q.isEmpty()) return JSONObject().put("ok", false).put("error", "Leer")
        val id = idPattern.find(q)?.groupValues?.get(1)
            ?: if (q.startsWith("http", ignoreCase = true).not() && barePattern.matches(q) && !q.contains(' ')) q else null
        return if (id != null) {
            RemoteBus.commands.tryEmit(RemoteBus.Command.Open(id))
            JSONObject().put("ok", true).put("action", "video")
        } else {
            RemoteBus.commands.tryEmit(RemoteBus.Command.Search(q))
            JSONObject().put("ok", true).put("action", "search")
        }
    }

    private fun command(name: String, value: String?): JSONObject {
        val p = RemoteBus.player ?: return JSONObject().put("ok", false).put("error", "Es läuft gerade kein Video")
        onMain {
            when (name) {
                "toggle" -> p.togglePlay()
                "back10" -> p.seekBy(-10_000L)
                "fwd10" -> p.seekBy(10_000L)
                "back30" -> p.seekBy(-30_000L)
                "fwd30" -> p.seekBy(30_000L)
                "speed" -> value?.toFloatOrNull()?.let { p.changeSpeed(it.coerceIn(0.25f, 3f)) }
                else -> {}
            }
        }
        return JSONObject().put("ok", true)
    }

    private const val MAX_BODY = 4 * 1024 * 1024

    private const val LOGIN_PAGE = """<!doctype html><html lang="de"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>VexoTube</title>
<style>body{font-family:sans-serif;background:#0f0f14;color:#fff;padding:24px;text-align:center}
input{font-size:28px;width:160px;text-align:center;padding:10px;border-radius:12px;border:0}
button{font-size:20px;padding:12px 24px;border-radius:12px;border:0;background:#e53935;color:#fff;margin-top:16px}</style></head>
<body><h2>VexoTube Fernbedienung</h2><p>PIN eingeben (steht in den Einstellungen am Fernseher)</p>
<form method="get" action="/"><input name="pin" inputmode="numeric" autofocus><br><button>Weiter</button></form></body></html>"""

    private const val PAGE = """<!doctype html><html lang="de"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>VexoTube</title>
<style>
body{font-family:sans-serif;background:#0f0f14;color:#fff;margin:0;padding:18px;max-width:520px;margin:auto}
h2{margin:0 0 12px}
.card{background:#1b1b24;border-radius:16px;padding:14px;margin-bottom:14px}
input[type=text]{width:100%;box-sizing:border-box;font-size:18px;padding:12px;border-radius:12px;border:0;margin-bottom:10px}
button{font-size:18px;padding:12px 14px;border-radius:12px;border:0;background:#2c2c3a;color:#fff;margin:3px}
button.main{background:#e53935}
.row{display:flex;flex-wrap:wrap;justify-content:center}
small{color:#9a9aab}
#msg{color:#9a9aab;min-height:20px}
a{color:#8ab4ff}
</style></head><body>
<h2>VexoTube</h2>
<div class="card"><div id="now"><small>Lade …</small></div></div>
<div class="card">
<input type="text" id="q" placeholder="YouTube-Link oder Suchbegriff">
<div class="row"><button class="main" onclick="openQ()">Abspielen / Suchen</button></div>
<div id="msg"></div></div>
<div class="card"><div class="row">
<button onclick="cmd('back30')">-30s</button><button onclick="cmd('back10')">-10s</button>
<button class="main" onclick="cmd('toggle')">Play/Pause</button>
<button onclick="cmd('fwd10')">+10s</button><button onclick="cmd('fwd30')">+30s</button></div>
<div class="row"><small>Tempo</small></div>
<div class="row"><button onclick="cmd('speed','0.75')">0.75x</button><button onclick="cmd('speed','1')">1x</button>
<button onclick="cmd('speed','1.25')">1.25x</button><button onclick="cmd('speed','1.5')">1.5x</button>
<button onclick="cmd('speed','2')">2x</button></div></div>
<div class="card"><div class="row"><a id="bk" href="#">Backup herunterladen</a></div>
<div class="row" style="margin-top:10px"><small>Backup einspielen:</small></div>
<div class="row"><input type="file" id="f" accept=".json,application/json"><button onclick="restore()">Einspielen</button></div></div>
<div class="card"><div class="row"><a id="lg" href="#">Fehlerprotokoll öffnen</a></div></div>
<div class="card"><div class="row"><b>Abos importieren</b></div>
<div class="row"><small>Datei aus YouTube (Takeout: abos.csv), NewPipe, FreeTube oder eine OPML-Datei.</small></div>
<div class="row"><input type="file" id="sf" accept=".csv,.json,.opml,.xml,.txt"><button onclick="importSubs()">Importieren</button></div></div>
<script>
var pin=new URLSearchParams(location.search).get('pin')||'';
function u(p,extra){return p+'?pin='+encodeURIComponent(pin)+(extra||'');}
function t(ms){ms=Math.floor(ms/1000);var h=Math.floor(ms/3600),m=Math.floor(ms%3600/60),s=ms%60;
 return (h?h+':':'')+(h&&m<10?'0':'')+m+':'+(s<10?'0':'')+s;}
function say(x){document.getElementById('msg').textContent=x;}
function esc(s){return String(s).replace(/[&<>]/g,function(c){return {'&':'&amp;','<':'&lt;','>':'&gt;'}[c];});}
function status(){fetch(u('/api/status')).then(function(r){return r.json();}).then(function(o){
 var n=document.getElementById('now');
 if(!o.watching){n.innerHTML='<small>Es läuft gerade kein Video.</small>';return;}
 n.innerHTML='<b>'+esc(o.title||'')+'</b><br><small>'+(o.playing?'Läuft':'Pausiert')+' · '+t(o.position)+' / '+t(o.duration)+' · '+o.speed+'x</small>';
 }).catch(function(){});}
function openQ(){var q=document.getElementById('q').value;if(!q.trim())return;
 fetch(u('/api/open','&q='+encodeURIComponent(q))).then(function(r){return r.json();}).then(function(o){
 say(o.ok?(o.action==='video'?'Video wird geöffnet …':'Suche wird geöffnet …'):(o.error||'Fehler'));setTimeout(status,1500);});}
function cmd(c,v){fetch(u('/api/cmd','&c='+c+(v?'&v='+v:''))).then(function(r){return r.json();}).then(function(o){
 say(o.ok?'':(o.error||'Fehler'));setTimeout(status,300);});}
function restore(){var f=document.getElementById('f').files[0];if(!f){say('Erst eine Datei wählen');return;}
 var rd=new FileReader();rd.onload=function(){fetch(u('/api/restore'),{method:'POST',body:rd.result}).then(function(r){return r.json();})
 .then(function(o){say(o.ok?'Backup eingespielt':'Das ist kein gültiges VexoTube-Backup');});};rd.readAsText(f);}
function importSubs(){var f=document.getElementById('sf').files[0];if(!f){say('Erst eine Datei wählen');return;}
 var rd=new FileReader();rd.onload=function(){fetch(u('/api/import-subs'),{method:'POST',body:rd.result}).then(function(r){return r.json();})
 .then(function(o){say(o.ok?(o.added+' neue Kanäle hinzugefügt ('+o.found+' in der Datei, jetzt '+o.total+' Abos). Namen und Bilder laden im Hintergrund nach.'):(o.error||'Fehler'));});};rd.readAsText(f);}
document.getElementById('bk').href=u('/api/backup');
document.getElementById('lg').href=u('/api/log');
document.getElementById('q').addEventListener('keydown',function(e){if(e.key==='Enter')openQ();});
status();setInterval(status,3000);
</script></body></html>"""
}
