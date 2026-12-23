package pl.kadr.player

import android.app.Application
import android.util.Log
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher

class KadrApplication : Application() {

    internal val extractorDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    internal lateinit var backend: Backend
        private set
    internal lateinit var history: WatchHistory
        private set

    internal lateinit var inbox: ShareInbox
        private set
    internal var serverConfigured = false
        private set

    internal fun configure(settings: ServerSettings) {
        if (::inbox.isInitialized) inbox.close()
        if (::history.isInitialized) history.close()
        backend = Backend(settings)
        history = WatchHistory(this, backend, settings)
        serverConfigured = settings.address.isNotBlank()
        val profile = settings.historyName
        val prefs = getSharedPreferences("queue_" + profile, MODE_PRIVATE)
        inbox = ShareInbox(
            profile,
            QueueItems(prefs.getString("items", "").orEmpty()),
            prefs.getString("pendingShares", "[]").orEmpty(),
            { items, pending ->
                prefs.edit().putString("items", items).putString("pendingShares", pending).apply()
            },
            backend::resolve
        )
    }

    override fun onCreate() {
        super.onCreate()
        configure(ServerSettings.load(this))

        val downloader = KadrDownloader()

        NewPipe.init(
            downloader,
            Localization("pl", "PL")
        )

        if (NewPipe.getDownloader() === downloader) {
            Log.i(
                "KadrNewPipe",
                "NewPipeExtractor zainicjalizowany poprawnie"
            )
        } else {
            Log.e(
                "KadrNewPipe",
                "Błąd inicjalizacji NewPipeExtractor"
            )
        }
    }
}
