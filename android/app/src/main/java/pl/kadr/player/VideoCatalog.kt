package pl.kadr.player

import org.json.JSONObject
import java.net.URI

internal enum class Source { MP4, YOUTUBE, LOCAL }
internal data class Video(
    val title: String,
    val source: Source,
    val value: String,
    val details: VideoDetails? = null
)
internal data class Catalog(val videos: List<Video>, val errors: List<String>)

internal object VideoCatalog {
    private val youtubeId = Regex("[A-Za-z0-9_-]{11}")
    private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be")

    fun parse(text: String): Catalog {
        val items = JSONObject(text).getJSONArray("videos")
        require(items.length() > 0) { "Lista filmów jest pusta." }
        val videos = mutableListOf<Video>()
        val errors = mutableListOf<String>()
        for (i in 0 until items.length()) {
            try {
                videos += parseItem(items.optJSONObject(i))
            } catch (e: IllegalArgumentException) {
                errors += "Film nr ${i + 1} • ${e.message}"
            }
        }
        return Catalog(videos, errors)
    }

    private fun parseItem(item: JSONObject?): Video {
        requireNotNull(item) { "Nieprawidłowy wpis w JSON." }
        fun field(name: String) = (item.opt(name) as? String).orEmpty().trim()
        val title = field("title")
        require(title.isNotEmpty()) { "Brak tytułu." }
        return when (field("type")) {
            "mp4" -> {
                val url = field("url")
                val uri = runCatching { URI(url) }.getOrNull()
                require(uri != null && uri.scheme.equals("https", ignoreCase = true) &&
                    !uri.host.isNullOrBlank() && uri.host.lowercase() !in youtubeHosts &&
                    uri.userInfo == null && !uri.rawAuthority.endsWith(":") &&
                    (uri.port == -1 || uri.port in 1..65535) &&
                    uri.rawPath.orEmpty().endsWith(".mp4", ignoreCase = true)
                ) { "Niepoprawny adres HTTPS do pliku MP4." }
                Video(title, Source.MP4, url)
            }
            "youtube" -> {
                val id = field("videoId")
                require(youtubeId.matches(id)) { "Błędny identyfikator YouTube." }
                val author = item.optString("author", "").trim()
                val duration = item.optLong("durationSeconds").takeIf { it > 0 }
                val thumbnail = item.optString("thumbnailUrl").takeIf { url ->
                    val uri = runCatching { URI(url) }.getOrNull()
                    uri?.scheme == "https" && uri.host?.endsWith(".ytimg.com") == true
                }
                val details = if (author.isBlank() && duration == null && thumbnail == null) null
                    else VideoDetails(id, title, author, duration, thumbnail)
                Video(title, Source.YOUTUBE, id, details)
            }
            else -> throw IllegalArgumentException("Nieobsługiwane źródło filmu.")
        }
    }
}
