package app.novatube.player

import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import app.novatube.data.Net
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.concurrent.atomic.AtomicInteger

/**
 * Datenquelle für YouTube-Streams. Sie fragt die Videodaten so an, wie YouTube sie von einem
 * Browser bzw. dem jeweiligen Client erwartet (passender User-Agent, Herkunfts-Header, das kleine
 * POST-Format für /videoplayback). Ohne das lehnt der Server viele Streams mit 403 ab.
 */
object YoutubeDataSource {

    enum class Mode {
        /** Wie der Web-Client: Bereich als URL-Parameter `range=` statt als Range-Header. */
        RangeParam,

        /** Normaler Range-Header (Rückfall, falls RangeParam nicht klappt). */
        RangeHeader,

        /** Nur Header, kein POST (für HLS-Listen/-Segmente und Untertitel). */
        Plain,
    }

    private val videoPlaybackBody = byteArrayOf(0x78, 0x00)
    private val requestNumber = AtomicInteger(0)

    fun factory(mode: Mode): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        return ResolvingDataSource.Factory(
            http,
            ResolvingDataSource.Resolver { spec -> resolve(spec, mode) },
        )
    }

    private fun resolve(spec: DataSpec, mode: Mode): DataSpec {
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

        if (mode == Mode.RangeParam && web && uri.getQueryParameter("range") == null) {
            val start = spec.position
            val end = if (spec.length != C.LENGTH_UNSET.toLong()) {
                (start + spec.length - 1).toString()
            } else {
                ""
            }
            val newUri = uri.buildUpon()
                .appendQueryParameter("range", "$start-$end")
                .appendQueryParameter("rn", requestNumber.incrementAndGet().toString())
                .build()
            // Der Bereich steckt jetzt in der URL, daher darf kein Range-Header mehr gesendet werden.
            builder.setUri(newUri).setPosition(0).setLength(C.LENGTH_UNSET.toLong())
        }
        return builder.build()
    }
}
