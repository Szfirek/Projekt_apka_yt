package pl.kadr.player

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ScrollView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

@androidx.annotation.OptIn(UnstableApi::class)
internal class FullscreenController(
    private val activity: Activity,
    private val page: ScrollView,
    private val frame: FrameLayout,
    val button: Button
) {
    val root = FrameLayout(activity).apply {
        setBackgroundColor(Color.BLACK)
        addView(page)
    }

    private val back = OnBackInvokedCallback {
        exit()
    }

    private var orientation =
        activity.resources.configuration.orientation

    private var wanted =
        orientation == Configuration.ORIENTATION_LANDSCAPE

    private var current: PlayerView? = null

    private var expanded = false

    private var oldBehavior =
        WindowInsetsController.BEHAVIOR_DEFAULT

    init {
        button.isEnabled = false

        button.setOnClickListener {
            enter()
        }

        root.setOnApplyWindowInsetsListener { _, insets ->
            if (expanded) {
                val safe = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.displayCutout()
                )

                current?.setPadding(
                    safe.left,
                    safe.top,
                    safe.right,
                    safe.bottom
                )
            }

            insets
        }
    }

    fun attach(view: PlayerView) {
        current = view

        frame.addView(view)

        button.isEnabled = true

        view.setFullscreenButtonClickListener { isFullscreen ->
            if (!isFullscreen && expanded) {
                exit()
            }
        }
        if (wanted) {
            enter()
        }
    }

    fun detach() {
        val restore = wanted

        exit()

        wanted = restore

        current?.let {
            frame.removeView(it)
        }

        current = null

        button.isEnabled = false
    }

    fun rotate(config: Configuration) {
        if (orientation == config.orientation) return

        orientation = config.orientation

        if (
            orientation == Configuration.ORIENTATION_LANDSCAPE
        ) {
            enter()
        } else {
            exit()
        }
    }

    private fun enter() {
        wanted = true

        val view = current ?: return

        if (expanded || view.player?.playerError != null) {
            return
        }

        expanded = true

        activity.currentFocus?.clearFocus()

        frame.removeView(view)

        page.visibility = View.INVISIBLE

        root.addView(view)

        view.useController = true

        view.controllerShowTimeoutMs = 3000

        view.setFullscreenButtonState(true)

        view.showController()

        activity.onBackInvokedDispatcher
            .registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                back
            )

        root.post {
            if (!expanded || current !== view) {
                return@post
            }

            root.windowInsetsController?.apply {
                oldBehavior = systemBarsBehavior

                systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

                hide(
                    WindowInsets.Type.systemBars() or
                            WindowInsets.Type.ime()
                )
            }

            root.requestApplyInsets()
        }
    }

    fun exit() {
        wanted = false

        val view = current ?: return

        if (!expanded) return

        expanded = false

        activity.onBackInvokedDispatcher
            .unregisterOnBackInvokedCallback(back)

        root.windowInsetsController?.apply {
            systemBarsBehavior = oldBehavior

            show(WindowInsets.Type.systemBars())
        }

        view.setFullscreenButtonState(false)

        view.useController = false

        view.setPadding(0, 0, 0, 0)

        root.removeView(view)

        page.visibility = View.VISIBLE

        frame.addView(view)

        root.requestApplyInsets()
    }
}