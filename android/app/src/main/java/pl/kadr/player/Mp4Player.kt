package pl.kadr.player

import android.net.Uri
import android.widget.SeekBar
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.util.Locale

@UnstableApi
internal class Mp4Player(
    private val screen: PlayerScreen,
    private val video: Video,
    startMs: Long,
    private val source: PlaybackSource? = null,
    resumePlayback: Boolean = false,
    private val saveProgress: (Long) -> Unit = {},
    private val onFinished: () -> Unit = {},
    private val refreshSource: ((Boolean) -> Unit)? = null
) : Player.Listener {
    private val view = PlayerView(screen.frame.context)
    private val player = ExoPlayer.Builder(view.context).build()
    private var dragging = false
    private var started = false
    private var lastSave = 0L
    private var savedPosition: Long? = null
    val positionMs: Long get() = player.currentPosition.coerceAtLeast(0L)

    private val ticker = object : Runnable {
        override fun run() {
            if (!dragging && player.playerError == null) updateProgress()
            if (player.isPlaying && android.os.SystemClock.elapsedRealtime() - lastSave >= 30000L) {
                record()
            }
            screen.seek.postDelayed(this, 400L)
        }
    }

    init {
        view.useController = false
        view.player = player
        screen.fullscreen.attach(view)
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.addListener(this)
        screen.play.setOnClickListener {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
        screen.pause.setOnClickListener { player.pause() }
        screen.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }

            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser || player.duration <= 0) return
                val target = player.duration * progress / bar.max
                renderTime(target, player.duration)
                if (!dragging) player.seekTo(target)
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                if (player.duration > 0) player.seekTo(player.duration * bar.progress / bar.max)
            }
        })
        when {
            source == null -> {
                val item = MediaItem.Builder()
                    .setUri(Uri.parse(video.value))
                    .setMimeType(MimeTypes.VIDEO_MP4)
                    .build()
                player.setMediaItem(item, startMs)
            }
            source.audioUrl != null -> {
                val factory = ProgressiveMediaSource.Factory(DefaultHttpDataSource.Factory())
                val image = factory.createMediaSource(MediaItem.fromUri(source.url))
                val audio = factory.createMediaSource(MediaItem.fromUri(source.audioUrl))
                player.setMediaSource(MergingMediaSource(true, true, image, audio), startMs)
            }
            else -> {
                val media = MediaItem.Builder().setUri(source.url)
                source.manifestType?.let {
                    media.setMimeType(it)
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setMaxVideoSize(Int.MAX_VALUE, StreamSelector.TARGET_HEIGHT)
                        .build()
                }
                player.setMediaItem(media.build(), startMs)
            }
        }
        player.playWhenReady = resumePlayback
        player.prepare()
        screen.seek.post(ticker)
    }

    private fun record() {
        if (!started) return
        lastSave = android.os.SystemClock.elapsedRealtime()
        val position = if (player.playbackState == Player.STATE_ENDED) 0L else positionMs
        if (savedPosition == position) return
        savedPosition = position
        saveProgress(position)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) started = true
        record()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        view.keepScreenOn = player.isPlaying
        if (player.playerError != null) return
        val playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        screen.buttons(player.playbackState != Player.STATE_IDLE && !playing, playing)
        screen.message(when (player.playbackState) {
            Player.STATE_BUFFERING -> "Buforowanie…"
            Player.STATE_ENDED -> "Koniec filmu. Możesz odtworzyć go ponownie."
            Player.STATE_READY -> if (player.isPlaying) "Odtwarzanie" else "Gotowy do odtwarzania"
            else -> "Ładowanie filmu…"
        })
        if (!dragging) updateProgress()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_ENDED) return
        screen.root.post {
            if (view.player === player && player.playbackState == Player.STATE_ENDED) {
                onFinished()
            }
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (code == 403 && refreshSource != null) {
            screen.message("Odświeżam źródło filmu…")
            val resume = player.playWhenReady
            screen.root.post { if (view.player != null) refreshSource.invoke(resume) }
            return
        }
        val message = when {
            code == 403 || code == 401 -> "Serwer odmawia dostępu do filmu."
            code == 404 || code == 410 -> "Film jest niedostępny (HTTP $code)."
            code != null -> "Serwer zwrócił błąd HTTP $code."
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Nie udało się połączyć. Sprawdź internet i adres filmu."
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                "Telefon nie obsługuje tego formatu filmu."
            video.source == Source.LOCAL -> "Nie mogę odczytać pliku. Wybierz inny MP4 z telefonu."
            source != null -> "Nie udało się odtworzyć strumienia YouTube."
            else -> "Nie można odtworzyć filmu. Sprawdź, czy link prowadzi bezpośrednio do MP4."
        }
        screen.message(message, true)
        screen.fullscreen.exit()
    }

    private fun updateProgress() {
        val duration = player.duration
        val pos = positionMs
        screen.seek.isEnabled = duration > 0 && player.isCurrentMediaItemSeekable
        screen.seek.progress = if (duration > 0) (pos * screen.seek.max / duration).toInt() else 0
        renderTime(pos, duration)
    }

    private fun renderTime(position: Long, duration: Long) {
        val end = if (duration > 0) formatTime(duration) else "--:--"
        screen.showTime(formatTime(position), end)
    }

    private fun formatTime(ms: Long): String {
        val seconds = ms / 1000
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
    }

    fun release() {
        record()
        screen.seek.removeCallbacks(ticker)
        screen.seek.setOnSeekBarChangeListener(null)
        screen.play.setOnClickListener(null)
        screen.pause.setOnClickListener(null)
        player.removeListener(this)
        view.player = null
        screen.fullscreen.detach()
        player.release()
    }
}
