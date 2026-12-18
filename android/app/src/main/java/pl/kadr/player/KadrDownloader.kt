package pl.kadr.player

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

class KadrDownloader : Downloader() {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {

        val method = request.httpMethod()

        val body = when (method) {
            "GET", "HEAD" -> null

            "POST" -> {
                (request.dataToSend() ?: byteArrayOf())
                    .toRequestBody()
            }

            else -> throw IOException(
                "Nieobsługiwana metoda HTTP: $method"
            )
        }

        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(method, body)

        request.headers().forEach { (name, values) ->
            values.forEach { value ->
                builder.addHeader(name, value)
            }
        }

        return client.newCall(builder.build())
            .execute()
            .use { response ->

                if (response.code == 429) {
                    throw ReCaptchaException(
                        "Zbyt wiele zapytań do serwera.",
                        request.url()
                    )
                }

                Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body?.string().orEmpty(),
                    response.request.url.toString()
                )
            }
    }
}