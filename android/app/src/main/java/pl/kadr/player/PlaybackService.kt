package pl.kadr.player

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.Binder
import android.os.PowerManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal data class PlaybackScreen(
    val video: Video? = null,
    val source: PlaybackSource? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val endedQueue: Boolean = false
)

@UnstableApi
class PlaybackService : Service(), Player.Listener {
    internal inner class Connection : Binder() {
        val playback get() = this@PlaybackService
    }

    override fun onBind(intent: Intent): IBinder = Connection()

    private val app get() = application as KadrApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    internal val screen = MutableStateFlow(PlaybackScreen())
    internal lateinit var player: ExoPlayer
        private set
    private lateinit var controls: MediaControls
    private var extraction: Job? = null
    private var observe: Job? = null
    private var timeout: Job? = null
    private var foreground = false
    private var wanted = false
    private var refresh = true
    private var start = 0L
    private var save: ((Long) -> Unit)? = null
    private var lastPosition = -1L
    private var played = false
    private var version = 0L
    internal val position get() = if (player.mediaItemCount == 0) start else player.currentPosition.coerceAtLeast(0)
    internal val canSkip get() = app.inbox.data.playing && app.inbox.data.items.size > 1

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(this)
        controls = MediaControls(this)
        scope.launch {
            while (isActive) {
                delay(30000)
                if (player.isPlaying) record()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "play" -> play()
            "pause" -> pause()
            "next" -> skip()
            "stop" -> clear()
        }
        if (!foreground) stopSelfResult(startId)
        return START_NOT_STICKY
    }

    private fun promote(): Boolean {
        if (foreground) return true
        return try {
            startService(Intent(this, PlaybackService::class.java))
            startForeground(61, controls.notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            foreground = true
            controls.activate()
            true
        } catch (_: IllegalStateException) {
            stopSelf()
            wanted = false
            screen.value = screen.value.copy(error = "Otwórz Kadr i spróbuj ponownie.")
            false
        }
    }

    private fun demote() {
        timeout?.cancel()
        timeout = null
        if (!foreground) return
        foreground = false
        controls.deactivate()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    internal fun publish() {
        if (!foreground) return
        controls.update()
        if (wanted) {
            timeout?.cancel()
            timeout = null
        } else if (timeout == null) {
            timeout = scope.launch {
                delay(600000)
                if (!wanted) demote()
            }
        }
    }

    internal fun play() {
        val state = screen.value
        if (state.video == null || state.error != null) return
        wanted = true
        if (!promote()) return
        if (!state.loading) {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
        publish()
    }

    internal fun pause() {
        wanted = false
        player.pause()
        record()
        publish()
    }

    internal fun skip() {
        val queue = app.inbox.data
        val current = screen.value.video ?: return
        queue.advance(current) { next ->
            app.inbox.save()
            if (next == null) clear(true) else load(next, 0, true)
        }
    }

    private fun resetPlayer() {
        version++
        observe?.cancel()
        extraction?.cancel()
        record()
        played = false
        save = null
        lastPosition = -1L
        player.pause()
        player.stop()
        player.clearMediaItems()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE).build()
    }

    internal fun clear(ended: Boolean = false) {
        resetPlayer()
        app.inbox.data.stop()
        screen.value = PlaybackScreen(endedQueue = ended)
        wanted = false
        start = 0
        demote()
    }

    internal fun load(video: Video, from: Long, autoplay: Boolean, allowRefresh: Boolean = true) {
        resetPlayer()
        start = from
        refresh = allowRefresh
        wanted = autoplay
        screen.value = PlaybackScreen(video, loading = true)
        if (!autoplay) demote() else if (!promote()) return
        publish()
        observe = scope.launch { app.inbox.state.collect { publish() } }
        extraction = scope.launch {
            val power = getSystemService(PowerManager::class.java)
            val wake = if (autoplay) power?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kadr:Next") else null
            try {
                wake?.acquire(90000L)
                val source = if (video.source == Source.YOUTUBE) {
                    save = app.history.recorder(video)
                    runInterruptible(app.extractorDispatcher) { YouTubeResolver.resolve(video.value) }
                } else null
                ensureActive()
                prepareSource(player, video, source, start)
                player.playWhenReady = wanted
                screen.value = PlaybackScreen(video, source)
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                fail(YouTubeResolver.errorMessage(e))
            } finally {
                if (wake?.isHeld == true) wake.release()
            }
        }
    }

    private fun fail(message: String) {
        wanted = false
        player.pause()
        screen.value = screen.value.copy(loading = false, error = message)
        demote()
    }

    private fun record() {
        if (!played) return
        val value = if (player.playbackState == Player.STATE_ENDED) 0L else position
        if (lastPosition != value) {
            lastPosition = value
            save?.invoke(value)
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) played = true
        record()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (!screen.value.loading && player.playerError == null &&
            events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
            wanted = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        }
        publish()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_ENDED) return
        val expected = version
        scope.launch {
            if (expected != version || player.playbackState != Player.STATE_ENDED) return@launch
            if (app.inbox.data.playing) skip() else {
                wanted = false
                demote()
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val video = screen.value.video ?: return
        val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        val resume = wanted
        val expected = version
        scope.launch {
            if (expected != version) return@launch
            if (refresh && code == 403 && video.source == Source.YOUTUBE) {
                load(video, position, resume, false)
            } else fail(playbackError(video, error, code))
        }
    }

    internal fun isRequested() = wanted

    override fun onDestroy() {
        record()
        app.inbox.data.stop()
        scope.cancel()
        controls.release()
        player.removeListener(this)
        player.release()
        super.onDestroy()
    }
}
