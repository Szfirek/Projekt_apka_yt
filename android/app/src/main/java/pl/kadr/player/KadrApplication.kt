package pl.kadr.player

import android.app.Application
import android.util.Log
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.concurrent.Executors

class KadrApplication : Application() {

    internal val extractorExecutor =
        Executors.newSingleThreadExecutor()

    override fun onCreate() {
        super.onCreate()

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