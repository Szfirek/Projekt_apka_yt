package pl.kadr.player

import android.widget.SeekBar
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import java.util.Locale

@UnstableApi
internal class Mp4Player(
    private val screen: PlayerScreen,
    private val playback: PlaybackService
) : Player.Listener {
    private val view = PlayerView(screen.frame.context)
    private val player = playback.player
    private var dragging = false
    private val positionMs get() = player.currentPosition.coerceAtLeast(0L)

    private val ticker = object : Runnable {
        override fun run() {
            if (!dragging && player.playerError == null) updateProgress()
            screen.seek.postDelayed(this, 400L)
        }
    }

    init {
        view.useController = false
        view.player = player
        screen.fullscreen.attach(view)
        player.addListener(this)
        screen.play.setOnClickListener { playback.play() }
        screen.pause.setOnClickListener { playback.pause() }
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
        update()
        screen.seek.post(ticker)
    }

    override fun onEvents(player: Player, events: Player.Events) = update()

    private fun update() {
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
        screen.seek.removeCallbacks(ticker)
        screen.seek.setOnSeekBarChangeListener(null)
        screen.play.setOnClickListener(null)
        screen.pause.setOnClickListener(null)
        player.removeListener(this)
        view.player = null
        screen.fullscreen.detach()
    }
}
