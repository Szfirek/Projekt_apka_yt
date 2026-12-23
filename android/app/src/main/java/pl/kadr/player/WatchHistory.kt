package pl.kadr.player

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal data class WatchEntry(
    val videoId: String,
    val title: String,
    val positionMs: Long,
    val watchedAtMs: Long
) {
    companion object {
        fun encode(items: List<WatchEntry>): String {
            val array = JSONArray()

            for (item in items) {
                array.put(
                    JSONObject()
                        .put("videoId", item.videoId)
                        .put("title", item.title)
                        .put("positionMs", item.positionMs)
                        .put("watchedAtMs", item.watchedAtMs)
                )
            }

            return JSONObject()
                .put("items", array)
                .toString()
        }

        fun decode(json: String): List<WatchEntry> {
            val array = JSONObject(json).getJSONArray("items")

            return List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val videoId = item.getString("videoId")

                require(
                    videoId.matches(
                        Regex("[a-zA-Z0-9_-]{11}")
                    )
                )

                WatchEntry(
                    videoId,
                    item.getString("title"),
                    item.getLong("positionMs").coerceAtLeast(0),
                    item.getLong("watchedAtMs")
                )
            }
        }

        fun merge(
            first: List<WatchEntry>,
            second: List<WatchEntry>
        ) = (first + second)
            .sortedByDescending { it.watchedAtMs }
            .distinctBy { it.videoId }
            .take(50)
    }
}

internal data class HistoryState(
    val entries: List<WatchEntry>,
    val message: String,
    val clearing: Boolean = false
)

internal class WatchHistory(
    context: Context,
    private val backend: Backend,
    settings: ServerSettings
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate
    )

    private val sync = Channel<Unit>(Channel.CONFLATED)

    private val enabled = settings.token.isNotEmpty()

    private val prefs = context.getSharedPreferences(
        settings.historyName,
        Context.MODE_PRIVATE
    )

    private fun load(key: String) = runCatching {
        WatchEntry.decode(
            prefs.getString(key, null).orEmpty()
        )
    }.getOrDefault(emptyList())

    private var pending = load("pending")

    val state = MutableStateFlow(
        HistoryState(load("entries"), "")
    )

    private var generation = 0L

    init {
        if (!enabled) {
            state.value = state.value.copy(
                message = "Historia lokalna."
            )
        }

        scope.launch {
            for (request in sync) {
                val deleting = state.value.clearing

                try {
                    if (deleting) {
                        if (enabled) {
                            backend.clearHistory()
                        }

                        generation++

                        pending = emptyList()

                        update(
                            emptyList(),
                            "Historia wyczyszczona."
                        )

                    } else if (enabled) {
                        val batch = pending
                        val remote = backend.history(batch)

                        if (state.value.clearing) continue

                        pending = pending.filterNot {
                            it in batch
                        }

                        update(
                            WatchEntry.merge(pending, remote),
                            "Zsynchronizowano z serwerem."
                        )
                    }

                } catch (error: CancellationException) {
                    throw error

                } catch (error: Exception) {
                    if (!deleting && state.value.clearing) {
                        continue
                    }

                    val message = when {
                        error is ApiError ->
                            error.message.orEmpty()

                        deleting ->
                            "Serwer nie potwierdził usunięcia. Spróbuj ponownie."

                        else ->
                            "Historia jest na telefonie. Spróbuję ponownie później."
                    }

                    state.value = state.value.copy(
                        message = message,
                        clearing = false
                    )
                }
            }
        }
    }

    fun clear() {
        if (state.value.clearing) return

        state.value = state.value.copy(
            message = "Czyszczenie historii…",
            clearing = true
        )

        sync.trySend(Unit)
    }

    fun recorder(video: Video): (Long) -> Unit {
        val session = generation

        return { position ->
            if (
                session == generation &&
                !state.value.clearing
            ) {
                record(video, position)
            }
        }
    }

    private fun update(
        entries: List<WatchEntry>,
        message: String
    ) {
        prefs.edit()
            .putString(
                "entries",
                WatchEntry.encode(entries)
            )
            .putString(
                "pending",
                WatchEntry.encode(pending)
            )
            .apply()

        state.value = HistoryState(entries, message)
    }

    private fun record(
        video: Video,
        position: Long
    ) {
        if (video.source != Source.YOUTUBE) return

        val entry = WatchEntry(
            video.value,
            video.title,
            position.coerceAtLeast(0),
            System.currentTimeMillis()
        )

        val changes = listOf(entry)

        if (enabled) {
            pending = WatchEntry.merge(
                changes,
                pending
            )
        }

        update(
            WatchEntry.merge(
                changes,
                state.value.entries
            ),
            if (enabled) {
                "Synchronizuję historię…"
            } else {
                "Historia lokalna."
            }
        )

        refresh()
    }

    fun refresh() {
        if (enabled) sync.trySend(Unit)
    }

    fun close() {
        scope.cancel()
    }
}