package pl.kadr.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkParserTest {

    private val id = "t-ttQuXhhZU"

    @Test
    fun readsStandardAndMobileLinks() {
        accepts(
            "youtube.com/watch?v=$id",
            "https://www.youtube.com/watch?v=$id",
            "http://m.youtube.com/watch/?t=30&v=$id#t=45",
            "  HTTPS://WWW.YOUTUBE.COM/watch?v=$id  "
        )
    }

    @Test
    fun readsShortLinksWithoutSharingParameters() {
        accepts(
            "youtu.be/$id",
            "https://youtu.be/$id?si=abc",
            "https://youtu.be/$id/?t=90#fragment"
        )
    }

    @Test
    fun acceptsAllAllowedCharactersAndPreservesCase() {
        assertEquals(
            "aB_12-zX890",
            YouTubeLinkParser.extractVideoId("youtu.be/aB_12-zX890")
        )
    }

    @Test
    fun selectsOneVideoEvenWhenPlaylistIsPresent() {
        accepts(
            "youtube.com/watch?v=$id&list=PLabc",
            "https://www.youtube.com/watch?list=PLabc&index=3&v=$id",
            "https://youtu.be/$id?list=PLabc"
        )
    }

    @Test
    fun rejectsStandalonePlaylists() {
        rejects(
            "youtube.com/playlist?list=123",
            "https://www.youtube.com/playlist?list=PLabc",
            "https://m.youtube.com/watch?list=PLabc"
        )
    }

    @Test
    fun rejectsMissingOrRepeatedVideoParameters() {
        rejects(
            "youtube.com/watch",
            "youtube.com/watch?v=",
            "youtube.com/watch?v=$id&v=$id",
            "youtube.com/watch?v=&v=$id",
            "youtube.com/watch?v=$id&v",
            "youtube.com/watch#v=$id"
        )
    }

    @Test
    fun requiresExactlyElevenValidCharacters() {
        rejects(
            "youtu.be/abc",
            "youtube.com/watch?v=abcdefghij",
            "youtube.com/watch?v=abcdefghijkl",
            "youtu.be/abcdefghij!",
            "youtube.com/watch?v=abcdefghiją",
            "youtu.be/$id/extra"
        )
    }

    @Test
    fun rejectsForeignHostsCredentialsPortsAndUnsupportedSchemes() {
        rejects(
            "https://youtube.com.example.org/watch?v=$id",
            "https://example.org/watch?v=$id",
            "https://youtube.com@evil.example/watch?v=$id",
            "https://user@youtu.be/$id",
            "https://youtu.be:443/$id",
            "ftp://youtu.be/$id"
        )
    }

    @Test
    fun rejectsMalformedInputAndOtherPaths() {
        rejects(
            "",
            "  ",
            id,
            "to nie jest link",
            "https://[bad",
            "https://youtu.be/$id?si=%2",
            "youtu.be/$id?si=a b",
            "youtu.be/$id?si=a\nb",
            "youtube.com/channel/$id",
            "youtube.com/?v=$id"
        )
    }

    @Test
    fun decodesIndividualQueryFieldsOnlyOnce() {
        accepts(
            "youtube.com/watch?v=t%2DttQuXhhZU"
        )

        rejects(
            "youtube.com/watch?other=one%26v%3D$id",
            "youtube.com/watch?v=$id&%76=$id",
            "youtube.com/watch?v=t%252DttQuXhhZU"
        )
    }

    private fun accepts(vararg links: String) {
        for (link in links) {
            assertEquals(
                link,
                id,
                YouTubeLinkParser.extractVideoId(link)
            )
        }
    }

    private fun rejects(vararg links: String) {
        for (link in links) {
            assertNull(
                link,
                YouTubeLinkParser.extractVideoId(link)
            )
        }
    }
}