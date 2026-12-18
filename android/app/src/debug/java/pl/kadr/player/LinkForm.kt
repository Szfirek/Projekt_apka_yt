package pl.kadr.player

import android.text.InputType
import android.widget.Button
import android.widget.EditText
import retrofit2.Call

internal class LinkForm(
    screen: PlayerScreen,
    onVideo: (Video) -> Unit
) {

    private val context = screen.root.context

    private val input = EditText(context).apply {
        hint = "Wklej link do filmu"
        inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_VARIATION_URI
        setSingleLine(true)
    }

    private val send = Button(context).apply {
        text = "Sprawdź link"
        isAllCaps = false
    }

    private var request: Call<String>? = null

    init {
        screen.linkBox.addView(input)
        screen.linkBox.addView(send)

        send.setOnClickListener {

            val link = input.text.toString().trim()

            if (link.isEmpty()) {
                input.error = "Wklej link do filmu"
                return@setOnClickListener
            }

            input.error = null
            send.isEnabled = false
            send.text = "Sprawdzam…"

            request = Backend.resolve(link) { result ->

                request = null
                resetButton()

                result.onSuccess { video ->
                    onVideo(video)
                }

                result.onFailure { error ->
                    input.requestFocus()
                    input.error = error.message
                        ?: "Nie udało się połączyć."
                }
            }
        }
    }

    private fun resetButton() {
        send.isEnabled = true
        send.text = "Sprawdź link"
    }

    fun cancel() {
        request?.cancel()
        request = null
        resetButton()
    }
}