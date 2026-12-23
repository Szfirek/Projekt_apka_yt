package pl.kadr.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import org.json.JSONException
import java.io.IOException
import android.app.AlertDialog
import android.content.res.Configuration

@UnstableApi
class PlayerActivity : Activity() {
    private lateinit var screen: PlayerScreen
    private lateinit var catalog: Catalog
    private var selected: Video? = null
    private var mp4: Mp4Player? = null
    private val app get() = application as KadrApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lookup: Job? = null
    private var extraction: Job? = null
    private var observeUpdates: Job? = null
    private var pendingLink: String? = null
    private var positionMs = 0L
    private var active = false
    private lateinit var linkForm: LinkForm
    private lateinit var queue: LocalQueue
    private var pendingQueue = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen = PlayerScreen(this)
        setContentView(screen.fullscreen.root)
        catalog = readCatalog()
        queue = LocalQueue(screen, app.inbox, ::retryShares, ::playQueued)

        linkForm = LinkForm(screen, ::submit, ::configure)
        screen.refresh.setOnClickListener { app.history.refresh() }
        screen.clearHistory.setOnClickListener {
            val history = app.history

            AlertDialog.Builder(this)
                .setTitle("Wyczyścić historię?")
                .setMessage(
                    "Usuniesz wszystkie wpisy i zapisane pozycje z telefonu. " +
                            "Jeśli synchronizujesz historię, znikną też z serwera. " +
                            "Tej operacji nie można cofnąć."
                )
                .setNegativeButton("Anuluj", null)
                .setPositiveButton("Usuń") { _, _ ->
                    history.clear()
                }
                .show()
        }
        screen.pick.setOnClickListener { chooseFile() }
        screen.retry.setOnClickListener {
            positionMs = mp4?.positionMs ?: positionMs
            render()
        }
        if (savedInstanceState != null) {
            pendingLink = savedInstanceState.getString("pending")
            pendingQueue = savedInstanceState.getBoolean("pendingQueue")
            val title = savedInstanceState.getString("title") ?: "Film"
            val value = savedInstanceState.getString("value") ?: ""
            selected = when (savedInstanceState.getString("source")) {
                Source.LOCAL.name -> if (Uri.parse(value).scheme == "content")
                    Video(title, Source.LOCAL, value) else null
                Source.YOUTUBE.name -> Video(title, Source.YOUTUBE, value,
                    VideoDetails(value, title, savedInstanceState.getString("author").orEmpty(),
                        savedInstanceState.getLong("duration").takeIf { it > 0 },
                        savedInstanceState.getString("thumbnail")))
                Source.MP4.name -> Video(title, Source.MP4, value)
                else -> null
            }
            positionMs = savedInstanceState.getLong("position").coerceAtLeast(0L)
            if (savedInstanceState.getBoolean("queuePlaying")) queue.restore(selected)
        }
    }

    private fun configure(settings: ServerSettings) {
        cancelLookup()
        if (selected?.source == Source.YOUTUBE || queue.playing) {
            releasePlayers()
            selected = null
            positionMs = 0L
            screen.reset()
        }
        app.configure(settings)
        queue = LocalQueue(screen, app.inbox, ::retryShares, ::playQueued)
        bindUpdates()
        Toast.makeText(this, "Zapisano ustawienia serwera.", Toast.LENGTH_SHORT).show()
    }

    private fun retryShares() {
        val inbox = app.inbox
        scope.launch { inbox.process(retry = true) }
    }

    private fun bindUpdates() {
        observeUpdates?.cancel()
        val history = app.history
        val inbox = app.inbox
        observeUpdates = scope.launch {
            launch { inbox.state.collect { queue.draw() } }
            launch { inbox.process(retry = true) }
            launch {
                while (isActive) {
                    history.refresh()
                    delay(60000)
                }
            }
            history.state.collect { state ->
                screen.clearHistory.isEnabled = !state.clearing
                screen.refresh.isEnabled = !state.clearing

                screen.showHistory(state) { entry ->
                    select(
                        Video(
                            entry.title,
                            Source.YOUTUBE,
                            entry.videoId
                        ),
                        entry.positionMs
                    )
                }
            }
        }
    }

    private fun cancelLookup() {
        lookup?.cancel()
        pendingLink = null
        linkForm.loading(false)
    }

    private fun submit(link: String, toQueue: Boolean) {
        pendingQueue = toQueue
        lookup?.cancel()
        pendingLink = link
        linkForm.loading(true)
        lookup = scope.launch {
            try {
                val video = app.backend.resolve(link)
                if (toQueue) {
                    val message = if (queue.add(video)) {
                        linkForm.added(link)
                        "Dodano do kolejki."
                    } else {
                        "Ten film jest już w kolejce."
                    }
                    Toast.makeText(this@PlayerActivity, message, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val entry = app.history.state.value.entries.find { it.videoId == video.value }
                lookup = null
                select(video, entry?.positionMs ?: 0L)
                linkForm.added(link)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                linkForm.error(when (error) {
                    is ApiError -> error.message.orEmpty()
                    is IllegalArgumentException -> error.message ?: "Sprawdź adres serwera."
                    is IOException -> "Nie mogę połączyć się z serwerem Kadr. Sprawdź internet i adres."
                    else -> "Nie udało się odczytać odpowiedzi serwera."
                })
            } finally {
                if (isActive) {
                    linkForm.loading(false)
                    pendingLink = null
                }
            }
        }
    }

    private fun readCatalog(): Catalog = try {
        val text = assets.open("videos.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        VideoCatalog.parse(text)
    } catch (_: IOException) {
        Catalog(emptyList(), listOf("Nie znaleziono pliku assets/videos.json."))
    } catch (_: JSONException) {
        Catalog(emptyList(), listOf("Błędny JSON. Sprawdź tablicę videos w pliku videos.json."))
    } catch (e: IllegalArgumentException) {
        Catalog(emptyList(), listOf(e.message ?: "Błąd listy filmów."))
    }

    private fun playQueued(video: Video?) {
        if (!pendingQueue && pendingLink != null) cancelLookup()
        selected = video
        positionMs = 0L
        if (video == null) {
            releasePlayers()
            screen.reset()
            screen.message("Koniec kolejki.")
            return
        }
        if (active) render(resumePlayback = true)
        screen.root.post { screen.root.smoothScrollTo(0, 0) }
    }

    private fun select(video: Video, startMs: Long = 0L) {
        queue.stop()
        cancelLookup()
        selected = video
        positionMs = startMs
        if (active) render()
        screen.root.post { screen.root.smoothScrollTo(0, 0) }
    }

    private fun render(canRefresh: Boolean = true, resumePlayback: Boolean = false) {
        val video = selected ?: return
        releasePlayers()
        screen.begin(video)
        if (video.source != Source.LOCAL && !hasInternet()) {
            screen.frame.visibility = View.GONE
            screen.controls.visibility = View.GONE
            screen.message("Brak internetu. Połącz się z siecią lub wybierz plik z telefonu.", true)
            return
        }
        when (video.source) {
            Source.MP4, Source.LOCAL -> mp4 = Mp4Player(
                screen, video, positionMs,
                resumePlayback = resumePlayback,
                onFinished = { queue.finished(video) }
            )
            Source.YOUTUBE -> {
                screen.message("Pobieram strumienie…")
                extraction = scope.launch {
                    try {
                        val source = runInterruptible(app.extractorDispatcher) {
                            YouTubeResolver.resolve(video.value)
                        }
                        screen.showQuality(source)
                        val history = app.history
                        mp4 = Mp4Player(
                            screen, video, positionMs, source, resumePlayback,
                            saveProgress = history.recorder(video),
                            onFinished = { queue.finished(video) },
                            refreshSource = if (canRefresh) ({ resume ->
                                positionMs = mp4?.positionMs ?: positionMs
                                render(canRefresh = false, resumePlayback = resume)
                            }) else null
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        screen.message(YouTubeResolver.errorMessage(error), true)
                    }
                }
            }
        }
    }

    private fun hasInternet(): Boolean {
        val service = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = service.activeNetwork ?: return false
        return service.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun chooseFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/mp4"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, PICK_MP4)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Brak systemowego wyboru plików.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Obsługa systemowego wyboru plików w Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_MP4 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (uri.scheme != "content") {
            Toast.makeText(this, "Wybierz plik MP4 z urządzenia.", Toast.LENGTH_SHORT).show()
            return
        }
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        select(Video(name ?: "Mój film", Source.LOCAL, uri.toString()))
    }
    override fun onConfigurationChanged(
        newConfig: Configuration
    ) {
        super.onConfigurationChanged(newConfig)

        screen.fullscreen.rotate(newConfig)
    }


    override fun onResume() {
        super.onResume()
        active = true
        bindUpdates()
        render()
        pendingLink?.let { submit(it, pendingQueue) }
    }

    override fun onPause() {
        active = false
        lookup?.cancel()
        observeUpdates?.cancel()
        positionMs = mp4?.positionMs ?: positionMs
        releasePlayers()
        super.onPause()
    }

    private fun releasePlayers() {
        extraction?.cancel()
        mp4?.release()
        mp4 = null
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("position", mp4?.positionMs ?: positionMs)
        outState.putString("pending", pendingLink)
        outState.putBoolean("pendingQueue", pendingQueue)
        outState.putBoolean("queuePlaying", queue.playing)
        selected?.let { video ->
            outState.putString("source", video.source.name)
            outState.putString("value", video.value)
            outState.putString("title", video.title)
            video.details?.let {
                outState.putString("author", it.author)
                outState.putString("thumbnail", it.thumbnailUrl)
                outState.putLong("duration", it.durationSeconds ?: 0L)
            }
        }
    }

    private companion object {
        const val PICK_MP4 = 41
    }
}
