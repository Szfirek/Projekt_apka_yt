package pl.kadr.player

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (savedInstanceState != null || intent.action != Intent.ACTION_SEND) return
            val link = runCatching { sharedLink(intent) }.getOrNull()
            val app = application as KadrApplication
            val message = when {
                link == null -> R.string.share_invalid
                !app.serverConfigured -> R.string.share_configure
                !app.inbox.accept(link) -> R.string.share_duplicate
                ShareJobService.schedule(this, app.inbox.profile) -> R.string.share_received
                else -> R.string.share_saved
            }
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        } finally {
            finish()
        }
    }

    private fun sharedLink(data: Intent): String? {
        if (!data.type?.substringBefore(';').equals("text/plain", ignoreCase = true)) return null
        val text = data.getCharSequenceExtra(Intent.EXTRA_TEXT)
        if (!text.isNullOrBlank()) return SharedVideo.extract(text)
        val clip = data.clipData ?: return null
        if (clip.itemCount != 1) return null
        val item = clip.getItemAt(0)
        return SharedVideo.extract(item.text ?: item.uri?.toString())
    }
}
