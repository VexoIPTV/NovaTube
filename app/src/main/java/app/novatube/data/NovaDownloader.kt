package app.novatube.data

import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException

/**
 * Netzwerkschicht für NewPipeExtractor, umgesetzt mit OkHttp.
 */
class NovaDownloader private constructor() : Downloader() {

    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val url = request.url()

        val sendBody: ByteArray? = request.dataToSend()
        val needsBody = method.equals("POST", ignoreCase = true) ||
            method.equals("PUT", ignoreCase = true) ||
            method.equals("PATCH", ignoreCase = true)
        val requestBody: RequestBody? = when {
            sendBody != null -> sendBody.toRequestBody(null)
            needsBody -> ByteArray(0).toRequestBody(null)
            else -> null
        }

        val builder = okhttp3.Request.Builder()
            .method(method, requestBody)
            .url(url)
            .header("User-Agent", Net.USER_AGENT)

        // Einwilligungs-Cookie, damit YouTube in der EU keine Zustimmungsseite statt der Daten liefert.
        if (url.contains("youtube.com")) {
            builder.header("Cookie", "SOCS=CAE=")
        }

        for ((name, values) in request.headers()) {
            builder.removeHeader(name)
            for (value in values) {
                builder.addHeader(name, value)
            }
        }
        // OkHttp soll die Kompression selbst aushandeln und entpacken.
        builder.removeHeader("Accept-Encoding")

        val result: Response = Net.client.newCall(builder.build()).execute().use { response ->
            if (response.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", url)
            }
            val text: String? = response.body?.string()
            val latestUrl: String = response.request.url.toString()
            Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                text,
                latestUrl,
            )
        }
        return result
    }

    companion object {
        val instance: NovaDownloader by lazy { NovaDownloader() }
    }
}
