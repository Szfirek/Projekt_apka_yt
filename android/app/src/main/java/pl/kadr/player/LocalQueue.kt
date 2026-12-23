package pl.kadr.player

import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Collections

internal class QueueItems(saved: String) {
    private val rows = runCatching {
        if (saved.isBlank()) emptyList() else VideoCatalog.parse(saved).videos
    }.getOrDefault(emptyList()).toMutableList()

    val items: List<Video> get() = rows
    var playing = false
        private set

    fun add(video: Video): Boolean {
        if (video.source == Source.LOCAL || rows.any { it.value == video.value }) return false
        return rows.add(video)
    }

    fun start(): Video? {
        playing = rows.isNotEmpty()
        return rows.firstOrNull()
    }

    fun stop() {
        playing = false
    }

    fun move(index: Int, by: Int) {
        val first = if (playing) 1 else 0
        val allowed = first until rows.size
        if (index in allowed && index + by in allowed) {
            Collections.swap(rows, index, index + by)
        }
    }

    fun remove(index: Int) {
        if (index in rows.indices && !(playing && index == 0)) rows.removeAt(index)
    }

    fun advance(current: Video, onNext: (Video?) -> Unit) {
        if (playing && rows.firstOrNull()?.value == current.value) onNext(next())
    }

    fun next(): Video? {
        if (!playing) return null
        rows.removeAt(0)
        return start()
    }

    fun encode(): String {
        if (rows.isEmpty()) return ""
        val array = JSONArray()
        for (video in rows) {
            val item = JSONObject().put("title", video.title)
            if (video.source == Source.YOUTUBE) {
                item.put("type", "youtube")
                item.put("videoId", video.value)
                video.details?.let {
                    item.put("author", it.author)
                    item.put("durationSeconds", it.durationSeconds)
                    item.put("thumbnailUrl", it.thumbnailUrl)
                }
            } else {
                item.put("type", "mp4")
                item.put("url", video.value)
            }
            array.put(item)
        }
        return JSONObject().put("videos", array).toString()
    }
}

internal class LocalQueue(
    private val screen: PlayerScreen,
    private val inbox: ShareInbox,
    private val retryShares: () -> Unit,
    private val play: (Video?) -> Unit,
    private val onChange: () -> Unit
) {
    private val context = screen.root.context
    private val data = inbox.data
    val playing get() = data.playing

    init {
        draw()
    }

    fun add(video: Video): Boolean {
        if (!data.add(video)) return false
        save()
        return true
    }

    fun restore(video: Video?) {
        if (video != null && data.items.firstOrNull()?.value == video.value) {
            data.start()
            draw()
        }
    }

    fun stop() {
        data.stop()
        draw()
    }

    fun finished(video: Video) {
        data.advance(video) { next ->
            save()
            play(next)
        }
    }

    private fun save() {
        inbox.save()
        onChange()
        draw()
    }

    fun draw() {
        val box = screen.queueBox
        box.removeAllViews()
        val status = inbox.state.value
        if (status.count > 0) {
            box.addView(screen.queueLabel("Udostępnione linki do sprawdzenia · ${status.count}"))
        }
        if (status.message.isNotBlank()) box.addView(screen.queueLabel(status.message))
        if (status.failed) {
            box.addView(screen.button("Spróbuj ponownie").apply {
                setOnClickListener { retryShares() }
            })
            box.addView(screen.button("Pomiń pierwszy link").apply {
                setOnClickListener {
                    inbox.skipFailed()
                    retryShares()
                }
            })
        }
        val items = data.items
        if (items.isEmpty()) {
            if (status.count == 0) box.addView(screen.queueLabel("Kolejka jest pusta."))
            return
        }

        if (!playing) {
            box.addView(screen.button("Odtwórz kolejkę (${items.size})", true).apply {
                setOnClickListener {
                    val first = data.start()
                    draw()
                    play(first)
                }
            })
        }

        items.forEachIndexed { index, video ->
            val current = playing && index == 0
            val prefix = if (current) "Teraz" else "${index + 1}."
            box.addView(screen.queueLabel("$prefix ${video.title}"))

            val row = LinearLayout(context)
            box.addView(row)

            fun action(label: String, enabled: Boolean, run: () -> Unit) {
                val button = screen.button(label)
                button.isEnabled = enabled
                button.alpha = if (enabled) 1f else 0.4f
                button.setOnClickListener { run() }
                row.addView(button, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            }

            if (current) {
                action("Pomiń", true) { finished(video) }
            } else {
                val first = if (playing) 1 else 0
                action("W górę", index > first) {
                    data.move(index, -1)
                    save()
                }
                action("W dół", index < items.lastIndex) {
                    data.move(index, 1)
                    save()
                }
                action("Usuń", true) {
                    data.remove(index)
                    save()
                }
            }
        }
    }
}
