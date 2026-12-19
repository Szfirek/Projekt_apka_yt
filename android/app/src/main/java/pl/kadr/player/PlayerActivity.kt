package pl.kadr.player

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.media3.common.util.UnstableApi
import org.json.JSONException
import java.io.IOException

@UnstableApi
class PlayerActivity : Activity() {
    private lateinit var screen: PlayerScreen
    private lateinit var catalog: Catalog
    private var selected: Video? = null
    private var mp4: Mp4Player? = null
    private var youtube: YouTubePlayer? = null
    private var positionMs = 0L
    private var active = false
    private lateinit var linkForm: LinkForm

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen = PlayerScreen(this)
        setContentView(screen.root)
        catalog = readCatalog()
        screen.showCatalog(catalog, ::select)
        linkForm = LinkForm(screen, ::select)
        screen.pick.setOnClickListener { chooseFile() }
        screen.retry.setOnClickListener { render() }
        if (savedInstanceState != null) {
            val local = savedInstanceState.getString("localUri")
            selected = if (local != null && Uri.parse(local).scheme == "content") {
                Video(savedInstanceState.getString("title") ?: "Mój film", Source.LOCAL, local)
            } else {
                catalog.videos.getOrNull(savedInstanceState.getInt("index", -1))
            }
            positionMs = savedInstanceState.getLong("position").coerceAtLeast(0L)
        }
    }

    private fun readCatalog(): Catalog = try {
        val text = assets.open("videos.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        VideoCatalog.parse(text)
    } catch (_: IOException) {
        Catalog(emptyList(), listOf("Nie znaleziono pliku assets/videos.json."))
    } catch (_: JSONException) {
        Catalog(emptyList(), listOf("Błędny JSON. Sprawdź tablicę videos w pliku videos.json."))
    } catch (e: IllegalArgumentException) {
        Catalog(emptyList(), listOf(e.message ?: "Błąd listy filmów."))
    }

    private fun select(video: Video) {
        linkForm.cancel()
        selected = video
        positionMs = 0L
        if (active) render()
        screen.root.post { screen.root.smoothScrollTo(0, 0) }
    }

    private fun render() {
        val video = selected ?: return
        releasePlayers()
        screen.begin(video)
        if (video.source != Source.LOCAL && !hasInternet()) {
            screen.frame.visibility = View.GONE
            screen.controls.visibility = View.GONE
            screen.message("Brak internetu. Połącz się z siecią lub wybierz plik z telefonu.", true)
            return
        }
        when (video.source) {
            Source.MP4, Source.LOCAL -> mp4 = Mp4Player(screen, video, positionMs)
            Source.YOUTUBE -> {
                try {
                    youtube = YouTubePlayer(screen, video.value)
                } catch (_: RuntimeException) {
                    screen.message("Sprawdź, czy Android System WebView jest włączony i aktualny.", true)
                }
            }
        }
    }

    private fun hasInternet(): Boolean {
        val service = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = service.activeNetwork ?: return false
        return service.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private fun chooseFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/mp4"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, PICK_MP4)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Brak systemowego wyboru plików.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Obsługa systemowego wyboru plików w Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_MP4 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (uri.scheme != "content") {
            Toast.makeText(this, "Wybierz plik MP4 z urządzenia.", Toast.LENGTH_SHORT).show()
            return
        }
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        select(Video(name ?: "Mój film", Source.LOCAL, uri.toString()))
    }

    override fun onResume() {
        super.onResume()
        active = true
        render()
    }

    override fun onPause() {
        active = false
        linkForm.cancel()
        positionMs = mp4?.positionMs ?: positionMs
        releasePlayers()
        super.onPause()
    }

    private fun releasePlayers() {
        mp4?.release()
        mp4 = null
        youtube?.release()
        youtube = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong("position", mp4?.positionMs ?: positionMs)
        selected?.let { video ->
            if (video.source == Source.LOCAL) {
                outState.putString("localUri", video.value)
                outState.putString("title", video.title)
            } else {
                outState.putInt("index", catalog.videos.indexOf(video))
            }
        }
    }

    private companion object {
        const val PICK_MP4 = 41
    }
}
