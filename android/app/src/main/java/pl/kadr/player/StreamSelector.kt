package pl.kadr.player

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.VideoStream

internal data class PlaybackSource(
    val url: String,
    val height: Int = 0,
    val audioUrl: String? = null,
    val manifestType: String? = null
)

internal object StreamSelector {
    const val TARGET_HEIGHT = 720

    private fun Stream.direct() = isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP &&
        content.toHttpUrlOrNull()?.isHttps == true

    private fun VideoStream.quality(): Int =
        height.takeIf { it > 0 } ?: getResolution().substringBefore('p').toIntOrNull() ?: 0

    fun choose(
        combined: List<VideoStream>,
        silent: List<VideoStream>,
        audio: List<AudioStream>,
        hls: String? = null,
        dash: String? = null
    ): PlaybackSource? {
        val sound = audio.asSequence()
            .filter { it.direct() && it.format in setOf(MediaFormat.M4A, MediaFormat.WEBMA, MediaFormat.OPUS) }
            .maxWithOrNull(compareBy<AudioStream>(
                { it.audioTrackType == AudioTrackType.ORIGINAL },
                { it.audioTrackType == null },
                { it.format == MediaFormat.M4A },
                { it.averageBitrate }
            ))

        val candidates = (combined + silent).filter {
            it.direct() && (!it.isVideoOnly() || sound != null) &&
                (it.format == MediaFormat.MPEG_4 || it.format == MediaFormat.WEBM)
        }
        val best = candidates.maxWithOrNull(compareBy<VideoStream>(
            { it.quality() in 1..TARGET_HEIGHT },
            { it.quality() > 0 },
            { if (it.quality() > TARGET_HEIGHT) -it.quality() else it.quality() },
            { !it.isVideoOnly() },
            { it.codec.orEmpty().startsWith("avc1") },
            { it.format == MediaFormat.MPEG_4 }
        ))
        return when {
            best != null -> PlaybackSource(
                best.content, best.quality(), if (best.isVideoOnly()) sound?.content else null
            )
            hls?.toHttpUrlOrNull()?.isHttps == true ->
                PlaybackSource(hls, manifestType = "application/x-mpegURL")
            dash?.toHttpUrlOrNull()?.isHttps == true ->
                PlaybackSource(dash, manifestType = "application/dash+xml")
            else -> null
        }
    }
}
