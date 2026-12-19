package pl.kadr.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ServerTest {
    @Test
    fun permitsLocalHttpOnlyForDebug() {
        val local = "http://127.0.0.1:8000"
        assertEquals("$local/", ServerSettings.parse(local, "", true).address)
        assertThrows(IllegalArgumentException::class.java) {
            ServerSettings.parse(local, "", false)
        }
        listOf("http://server.test", "https://user@server.test", "https://server.test/?k=secret",
            "http://127.0.0.1.fake.test").forEach {
            assertThrows(IllegalArgumentException::class.java) { ServerSettings.parse(it, "", true) }
        }
        val url = ServerSettings.parse("https://server.test/api", "x".repeat(32), false)
        assertEquals("https://server.test/api/", url.address)
    }

    @Test
    fun keepsHistorySeparateForEachServerAndToken() {
        val token = "x".repeat(32)
        fun profile(address: String, key: String) =
            ServerSettings.parse(address, key, false).historyName
        val initial = profile("https://server.test", token)
        assertEquals(initial, profile("https://server.test/", token))
        assertNotEquals(initial, profile("https://other.test/", token))
        assertNotEquals(initial, profile("https://server.test", "y".repeat(32)))
        assertNotEquals(initial, profile("https://server.test", ""))
    }

    @Test
    fun readsMetadataFromPython() {
        val video = VideoCatalog.parse("""{"videos":[{"type":"youtube","title":"Próba",
            "videoId":"t-ttQuXhhZU","durationSeconds":125,"author":"Kanał",
            "thumbnailUrl":"https://i.ytimg.com/vi/test/mqdefault.jpg"}]}""").videos.single()
        assertEquals(VideoDetails("t-ttQuXhhZU", "Próba", "Kanał", 125,
            "https://i.ytimg.com/vi/test/mqdefault.jpg"), video.details)
    }

    @Test
    fun newestHistorySurvivesOlderServerResponsesAndRewinds() {
        val original = WatchEntry("t-ttQuXhhZU", "Film", 10000, 50)
        val rewind = original.copy(positionMs = 1000, watchedAtMs = 55)
        val other = original.copy(videoId = "Ab_12-cDe34", watchedAtMs = 51)
        val merged = WatchEntry.merge(listOf(rewind), listOf(original, other))
        assertEquals(listOf(rewind, other), merged)
        assertEquals(merged, WatchEntry.decode(WatchEntry.encode(merged)))
    }
}
