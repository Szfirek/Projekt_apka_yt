package pl.kadr.player

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout

internal class LinkForm(
    private val screen: PlayerScreen,
    onLink: (String, Boolean) -> Unit,
    onSettings: (ServerSettings) -> Unit
) {
    private val context = screen.root.context
    private val input = addressField(context, "Wklej link do filmu")
    private val enqueue = screen.button("Dodaj do kolejki")
    private val send = screen.button("Sprawdź link", primary = true)

    init {
        screen.linkBox.addView(input)
        screen.linkBox.addView(send)
        screen.linkBox.addView(enqueue)
        screen.linkBox.addView(screen.button("Ustawienia serwera").apply {
            setOnClickListener { settingsDialog(onSettings) }
        })
        fun submitLink(toQueue: Boolean) {
            val link = input.text.toString().trim()
            if (link.isEmpty()) input.error = "Wklej link do filmu"
            else onLink(link, toQueue)
        }
        send.setOnClickListener { submitLink(false) }
        enqueue.setOnClickListener { submitLink(true) }
        input.imeOptions = EditorInfo.IME_ACTION_GO
        input.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_GO) send.performClick() else false
        }
    }

    fun added(link: String) {
        if (input.text.toString().trim() == link) input.text.clear()
    }

    fun error(text: String) {
        input.requestFocus()
        input.error = text
    }

    fun loading(busy: Boolean) {
        if (busy) input.error = null
        send.isEnabled = !busy
        enqueue.isEnabled = !busy
        send.text = if (busy) "Sprawdzam…" else "Sprawdź link"
    }

    private fun addressField(context: Context, label: String) = EditText(context).apply {
        hint = label
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        setSingleLine(true)
    }

    private fun settingsDialog(onSettings: (ServerSettings) -> Unit) {
        val current = ServerSettings.load(context)
        val address = addressField(context, "https://adres-serwera/").apply {
            setText(current.address)
        }
        val password = EditText(context).apply {
            hint = "Token Kadr"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            isSaveEnabled = false
        }
        val fields = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, 0, pad, 0)
            addView(address)
            addView(password)
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle("Serwer Kadr")
            .setMessage("Przy tym samym adresie puste pole zachowuje dotychczasowy token.")
            .setView(fields)
            .setNegativeButton("Anuluj", null)
            .setNeutralButton("Usuń token", null)
            .setPositiveButton("Zapisz", null)
            .show()

        fun save(clear: Boolean) {
            try {
                val config = ServerSettings.parse(
                    address.text.toString(), password.text.toString().trim(), BuildConfig.DEBUG
                )
                val settings = when {
                    clear -> ServerSettings(config.address, "")
                    config.address == current.address && config.token.isEmpty() -> current
                    else -> config
                }
                settings.save(context)
                dialog.dismiss()
                if (settings.address != current.address || settings.token != current.token) {
                    onSettings(settings)
                }
            } catch (error: IllegalArgumentException) {
                address.error = error.message
            } catch (_: java.security.GeneralSecurityException) {
                password.error = "Nie można zabezpieczyć tokenu na telefonie."
            }
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { save(false) }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { save(true) }
    }
}
