package pl.kadr.player

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCatalogTest {
    @Test
    fun readsBackendCatalogInOrder() {
        val stream = requireNotNull(javaClass.getResourceAsStream("/videos.json"))
        val catalog = VideoCatalog.parse(stream.bufferedReader().use { it.readText() })
        assertTrue(catalog.errors.isEmpty())
        assertEquals(
            listOf(
                Video("Próba", Source.YOUTUBE, "t-ttQuXhhZU"),
                Video("Mój film", Source.MP4, "https://example.org/M%C3%B3j%20film.mp4")
            ),
            catalog.videos
        )
    }

    @Test
    fun keepsValidFilmsWhenSomeEntriesAreInvalid() {
        val catalog = VideoCatalog.parse(
            """{"videos":[
                {"type":"youtube","title":"A","videoId":"short"},
                {"type":"mp4","title":"B","url":"http://example.org/test.mp4"},
                {"type":"mp4","title":"C","url":"https://example.org/ok.mp4"},
                {"type":"youtube","title":"","videoId":"t-ttQuXhhZU"}
            ]}"""
        )
        assertEquals(listOf(Video("C", Source.MP4, "https://example.org/ok.mp4")), catalog.videos)
        assertEquals(3, catalog.errors.size)
    }

    @Test
    fun rejectsEmptyOrOldSingleObjectFormat() {
        assertThrows(IllegalArgumentException::class.java) {
            VideoCatalog.parse("""{"videos":[]}""")
        }
        assertThrows(JSONException::class.java) {
            VideoCatalog.parse("""{"source_type":"youtube","video_id":"t-ttQuXhhZU"}""")
        }
    }
}
