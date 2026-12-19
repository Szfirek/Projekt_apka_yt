package pl.kadr.player

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

internal object YouTubeLinkParser {
    private val videoId = Regex("[A-Za-z0-9_-]{11}")

    fun extractVideoId(input: String): String? {
        val text = input.trim()

        if (text.isEmpty() || text.any {
                it.isWhitespace() || it.isISOControl()
            }) return null

        val url = if (
            text.startsWith("https://", ignoreCase = true) ||
            text.startsWith("http://", ignoreCase = true)
        ) text else "https://$text"

        val uri = try {
            URI(url)
        } catch (_: URISyntaxException) {
            return null
        }

        val path = uri.rawPath.orEmpty().removeSuffix("/")

        val id = when (uri.rawAuthority?.lowercase()) {
            "youtu.be" -> path.removePrefix("/")

            "youtube.com", "www.youtube.com", "m.youtube.com" -> {
                if (path != "/watch") return null
                watchId(uri.rawQuery)
            }

            else -> return null
        }

        return id?.takeIf(videoId::matches)
    }

    private fun watchId(query: String?): String? {
        val parameter = query.orEmpty().splitToSequence('&')
            .filter {
                URLDecoder.decode(
                    it.substringBefore('='),
                    "UTF-8"
                ) == "v"
            }
            .singleOrNull() ?: return null

        return URLDecoder.decode(
            parameter.substringAfter('=', ""),
            "UTF-8"
        )
    }
}