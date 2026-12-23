package pl.kadr.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.ExoPlayer

@UnstableApi
internal fun prepareSource(player: ExoPlayer, video: Video, source: PlaybackSource?, startMs: Long) {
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
    player.prepare()
}

internal fun playbackError(video: Video, error: PlaybackException, code: Int?): String {
    return when {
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
        video.source == Source.YOUTUBE -> "Nie udało się odtworzyć strumienia YouTube."
        else -> "Nie można odtworzyć filmu. Sprawdź, czy link prowadzi bezpośrednio do MP4."
    }
}
