package pl.kadr.player

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ImageView
import coil3.load
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

internal class PlayerScreen(private val context: Activity) {
    private val ink = Color.rgb(14, 20, 27)
    private val panel = Color.rgb(30, 40, 52)
    private val mint = Color.rgb(131, 231, 200)
    private val light = Color.rgb(240, 245, 249)
    private val muted = Color.rgb(175, 192, 207)
    private val warning = Color.rgb(255, 178, 157)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()

    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.line(child: View, top: Int = 0, height: Int = WRAP_CONTENT) {
        addView(child, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { topMargin = dp(top) })
    }

    private fun label(value: String, size: Int, tint: Int, bold: Boolean = false) =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
            setTextColor(tint)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    fun button(value: String, primary: Boolean = false) = Button(context).apply {
        isAllCaps = false
        text = value
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (primary) ink else light)
        minHeight = dp(50)
        minimumHeight = dp(50)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        backgroundTintList = null
        stateListAnimator = null
        val shape = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(if (primary) mint else panel)
        }
        background = RippleDrawable(ColorStateList.valueOf(0x35ffffff), shape, null)
    }

    val root = ScrollView(context)
    private val body = column()
    val frame = FrameLayout(context)
    val fullscreen = FullscreenController(
        context,
        root,
        frame,
        button("Pełny ekran")
    )
    private val title = label(context.getString(R.string.choose_video), 25, light, true)
    private val status = label("Otwórz własny plik lub wybierz film z listy.", 15, muted)
    private val info = label("", 15, muted)
    private val quality = label("", 14, mint, true)
    private val historyMessage = label("", 14, muted)
    private val recent = column()
    private val thumbnail = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val detailsRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        visibility = View.GONE
        addView(thumbnail, LinearLayout.LayoutParams(dp(96), dp(54)).apply { marginEnd = dp(12) })
        addView(info, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }
    val refresh = button("Odśwież historię")
    val clearHistory = button("Wyczyść historię")
    val retry = button("Spróbuj ponownie")
    val pick = button("Wybierz MP4 z telefonu", primary = true)
    val linkBox = column()
    val queueBox = column()

    fun queueLabel(value: String) = label(value, 16, light).apply {
        setPadding(0, dp(12), 0, dp(6))
    }

    val controls = column()
    val play = button("Odtwórz", primary = true)
    val pause = button("Pauza")
    val seek = SeekBar(context).apply {
        max = 10_000
        contentDescription = "Pozycja filmu"
    }
    private val time = label("", 14, muted).apply {
        typeface = Typeface.MONOSPACE
        gravity = Gravity.CENTER
    }

    init {
        root.setBackgroundColor(ink)
        root.isFillViewport = true
        root.fitsSystemWindows = true
        root.addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        body.setPadding(dp(18), dp(20), dp(18), dp(28))
        body.line(label("K A D R", 14, mint, true))
        body.line(title, 8)
        body.line(detailsRow, 10)
        body.line(quality, 6)
        quality.visibility = View.GONE
        frame.setBackgroundColor(Color.BLACK)
        frame.visibility = View.GONE
        frame.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val w = right - left
            val h = maxOf(dp(206), w * 9 / 16)
            if (w > 0 && view.layoutParams.height != h) {
                view.layoutParams = view.layoutParams.apply { height = h }
            }
        }
        body.line(frame, 16, dp(206))
        controls.line(seek, 0, dp(48))
        controls.line(time)
        val actions = LinearLayout(context)
        actions.addView(play, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        actions.addView(pause, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply {
            marginStart = dp(10)
        })
        controls.line(actions, 12)
        controls.line(fullscreen.button, 8)
        controls.visibility = View.GONE
        body.line(controls, 4)
        body.line(status, 12)
        retry.visibility = View.GONE
        body.line(retry, 10)
        body.line(linkBox, 12)
        body.line(label("KOLEJKA", 12, muted, true), 24)
        body.line(queueBox, 8)
        body.line(label("OSTATNIO OGLĄDANE", 12, muted, true), 24)
        body.line(historyMessage, 6)
        body.line(recent)
        body.line(refresh, 8)
        body.line(clearHistory, 8)
        body.line(label("TWOJE PLIKI", 12, muted, true), 26)
        body.line(pick, 10)
    }

    fun showCatalog(catalog: Catalog, select: (Video) -> Unit) {
        body.line(label("FILMY Z INTERNETU", 12, muted, true), 24)
        catalog.videos.forEach { video ->
            val type = if (video.source == Source.MP4) "MP4" else "YouTube"
            val item = button("$type   ·   ${video.title}").apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener { select(video) }
            }
            body.line(item, 10)
        }
        catalog.errors.forEach { body.line(label(it, 14, warning), 10) }
    }

    fun showHistory(state: HistoryState, select: (WatchEntry) -> Unit) {
        historyMessage.text = state.message
        recent.removeAllViews()
        state.entries.take(6).forEach { entry ->
            val seconds = entry.positionMs / 1000
            val start = "%02d:%02d".format(seconds / 60, seconds % 60)
            recent.line(button("$start   ·   ${entry.title}").apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnClickListener { select(entry) }
            }, 6)
        }
    }

    fun showQuality(source: PlaybackSource) {
        quality.text = if (source.height > 0) "${source.height}p" else "Jakość automatyczna"
        quality.visibility = View.VISIBLE
    }

    fun reset() {
        title.setText(R.string.choose_video)
        thumbnail.load(null)
        detailsRow.visibility = View.GONE
        quality.visibility = View.GONE
        frame.visibility = View.GONE
        controls.visibility = View.GONE
        message("Wklej link lub wybierz film z listy.")
    }

    fun begin(video: Video) {
        title.text = video.title
        frame.visibility = View.VISIBLE
        controls.visibility = View.VISIBLE
        quality.visibility = View.GONE
        val details = video.details
        detailsRow.visibility = if (details == null) View.GONE else View.VISIBLE
        thumbnail.visibility = if (details?.thumbnailUrl == null) View.GONE else View.VISIBLE
        thumbnail.load(details?.thumbnailUrl)
        info.text = listOfNotNull(
            details?.author?.takeIf { it.isNotBlank() },
            details?.durationSeconds?.let { "%02d:%02d".format(it / 60, it % 60) }
        ).joinToString("  ·  ")
        seek.progress = 0
        seek.isEnabled = false
        showTime("00:00", "--:--")
        buttons(false, false)
        message("Ładowanie filmu…")
    }

    fun showTime(position: String, duration: String) {
        time.text = context.getString(R.string.playback_time, position, duration)
    }

    fun buttons(canPlay: Boolean, canPause: Boolean) {
        play.isEnabled = canPlay
        play.alpha = if (canPlay) 1f else 0.45f
        pause.isEnabled = canPause
        pause.alpha = if (canPause) 1f else 0.45f
    }

    fun message(text: String, error: Boolean = false) {
        status.text = text
        status.setTextColor(if (error) warning else muted)
        retry.visibility = if (error) View.VISIBLE else View.GONE
        if (error) {
            buttons(false, false)
            seek.isEnabled = false
        }
    }
}
