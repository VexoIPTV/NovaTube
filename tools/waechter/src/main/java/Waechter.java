import okhttp3.OkHttpClient;
import okhttp3.RequestBody;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.downloader.Downloader;
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException;
import org.schabi.newpipe.extractor.localization.ContentCountry;
import org.schabi.newpipe.extractor.localization.Localization;
import org.schabi.newpipe.extractor.search.SearchInfo;
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.DeliveryMethod;
import org.schabi.newpipe.extractor.stream.Stream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.VideoStream;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * YouTube-Wächter: prüft mit dem eingebauten Extractor, ob YouTube noch Daten liefert (Videoinfos, Streams,
 * Suche) und ob die Stream-Adressen Daten herausgeben. Ergebnis: ok | blocked | denied | broken.
 *
 * ok      alles geht
 * blocked YouTube sperrt den Test-Server (Bot-Abfrage o. Ä.); der Test sagt nichts über die App
 * denied  Infos kommen, aber die Streams werden abgelehnt (PoToken-Pflicht oder IP-Sperre)
 * broken  YouTube hat etwas geändert, der Extractor kommt nicht mehr damit klar
 */
public class Waechter {

    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0";
    static final OkHttpClient HTTP = new OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build();
    static final List<String> LOG = new ArrayList<>();

    static void log(String line) {
        System.out.println(line);
        LOG.add(line);
    }

    static class Dl extends Downloader {
        @Override
        public org.schabi.newpipe.extractor.downloader.Response execute(org.schabi.newpipe.extractor.downloader.Request r)
            throws java.io.IOException, ReCaptchaException {
            String method = r.httpMethod();
            String url = r.url();
            byte[] body = r.dataToSend();
            boolean needsBody = method.equalsIgnoreCase("POST") || method.equalsIgnoreCase("PUT");
            RequestBody rb = body != null ? RequestBody.create(body) : (needsBody ? RequestBody.create(new byte[0]) : null);
            okhttp3.Request.Builder b = new okhttp3.Request.Builder().method(method, rb).url(url).header("User-Agent", UA);
            if (url.contains("youtube.com")) b.header("Cookie", "SOCS=CAE=");
            for (Map.Entry<String, List<String>> e : r.headers().entrySet()) {
                b.removeHeader(e.getKey());
                for (String v : e.getValue()) b.addHeader(e.getKey(), v);
            }
            b.removeHeader("Accept-Encoding");
            try (okhttp3.Response resp = HTTP.newCall(b.build()).execute()) {
                if (resp.code() == 429) throw new ReCaptchaException("429", url);
                String text = resp.body() != null ? resp.body().string() : null;
                return new org.schabi.newpipe.extractor.downloader.Response(
                    resp.code(), resp.message(), resp.headers().toMultimap(), text, resp.request().url().toString());
            }
        }
    }

    /** Sieht der Fehler nach einer Sperre des Test-Servers aus (und nicht nach einer YouTube-Änderung)? */
    static boolean looksBlocked(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof ReCaptchaException) return true;
            String m = String.valueOf(c.getMessage()).toLowerCase(Locale.ROOT);
            if (m.contains("sign in to confirm") || m.contains("not a bot") || m.contains("captcha")
                || m.contains("429") || m.contains("too many requests") || m.contains("got html document")) {
                return true;
            }
        }
        return false;
    }

    /** Fragt die ersten Bytes eines Streams an (wie die App: POST mit range-Parameter, Range-Header oder GET). */
    static String lastCodes = "";

    static int probe(String url) {
        StringBuilder codes = new StringBuilder();
        String ua = YoutubeParsingHelper.isVisionOsStreamingUrl(url) ? YoutubeParsingHelper.getVisionOsUserAgent(null) : UA;
        boolean web = YoutubeParsingHelper.isWebStreamingUrl(url);
        int last = -1;
        for (int mode = 0; mode < 3; mode++) {
            try {
                String u = mode == 0 ? url + "&range=0-1&rn=1" : url;
                okhttp3.Request.Builder b = new okhttp3.Request.Builder().url(u).header("User-Agent", ua).header("TE", "trailers");
                if (web) {
                    b.header("Origin", "https://www.youtube.com").header("Referer", "https://www.youtube.com")
                        .header("Sec-Fetch-Dest", "empty").header("Sec-Fetch-Mode", "cors").header("Sec-Fetch-Site", "cross-site");
                }
                if (mode == 1) b.header("Range", "bytes=0-1");
                if (mode == 2) b.header("Range", "bytes=0-1");
                if (mode <= 1) b.post(RequestBody.create(new byte[]{0x78, 0x00})); else b.get();
                try (okhttp3.Response r = HTTP.newCall(b.build()).execute()) {
                    last = r.code();
                    codes.append(r.code()).append(' ');
                    if (r.code() == 200 || r.code() == 206) {
                        lastCodes = codes.toString().trim();
                        return r.code();
                    }
                }
            } catch (Exception e) {
                last = -2;
                codes.append("Fehler ");
            }
        }
        lastCodes = codes.toString().trim();
        return last;
    }

    static Stream firstProgressive(List<? extends Stream> list) {
        for (Stream s : list) {
            if (s.getDeliveryMethod() == DeliveryMethod.PROGRESSIVE_HTTP && s.getContent() != null && !s.getContent().isEmpty()) return s;
        }
        return null;
    }

    /** Kurzbeschreibung einer Stream-Adresse (Client, Host, maskierte IP) für das Protokoll. */
    static String describe(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String c = "?";
            String ip = "?";
            for (String kv : uri.getRawQuery().split("&")) {
                if (kv.startsWith("c=")) c = kv.substring(2);
                if (kv.startsWith("ip=")) ip = kv.substring(3).replaceAll("(\\d+\\.\\d+\\.\\d+\\.)\\d+", "$1x");
            }
            String host = uri.getHost() == null ? "?" : uri.getHost().replaceAll("^[^.]+\\.", "*.");
            return "c=" + c + " host=" + host + " ip=" + ip;
        } catch (Exception e) {
            return "";
        }
    }

    /** Prüft ein Video. Rückgabe: ok | blocked | denied | broken. */
    static String checkVideo(String id) {
        try {
            StreamInfo info = StreamInfo.getInfo("https://www.youtube.com/watch?v=" + id);
            List<VideoStream> video = info.getVideoOnlyStreams();
            List<AudioStream> audio = info.getAudioStreams();
            if (info.getName() == null || info.getName().isEmpty() || video.isEmpty() || audio.isEmpty()) {
                log("  " + id + ": BROKEN (keine Streams: video=" + video.size() + " audio=" + audio.size() + ")");
                return "broken";
            }
            Stream v = firstProgressive(video);
            Stream a = firstProgressive(audio);
            if (v == null || a == null) {
                log("  " + id + ": BROKEN (keine direkten Stream-Adressen)");
                return "broken";
            }
            int cv = probe(v.getContent());
            String vc = lastCodes;
            int ca = probe(a.getContent());
            String ac = lastCodes;
            boolean ok = (cv == 200 || cv == 206) && (ca == 200 || ca == 206);
            log("  " + id + ": " + info.getName() + " | " + video.size() + " Video-, " + audio.size() + " Audio-Streams | Stream-Test Video=" + cv + " Audio=" + ca
                + " [Modi Video: " + vc + " | Audio: " + ac + "] " + describe(v.getContent()));
            return ok ? "ok" : "denied";
        } catch (Throwable t) {
            boolean blocked = looksBlocked(t);
            log("  " + id + ": " + (blocked ? "BLOCKED" : "BROKEN") + " (" + t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).split("\n")[0] + ")");
            return blocked ? "blocked" : "broken";
        }
    }

    static String checkSearch() {
        try {
            SearchInfo s = SearchInfo.getInfo(ServiceList.YouTube, ServiceList.YouTube.getSearchQHFactory().fromQuery("nasa"));
            int n = s.getRelatedItems().size();
            log("  Suche 'nasa': " + n + " Treffer");
            return n > 0 ? "ok" : "broken";
        } catch (Throwable t) {
            boolean blocked = looksBlocked(t);
            log("  Suche: " + (blocked ? "BLOCKED" : "BROKEN") + " (" + t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).split("\n")[0] + ")");
            return blocked ? "blocked" : "broken";
        }
    }

    public static void main(String[] args) throws Exception {
        NewPipe.init(new Dl(), new Localization("de", "DE"), new ContentCountry("DE"));
        YoutubeParsingHelper.setConsentAccepted(true);

        String[] ids = {"jNQXAC9IVRw", "aqz-KE-bpKQ", "dQw4w9WgXcQ"};
        List<String> results = new ArrayList<>();
        log("Videos:");
        for (String id : ids) results.add(checkVideo(id));
        log("Suche:");
        String search = checkSearch();

        int ok = 0;
        boolean anyBroken = search.equals("broken");
        boolean anyDenied = false;
        for (String r : results) {
            if (r.equals("ok")) ok++;
            if (r.equals("broken")) anyBroken = true;
            if (r.equals("denied")) anyDenied = true;
        }
        String status;
        if (ok >= 2 && search.equals("ok")) status = "ok";
        else if (anyBroken) status = "broken";
        else if (anyDenied) status = "denied";
        else status = "blocked";

        log("ERGEBNIS: " + status);

        try (PrintWriter w = new PrintWriter(new FileWriter("waechter-report.txt"))) {
            for (String l : LOG) w.println(l);
        }
        try (PrintWriter w = new PrintWriter(new FileWriter("waechter-status.txt"))) {
            w.println(status);
        }
    }
}
