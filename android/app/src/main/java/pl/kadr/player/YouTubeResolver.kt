package pl.kadr.player

import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.*
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal object YouTubeResolver {

    fun resolve(videoId: String): PlaybackSource {
        val url = "https://www.youtube.com/watch?v=$videoId"
        val info = StreamInfo.getInfo(ServiceList.YouTube, url)
        if (info.id != videoId || info.streamType != StreamType.VIDEO_STREAM) {
            throw ContentNotSupportedException("Nieobsługiwany rodzaj materiału.")
        }
        return StreamSelector.choose(
            info.videoStreams, info.videoOnlyStreams, info.audioStreams,
            info.hlsUrl, info.dashMpdUrl
        ) ?: throw NoPlaybackSource()
    }

    private class NoPlaybackSource : Exception()

    fun errorMessage(error: Throwable): String {
        return when (error) {
            is NoPlaybackSource ->
                "Brak zgodnego obrazu z dźwiękiem."

            is PrivateContentException ->
                "Film jest prywatny."

            is AgeRestrictedContentException ->
                "Film posiada ograniczenie wiekowe."

            is GeographicRestrictionException ->
                "Film jest niedostępny w Twoim kraju."

            is PaidContentException ->
                "Film wymaga płatnego dostępu."

            is SignInConfirmNotBotException ->
                "YouTube wymaga weryfikacji użytkownika."

            is ReCaptchaException ->
                "Zbyt wiele zapytań. Spróbuj później."

            is ContentNotSupportedException ->
                "Ten rodzaj materiału nie jest obsługiwany."

            is ContentNotAvailableException ->
                "Film jest niedostępny lub został usunięty."

            is SocketTimeoutException ->
                "Przekroczono czas oczekiwania."

            is UnknownHostException ->
                "Sprawdź połączenie z internetem."

            is IOException ->
                "Błąd połączenia z YouTube."

            is ExtractionException ->
                "Nie udało się odczytać informacji o filmie."

            else ->
                "Wystąpił nieoczekiwany błąd."
        }
    }
}
