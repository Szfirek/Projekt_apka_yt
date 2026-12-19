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

    internal fun configure(settings: ServerSettings) {
        if (::history.isInitialized) history.close()
        backend = Backend(settings)
        history = WatchHistory(this, backend, settings)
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
