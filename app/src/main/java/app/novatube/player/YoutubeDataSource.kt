package app.novatube.player

import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import app.novatube.data.Net
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.concurrent.atomic.AtomicInteger

/**
 * Datenquelle für YouTube-Streams. Sie fragt die Videodaten so an, wie YouTube sie von einem
 * Browser bzw. dem jeweiligen Client erwartet (passender User-Agent, Herkunfts-Header, das kleine
 * POST-Format für /videoplayback, Anfragenummer `rn`). Ohne das lehnt der Server viele Streams
 * mit 403 ab. Umgesetzt wie in NewPipe.
 */
object YoutubeDataSource {

    enum class Mode(val label: String) {
        /** Wie NewPipe bei normalen Streams: POST, Bereich als Range-Header. */
        RangeHeader("Header"),

        /** Wie der Web-Client: POST, Bereich als URL-Parameter `range=`. */
        RangeParam("Parameter"),

        /** Einfache GET-Anfrage mit Range-Header, ohne POST (auch für HLS und Untertitel). */
        Plain("Einfach"),
    }

    private val videoPlaybackBody = byteArrayOf(0x78, 0x00)
    private val requestNumber = AtomicInteger(0)

    fun factory(mode: Mode): DataSource.Factory =
        ResolvingDataSource.Factory(
            OkHttpDataSource.Factory(Net.mediaClient),
            ResolvingDataSource.Resolver { spec -> resolve(spec, mode) },
        )

    /** Welche Anfrage-Arten für diese URL infrage kommen, in der Reihenfolge der Bevorzugung. */
    fun modesFor(url: String): List<Mode> =
        if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
            listOf(Mode.RangeHeader, Mode.RangeParam, Mode.Plain)
        } else {
            listOf(Mode.RangeHeader, Mode.Plain)
        }

    /** Wandelt eine Anfrage der Player-Bibliothek in die Form um, die YouTube akzeptiert. */
    fun resolve(spec: DataSpec, mode: Mode): DataSpec {
        val uri = spec.uri
        val host = uri.host ?: return spec
        if (!host.endsWith("googlevideo.com") && !host.endsWith("youtube.com")) {
            return spec
        }

        val url = uri.toString()
        val headers = HashMap<String, String>(spec.httpRequestHeaders)

        headers["User-Agent"] = if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
            YoutubeParsingHelper.getVisionOsUserAgent(null)
        } else {
            Net.USER_AGENT
        }
        val web = YoutubeParsingHelper.isWebStreamingUrl(url)
        if (web) {
            headers["Origin"] = "https://www.youtube.com"
            headers["Referer"] = "https://www.youtube.com"
            headers["Sec-Fetch-Dest"] = "empty"
            headers["Sec-Fetch-Mode"] = "cors"
            headers["Sec-Fetch-Site"] = "cross-site"
        }
        headers["TE"] = "trailers"

        val withHeaders = spec.withRequestHeaders(headers)
        if (mode == Mode.Plain) return withHeaders

        val path = uri.path
        if (path == null || !path.startsWith("/videoplayback")) return withHeaders

        val builder = withHeaders.buildUpon()
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(videoPlaybackBody)

        var target = uri
        if (uri.getQueryParameter("rn") == null) {
            target = target.buildUpon()
                .appendQueryParameter("rn", requestNumber.incrementAndGet().toString())
                .build()
        }

        if (mode == Mode.RangeParam && uri.getQueryParameter("range") == null) {
            val start = spec.position
            val end = if (spec.length != C.LENGTH_UNSET.toLong()) {
                (start + spec.length - 1).toString()
            } else {
                ""
            }
            target = target.buildUpon().appendQueryParameter("range", "$start-$end").build()
            // Der Bereich steckt jetzt in der URL, daher darf kein Range-Header mehr gesendet werden.
            builder.setPosition(0).setLength(C.LENGTH_UNSET.toLong())
        }
        return builder.setUri(target).build()
    }

    /**
     * Wiederholt bei Verbindungsproblemen nur kurz und gibt bei Ablehnung durch den Server (4xx)
     * sofort auf, statt wie üblich mehrere Sekunden zu warten. Der Player probiert dann gleich
     * den nächsten Weg.
     */
    class FastFailPolicy : DefaultLoadErrorHandlingPolicy(2) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val e = loadErrorInfo.exception
            if (e is HttpDataSource.InvalidResponseCodeException && e.responseCode in 400..499) {
                return C.TIME_UNSET
            }
            val delay = super.getRetryDelayMsFor(loadErrorInfo)
            return if (delay == C.TIME_UNSET) delay else minOf(delay, 500L)
        }
    }
}
