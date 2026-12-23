package pl.kadr.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class ShareInboxTest {
    private val a = Video("Film A", Source.YOUTUBE, "Ab_12-cDe34")
    private val b = Video("Film B", Source.YOUTUBE, "t-ttQuXhhZU")
    private val first = "https://youtu.be/${a.value}?si=example"
    private val second = "https://www.youtube.com/watch?v=${b.value}&t=20"
    private var saved = ""
    private var pending = "[]"

    private fun inbox(resolve: suspend (String) -> Video) = ShareInbox(
        "profile", QueueItems(saved), pending,
        { videos, links -> saved = videos; pending = links }, resolve
    )

    @Test fun extractsOnlyTheUrlFromShareText() {
        assertEquals(first, SharedVideo.extract(first))
        assertEquals(second, SharedVideo.extract("Obejrzyj Film B\n$second"))
        assertEquals(first, SharedVideo.extract("Zobacz ($first)."))
        val mobile = "https://m.youtube.com/watch?v=${a.value}"
        assertEquals(mobile, SharedVideo.extract(" Film A $mobile "))
    }

    @Test fun rejectsAmbiguousAndUnrelatedShares() {
        for (text in listOf(
            null, "", "Tylko tekst", "$first\n$second",
            "https://youtu.be.example.org/${a.value}",
            "https://youtube.com@evil.example/watch?v=${a.value}",
            "https://example.org/film.mp4", "file:///test.mp4",
            "x$first", "a".repeat(9000) + " $first"
        )) assertNull(SharedVideo.extract(text))
    }

    @Test fun preservesOrderAfterRestartAndWaitsForPlay() = runBlocking {
        val before = inbox { error("Nie wywołuj sieci przy zapisie") }
        assertTrue(before.accept(first))
        assertFalse(before.accept(first))
        assertTrue(before.accept(second))
        val after = inbox { if (it == first) a else b }
        after.process()
        assertFalse(after.data.playing)
        assertEquals(listOf(a, b), QueueItems(saved).items)
        assertEquals("[]", pending)
        after.data.move(1, -1)
        assertEquals(b, after.data.start())
        assertEquals(a, after.data.next())
    }

    @Test fun differentLinkToSameIdIsNotAddedAgain() = runBlocking {
        val store = inbox { a }
        store.accept(first)
        store.accept("https://www.youtube.com/watch?v=${a.value}")
        store.process()
        assertEquals(listOf(a), store.data.items)
        assertTrue(store.state.value.message.contains("już"))
    }

    @Test fun manualEditsAreNotOverwrittenByDelayedResponse() = runBlocking {
        val answer = CompletableDeferred<Video>()
        val entered = CompletableDeferred<Unit>()
        var calls = 0
        val store = inbox {
            calls++
            entered.complete(Unit)
            answer.await()
        }
        store.accept(second)
        val background = launch { store.process() }
        entered.await()
        val foreground = launch { store.process() }
        store.data.add(a)
        store.data.start()
        store.save()
        answer.complete(b)
        background.join()
        foreground.join()
        assertEquals(1, calls)
        assertTrue(store.data.playing)
        assertEquals(listOf(a, b), QueueItems(saved).items)
    }

    @Test fun interruptedRequestIsRetriedLater() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val store = inbox {
            entered.complete(Unit)
            CompletableDeferred<Video>().await()
        }
        store.accept(first)
        val job = launch { store.process() }
        entered.await()
        job.cancelAndJoin()
        val restored = inbox { a }
        restored.process()
        assertEquals(listOf(a), restored.data.items)
    }

    @Test fun outageKeepsLinksForRetry() = runBlocking {
        var offline = true
        val store = inbox {
            if (offline) throw IOException()
            if (it == first) a else b
        }
        store.accept(first)
        store.accept(second)
        store.process()
        assertTrue(store.state.value.failed)
        assertEquals(2, store.state.value.count)
        assertTrue(store.data.items.isEmpty())
        offline = false
        store.process(retry = true)
        assertEquals(listOf(a, b), store.data.items)
        assertFalse(store.state.value.failed)
    }

    @Test fun rejectedPlaylistDoesNotBlockNextVideo() = runBlocking {
        val store = inbox {
            if (it.contains("playlist")) throw ApiError("Playlista", 400)
            b
        }
        store.accept("https://youtube.com/playlist?list=PL123")
        store.accept(second)
        store.process()
        assertEquals(listOf(b), store.data.items)
        assertEquals(0, store.state.value.count)
    }

    @Test fun canSkipAFailedShare() = runBlocking {
        val store = inbox {
            if (it == first) throw ApiError("Błąd serwera", 502)
            b
        }
        store.accept(first)
        store.accept(second)
        store.process()
        assertTrue(store.state.value.failed)
        store.skipFailed()
        store.process()
        assertEquals(listOf(b), store.data.items)
    }

    @Test fun switchingProfileDoesNotCommitAnOldResponse() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<Video>()
        val store = inbox { entered.complete(Unit); reply.await() }
        store.accept(first)
        val processing = launch { store.process() }
        entered.await()
        store.close()
        reply.complete(a)
        processing.join()
        assertTrue(store.data.items.isEmpty())
        assertTrue(pending.contains(a.value))
    }
}
