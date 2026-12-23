package pl.kadr.player

import java.net.URI

internal object SharedVideo {
    private val hosts = setOf("youtu.be", "youtube.com", "www.youtube.com", "m.youtube.com")
    private val links = Regex("""(?i)https?://[^\s<>"«»]+""")

    fun extract(text: CharSequence?): String? {
        if (text == null || text.length !in 1..8192) return null
        val match = links.findAll(text).singleOrNull() ?: return null
        val start = match.range.first
        if (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] !in "(<[\"«") {
            return null
        }
        val link = match.value.trimEnd('.', ',', ';', '!', ')', ']', '}', '’', '”')
        if (link.length > 2048) return null
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        if (uri.rawAuthority?.lowercase() !in hosts) return null
        return link
    }
}
