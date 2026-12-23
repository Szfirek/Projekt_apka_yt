package pl.kadr.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal class MediaControls(private val service: PlaybackService) {
    private val session = MediaSession(service, "Kadr")
    private val manager = service.getSystemService(NotificationManager::class.java)!!
    private val open = PendingIntent.getActivity(service, 0,
        Intent(service, PlayerActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        ), PendingIntent.FLAG_IMMUTABLE)
    private var last: List<Any?>? = null

    init {
        manager.createNotificationChannel(NotificationChannel(
            "playback", "Odtwarzanie", NotificationManager.IMPORTANCE_LOW
        ))
        session.setSessionActivity(open)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = service.play()
            override fun onPause() = service.pause()
            override fun onStop() = service.clear()
            override fun onSkipToNext() {
                if (service.canSkip) service.skip()
            }
            override fun onSeekTo(pos: Long) {
                val player = service.player
                if (player.isCurrentMediaItemSeekable) player.seekTo(pos.coerceAtLeast(0))
            }
        })
    }

    private fun command(name: String) = PendingIntent.getService(service, 0,
        Intent(service, PlaybackService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    private fun action(icon: Int, label: String, name: String) =
        Notification.Action.Builder(Icon.createWithResource(service, icon), label, command(name)).build()

    fun notification(): Notification {
        val video = service.screen.value.video
        val builder = Notification.Builder(service, "playback")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(video?.title ?: "Kadr")
            .setContentText(video?.details?.author ?: "Kadr")
            .setContentIntent(open)
            .setDeleteIntent(command("stop"))
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(service.isRequested())
        if (service.isRequested()) builder.addAction(action(android.R.drawable.ic_media_pause, "Pauza", "pause"))
        else builder.addAction(action(android.R.drawable.ic_media_play, "Odtwórz", "play"))
        if (service.canSkip) builder.addAction(action(android.R.drawable.ic_media_next, "Następny", "next"))
        builder.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, "Zatrzymaj", "stop"))
        val style = Notification.MediaStyle().setMediaSession(session.sessionToken)
        if (service.canSkip) style.setShowActionsInCompactView(0, 1) else style.setShowActionsInCompactView(0)
        return builder.setStyle(style).build()
    }

    fun activate() {
        session.isActive = true
        update()
    }

    fun update() {
        val screen = service.screen.value
        val video = screen.video ?: return
        val player = service.player
        val requested = service.isRequested()
        val state = when {
            !requested -> PlaybackState.STATE_PAUSED
            screen.loading || player.playbackState == Player.STATE_BUFFERING -> PlaybackState.STATE_BUFFERING
            player.isPlaying -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        var actions = PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP
        if (service.canSkip) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (player.isCurrentMediaItemSeekable) actions = actions or PlaybackState.ACTION_SEEK_TO
        val speed = if (player.isPlaying) player.playbackParameters.speed else 0f
        session.setPlaybackState(PlaybackState.Builder()
            .setState(state, service.position, speed)
            .setBufferedPosition(player.bufferedPosition)
            .setActions(actions).build())
        val key = listOf(video, player.duration, requested, service.canSkip)
        if (key == last) return
        last = key
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, video.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, video.details?.author ?: "Kadr")
        if (player.duration > 0) metadata.putLong(MediaMetadata.METADATA_KEY_DURATION, player.duration)
        session.setMetadata(metadata.build())
        updateMediaSessionNotification()
    }

    @android.annotation.SuppressLint("NotificationPermission")
    private fun updateMediaSessionNotification() {
        manager.notify(61, notification())
    }

    fun deactivate() {
        last = null
        session.isActive = false
        session.setPlaybackState(null)
    }

    fun release() = session.release()
}
