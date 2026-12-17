package pl.kadr.player

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient

// Używa oficjalnego odtwarzacza /embed/. Link YouTube nigdy nie trafia do ExoPlayera.
@SuppressLint("SetJavaScriptEnabled")
internal class YouTubePlayer(private val screen: PlayerScreen, videoId: String) {
    private val web = WebView(screen.frame.context)
    private var failed = false

    init {
        require(Regex("[A-Za-z0-9_-]{11}").matches(videoId))
        web.setBackgroundColor(Color.BLACK)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
        }
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (!failed) screen.message("Steruj filmem w odtwarzaczu YouTube.")
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) fail("Nie udało się połączyć z YouTube. Sprawdź internet.")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame) fail("YouTube jest niedostępny (HTTP ${response.statusCode}).")
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return request.isForMainFrame && openLink(request.url)
            }

            @Deprecated("Wariant dla Androida 6")
            override fun shouldOverrideUrlLoading(view: WebView, url: String) = openLink(Uri.parse(url))
        }
        screen.frame.addView(web, MATCH_PARENT, MATCH_PARENT)
        val appId = web.context.packageName.lowercase()
        web.loadUrl("https://www.youtube.com/embed/$videoId?playsinline=1",
            mapOf("Referer" to "https://$appId/"))
    }

    private fun openLink(uri: Uri): Boolean {
        if (uri.scheme != "https") return true
        if (uri.host == "www.youtube.com" && uri.path?.startsWith("/embed/") == true) return false
        runCatching { web.context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            .onFailure { fail("Nie udało się otworzyć linku w przeglądarce.") }
        return true
    }

    private fun fail(text: String) {
        failed = true
        screen.message(text, true)
    }

    fun release() {
        failed = true
        web.stopLoading()
        web.webViewClient = WebViewClient()
        web.webChromeClient = null
        screen.frame.removeView(web)
        web.destroy()
    }
}
