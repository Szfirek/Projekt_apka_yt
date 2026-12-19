package pl.kadr.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.VideoStream

class StreamSelectorTest {
    private fun video(height: Int, silent: Boolean = false, https: Boolean = true): VideoStream {
        val scheme = if (https) "https" else "http"
        return VideoStream.Builder().setId(height.toString())
            .setContent("$scheme://example.org/$height", true)
            .setMediaFormat(MediaFormat.MPEG_4)
            .setIsVideoOnly(silent)
            .setResolution("${height}p")
            .build()
    }

    private fun audio(type: AudioTrackType, bitrate: Int) = AudioStream.Builder()
        .setId(bitrate.toString())
        .setContent("https://example.org/a$bitrate", true)
        .setMediaFormat(MediaFormat.M4A)
        .setAudioTrackType(type)
        .setAverageBitrate(bitrate)
        .build()

    private val sound = audio(AudioTrackType.ORIGINAL, 128)

    @Test
    fun combinesVideoOnlyWithOriginalAudioUpTo720p() {
        val source = StreamSelector.choose(listOf(video(360)),
            listOf(video(1080, true), video(720, true)),
            listOf(audio(AudioTrackType.DUBBED, 192), sound))
        assertEquals(PlaybackSource("https://example.org/720", 720, sound.content), source)
    }

    @Test
    fun combinedWinsTiesAndWorksWithoutAudioList() {
        for (tracks in listOf(listOf(sound), emptyList())) {
            val source = StreamSelector.choose(listOf(video(720), video(360)),
                listOf(video(720, true)), tracks)
            assertEquals(PlaybackSource("https://example.org/720", 720), source)
        }
    }

    @Test
    fun doesNotOfferSilentVideoOrPlainHttp() {
        assertNull(StreamSelector.choose(emptyList(), listOf(video(720, true)), emptyList()))
        assertNull(StreamSelector.choose(listOf(video(720, https = false)), emptyList(), listOf(sound)))
        assertNull(StreamSelector.choose(emptyList(), emptyList(), listOf(sound)))
        assertEquals(360, StreamSelector.choose(
            listOf(video(360)), listOf(video(720, true)), emptyList())?.height)
    }

    @Test
    fun takesNearestQualityIfOnlyHigherResolutionsExist() {
        assertEquals(1080, StreamSelector.choose(listOf(video(2160), video(1080)),
            emptyList(), emptyList())?.height)
    }

    @Test
    fun playsManifestWhenDirectSourceIsMissing() {
        val hls = "https://example.org/index.m3u8"
        val dash = "https://example.org/index.mpd"
        assertEquals(hls, StreamSelector.choose(emptyList(), emptyList(), emptyList(), hls)?.url)
        assertEquals(dash, StreamSelector.choose(emptyList(), emptyList(), emptyList(),
            "http://example.org/index.m3u8", dash)?.url)
    }
}
