package pl.kadr.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.io.IOException

internal data class ImportState(
    val count: Int,
    val message: String = "",
    val failed: Boolean = false
)

internal class ShareInbox(
    val profile: String,
    val data: QueueItems,
    saved: String,
    private val persist: (String, String) -> Unit,
    private val resolve: suspend (String) -> Video
) {
    private val lock = Mutex()
    private val pending = ArrayDeque<String>()
    private var closed = false

    init {
        val array = runCatching { JSONArray(saved) }.getOrNull()
        if (array != null) {
            for (i in 0 until array.length()) {
                SharedVideo.extract(array.optString(i))?.let { pending.addLast(it) }
            }
        }
    }

    val state = MutableStateFlow(ImportState(pending.size))

    fun accept(link: String): Boolean {
        if (closed || link in pending) return false
        pending.addLast(link)
        save()
        state.value = ImportState(pending.size)
        return true
    }

    fun save() {
        val array = JSONArray()
        for (link in pending) array.put(link)
        persist(data.encode(), array.toString())
    }

    fun close() {
        closed = true
    }

    fun skipFailed() {
        if (!state.value.failed || pending.isEmpty()) return
        pending.removeFirst()
        save()
        state.value = ImportState(pending.size)
    }

    suspend fun process(retry: Boolean = false) = lock.withLock {
        if (closed || (state.value.failed && !retry)) return@withLock
        while (pending.isNotEmpty() && !closed) {
            state.value = ImportState(pending.size, "Sprawdzam udostępnione linki…")
            val result = try {
                val video = resolve(pending.first())
                if (closed) return@withLock
                when {
                    video.source != Source.YOUTUBE -> "Odrzucono link spoza YouTube."
                    data.add(video) -> ""
                    else -> "Ten film jest już w kolejce."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ApiError) {
                val message = error.message ?: "Nie udało się sprawdzić linku."
                if (error.status !in setOf(400, 403, 404, 422)) {
                    failed(message)
                    return@withLock
                }
                message
            } catch (_: IOException) {
                failed("Brak połączenia z serwerem Kadr.")
                return@withLock
            } catch (_: Exception) {
                failed("Nie udało się sprawdzić linku. Sprawdź ustawienia serwera.")
                return@withLock
            }
            if (closed) return@withLock
            pending.removeFirst()
            save()
            state.value = ImportState(pending.size, result)
        }
    }

    private fun failed(message: String) {
        state.value = ImportState(pending.size, message, true)
    }
}
