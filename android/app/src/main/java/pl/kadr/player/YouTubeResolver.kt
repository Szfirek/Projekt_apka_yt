package pl.kadr.player

import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.*
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal object YouTubeResolver {

    fun resolve(videoId: String): VideoDetails {

        val url =
            "https://www.youtube.com/watch?v=$videoId"

        val extractor =
            ServiceList.YouTube.getStreamExtractor(url)

        extractor.fetchPage()

        if (extractor.streamType != StreamType.VIDEO_STREAM) {
            throw ContentNotSupportedException(
                "Nieobsługiwany rodzaj materiału."
            )
        }

        val title = extractor.name.trim()

        if (title.isBlank()) {
            throw ParsingException(
                "Nie udało się pobrać tytułu."
            )
        }

        val author = optional {
            extractor.uploaderName
        }.orEmpty().ifBlank {
            "Nieznany autor"
        }

        val duration = optional {
            extractor.length
        }?.takeIf { it > 0 }

        val thumbnail = optional {
            extractor.thumbnails
                .filter { it.url.startsWith("https://") }
                .maxByOrNull { it.width }
                ?.url
        }

        return VideoDetails(
            id = videoId,
            title = title,
            author = author,
            durationSeconds = duration,
            thumbnailUrl = thumbnail
        )
    }

    private fun <T> optional(
        read: () -> T
    ): T? {
        return try {
            read()
        } catch (_: ParsingException) {
            null
        }
    }

    fun errorMessage(error: Throwable): String {
        return when (error) {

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