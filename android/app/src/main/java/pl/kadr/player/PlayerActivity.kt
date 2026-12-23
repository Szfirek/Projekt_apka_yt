package pl.kadr.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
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
    private var playback: PlaybackService? = null
    private var watching: Job? = null
    private var pendingPlay = false
    private var restoreQueue = false
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val service = (binder as PlaybackService.Connection).playback
            playback = service
            if (service.screen.value.video == null || pendingPlay) {
                selected?.let {
                    if (restoreQueue) queue.restore(it)
                    service.load(it, positionMs, pendingPlay)
                }
            }
            restoreQueue = false
            pendingPlay = false
            watchPlayback()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            detach()
            playback = null
        }
    }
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
        queue = LocalQueue(screen, app.inbox, ::retryShares, ::playQueued) { playback?.publish() }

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
            playback?.let { service ->
                service.screen.value.video?.let { service.load(it, service.position, false) }
            }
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
            restoreQueue = savedInstanceState.getBoolean("queuePlaying")
        }
        bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
        if (!bound) {
            screen.message("Nie udało się połączyć z odtwarzaczem.", true)
        }
    }

    private fun configure(settings: ServerSettings) {
        cancelLookup()
        if (selected != null || queue.playing) {
            playback?.clear()
            selected = null
            positionMs = 0L
            screen.reset()
        }
        app.configure(settings)
        queue = LocalQueue(screen, app.inbox, ::retryShares, ::playQueued) { playback?.publish() }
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
        if (video == null) {
            playback?.clear(true)
            return
        }
        show(video, 0, true)
    }

    private fun select(video: Video, startMs: Long = 0L) {
        queue.stop()
        cancelLookup()
        show(video, startMs, false)
    }

    private fun show(video: Video, startMs: Long, autoplay: Boolean) {
        selected = video
        positionMs = startMs
        pendingPlay = playback == null && autoplay
        playback?.load(video, startMs, autoplay)
        screen.root.post { screen.root.smoothScrollTo(0, 0) }
    }

    private fun detach() {
        watching?.cancel()
        mp4?.release()
        mp4 = null
    }

    private fun watchPlayback() {
        val service = playback ?: return
        if (!active) return
        detach()
        watching = scope.launch {
            service.screen.collect { state ->
                mp4?.release()
                mp4 = null
                selected = state.video
                queue.draw()
                if (state.video == null) {
                    screen.reset()
                    if (state.endedQueue) screen.message("Koniec kolejki.")
                } else {
                    screen.begin(state.video)
                    state.source?.let { screen.showQuality(it) }
                    when {
                        state.error != null -> {
                            screen.fullscreen.exit()
                            screen.message(state.error, true)
                        }
                        state.loading -> screen.message("Ładowanie filmu…")
                        else -> mp4 = Mp4Player(screen, service)
                    }
                }
            }
        }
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
        watchPlayback()
        pendingLink?.let { submit(it, pendingQueue) }
    }

    override fun onPause() {
        active = false
        lookup?.cancel()
        observeUpdates?.cancel()
        positionMs = playback?.position ?: positionMs
        super.onPause()
    }

    override fun onStop() {
        detach()
        super.onStop()
    }

    override fun onDestroy() {
        detach()
        if (bound) unbindService(connection)
        playback = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("position", playback?.position ?: positionMs)
        outState.putString("pending", pendingLink)
        outState.putBoolean("pendingQueue", pendingQueue)
        outState.putBoolean("queuePlaying", queue.playing)
        (playback?.screen?.value?.video ?: selected)?.let { video ->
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
