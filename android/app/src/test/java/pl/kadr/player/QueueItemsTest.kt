package pl.kadr.player

import org.junit.Assert.*
import org.junit.Test

class QueueItemsTest {
    private val a = Video("Film A", Source.YOUTUBE, "Ab_12-cDe34")
    private val b = Video("Film B", Source.YOUTUBE, "t-ttQuXhhZU",
        VideoDetails("t-ttQuXhhZU","Film B", "Kanał",67L,"https://i.ytimg.com/vi/test/mqdefault.jpg"))
    private val c = Video("Klip", Source.MP4, "https://example.org/klip.mp4")

    @Test fun orderPersistsAndStartsOnlyOnCommand() {
        val q = QueueItems("")
        assertTrue(q.add(a))
        assertTrue(q.add(b))
        q.move(1,-1)
        val restored = QueueItems(q.encode())
        assertFalse(restored.playing)
        assertEquals(listOf(b,a), restored.items)
        assertEquals(b, restored.start())
        assertEquals(a, restored.next())
        assertTrue(restored.playing)
        assertNull(restored.next())
        assertFalse(restored.playing)
        assertTrue(restored.items.isEmpty())
        assertNull(restored.next())
        assertEquals("", restored.encode())
    }

    @Test fun addDuringPlaybackAndEditWaitingList() {
        val q = QueueItems("")
        q.add(a)
        q.start()
        q.add(b)
        q.add(c)
        q.move(0,1)
        q.move(1,-1)
        q.remove(0)
        assertEquals(listOf(a,b,c),q.items)
        q.move(1,1)
        assertEquals(listOf(a,c,b),q.items)
        q.remove(2)
        assertEquals(c,q.next())
        assertEquals(listOf(c),QueueItems(q.encode()).items)
    }

    @Test fun invalidInputAndDuplicate() {
        val q = QueueItems("corrupt")
        assertNull(q.start())
        assertTrue(q.add(a))
        assertFalse(q.add(a.copy(title="inny")))
        assertFalse(q.add(Video("local",Source.LOCAL,"content://file")))
        q.move(0,-1)
        q.remove(8)
        assertEquals(listOf(a),q.items)
    }

    @Test fun stopDoesNotConsumeAndHistoryDoesNotAdvance() {
        val q = QueueItems("")
        q.add(a)
        q.add(b)
        q.start()
        q.stop()
        assertNull(q.next())
        assertEquals(listOf(a,b),q.items)
        q.remove(0)
        assertEquals(b,q.start())
    }

    @Test fun nullFieldsAreSafe() {
        val partial = a.copy(details=VideoDetails(a.value,a.title,"Autor",null,null))
        val q = QueueItems("")
        q.add(partial)
        assertEquals(partial,QueueItems(q.encode()).start())
    }

    @Test fun delayedEndEventCannotSkipAnotherFilm() {
        val q = QueueItems("")
        q.add(a)
        q.add(b)
        q.start()
        val changes = mutableListOf<Video?>()
        q.advance(a) { changes.add(it) }
        q.advance(a) { changes.add(it) }
        assertEquals(listOf(b), changes)
        assertEquals(listOf(b), QueueItems(q.encode()).items)
        q.advance(b) { changes.add(it) }
        assertEquals(listOf(b, null), changes)
        assertFalse(q.playing)
    }

    @Test fun endOfStandaloneFilmDoesNotConsumeWaitingQueue() {
        val q = QueueItems("")
        q.add(a)
        q.advance(a) { fail("Kolejka nie jest uruchomiona") }
        assertEquals(listOf(a), q.items)
    }
}
