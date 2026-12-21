package app.novatube

import app.novatube.data.CrashLog
import app.novatube.data.NetWatch
import app.novatube.data.StartGuard
import android.app.Application
import app.novatube.data.NovaDownloader
import app.novatube.data.Store
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.util.Locale

class NovaApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        StartGuard.begin(this)
        CrashLog.install(this)
        Store.init(this)
        // Zweimal kurz nach dem Start abgestürzt? Dann riskante Einstellungen zurücksetzen und einen Hinweis vorbereiten.
        StartGuard.applySafeModeAndNotice()
        NetWatch.start(this)

        val locale = Locale.getDefault()
        val language = locale.language.ifBlank { "de" }
        val country = locale.country.ifBlank { "DE" }
        NewPipe.init(
            NovaDownloader.instance,
            Localization(language, country),
            ContentCountry(country),
        )
        YoutubeParsingHelper.setConsentAccepted(true)
        // HDR-Formate dem Extraktor bekannt machen (bei Fehlern bleibt alles wie bisher)
        app.novatube.player.HdrItags.register(this)
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .crossfade(true)
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(0.20).build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("images"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .build()
}
