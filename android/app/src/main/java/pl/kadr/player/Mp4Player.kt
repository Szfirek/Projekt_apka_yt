package pl.kadr.player

import android.net.Uri
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.SeekBar
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import java.util.Locale

@UnstableApi
internal class Mp4Player(
    private val screen: PlayerScreen,
    private val video: Video,
    startMs: Long
) : Player.Listener {
    private val view = PlayerView(screen.frame.context)
    private val player = ExoPlayer.Builder(view.context).build()
    private var dragging = false
    val positionMs: Long get() = player.currentPosition.coerceAtLeast(0L)

    private val ticker = object : Runnable {
        override fun run() {
            if (!dragging && player.playerError == null) updateProgress()
            screen.seek.postDelayed(this, 400L)
        }
    }

    init {
        view.useController = false
        view.player = player
        screen.frame.addView(view, MATCH_PARENT, MATCH_PARENT)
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
                if (!dragging) player.seekTo(target) // Klawiatura i funkcje dostępności.
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                dragging = false
                if (player.duration > 0) player.seekTo(player.duration * bar.progress / bar.max)
            }
        })
        val item = MediaItem.Builder()
            .setUri(Uri.parse(video.value))
            .setMimeType(MimeTypes.VIDEO_MP4)
            .build()
        player.setMediaItem(item, startMs)
        player.prepare()
        screen.seek.post(ticker)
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

    override fun onPlayerError(error: PlaybackException) {
        val code = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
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
            else -> "Nie można odtworzyć filmu. Sprawdź, czy link prowadzi bezpośrednio do MP4."
        }
        screen.message(message, true)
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
        screen.time.text = "${formatTime(position)}  /  $end"
    }

    private fun formatTime(ms: Long): String {
        val seconds = ms / 1000
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60)
    }


    fun release() {
        screen.seek.removeCallbacks(ticker)
        screen.seek.setOnSeekBarChangeListener(null)
        screen.play.setOnClickListener(null)
        screen.pause.setOnClickListener(null)
        player.removeListener(this)
        view.player = null
        screen.frame.removeView(view)
        player.release()
    }
}
