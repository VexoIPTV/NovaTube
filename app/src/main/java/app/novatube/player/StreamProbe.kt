package app.novatube.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import app.novatube.data.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Schnelltest: Fragt von einem Stream die ersten Bytes an und meldet, ob YouTube die Anfrage in der
 * jeweiligen Form annimmt. So wählt der Player gleich den Weg, der funktioniert, statt jeden Weg
 * einzeln mit mehreren Sekunden Wartezeit auszuprobieren.
 */
object StreamProbe {

    class ProbeResult(val mode: YoutubeDataSource.Mode, val code: Int, val millis: Long, val error: String?) {
        val ok: Boolean get() = code == 200 || code == 206
        val text: String get() = if (error != null) "${mode.label} Fehler ($error)" else "${mode.label} $code"
    }

    suspend fun probe(url: String, mode: YoutubeDataSource.Mode): ProbeResult {
        val started = System.nanoTime()
        fun elapsed() = (System.nanoTime() - started) / 1_000_000L
        return try {
            val spec = DataSpec.Builder()
                .setUri(Uri.parse(url))
                .setPosition(0L)
                .setLength(2L)
                .build()
            val resolved = YoutubeDataSource.resolve(spec, mode)

            val builder = Request.Builder().url(resolved.uri.toString())
            for ((name, value) in resolved.httpRequestHeaders) builder.header(name, value)
            builder.header("Accept-Encoding", "identity")
            if (resolved.position != 0L || resolved.length != C.LENGTH_UNSET.toLong()) {
                val end = if (resolved.length != C.LENGTH_UNSET.toLong()) {
                    (resolved.position + resolved.length - 1).toString()
                } else {
                    ""
                }
                builder.header("Range", "bytes=${resolved.position}-$end")
            }
            val body = resolved.httpBody
            builder.method(resolved.httpMethodString, body?.toRequestBody(null))

            val response = execute(Net.probeClient.newCall(builder.build()))
            val code = response.code
            response.close()
            ProbeResult(mode, code, elapsed(), null)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ProbeResult(mode, -1, elapsed(), e.javaClass.simpleName)
        }
    }

    /** Testet mehrere Anfrage-Arten gleichzeitig. */
    suspend fun probeAll(url: String, modes: List<YoutubeDataSource.Mode>): List<ProbeResult> =
        coroutineScope {
            modes.map { mode -> async(Dispatchers.IO) { probe(url, mode) } }.awaitAll()
        }

    private suspend fun execute(call: Call): Response = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWith(kotlin.Result.failure(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) cont.resume(response) else response.close()
                }
            })
        }
    }
}
