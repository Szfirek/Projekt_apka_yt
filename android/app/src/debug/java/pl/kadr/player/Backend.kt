package pl.kadr.player

import okhttp3.OkHttpClient
import org.json.JSONObject
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.scalars.ScalarsConverterFactory
import retrofit2.http.Body
import retrofit2.http.Headers
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

internal interface KadrApi {

    @Headers("Content-Type: application/json")
    @POST("resolve")
    fun resolve(@Body json: String): Call<String>
}

internal object Backend {

    private val client = OkHttpClient.Builder()
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val api = Retrofit.Builder()
        .baseUrl("http://127.0.0.1:8000/")
        .client(client)
        .addConverterFactory(ScalarsConverterFactory.create())
        .build()
        .create(KadrApi::class.java)

    fun resolve(
        link: String,
        onResult: (Result<Video>) -> Unit
    ): Call<String> {

        val json = JSONObject()
            .put("url", link)
            .toString()

        val request = api.resolve(json)

        request.enqueue(object : Callback<String> {

            override fun onResponse(
                call: Call<String>,
                response: Response<String>
            ) {
                if (call.isCanceled) return

                onResult(runCatching {

                    if (!response.isSuccessful) {
                        val message = when (response.code()) {
                            400 -> "Niepoprawny link."
                            403 -> "Niedozwolone źródło MP4."
                            404 -> "Film niedostępny."
                            422 -> "Nieprawidłowe dane."
                            502 -> "Błąd pobierania danych filmu."
                            503 -> "Sprawdź klucz YouTube API."
                            else -> "Błąd HTTP ${response.code()}"
                        }
                        error(message)
                    }

                    val body = response.body()
                        ?: error("Pusta odpowiedź serwera.")

                    val catalog = VideoCatalog.parse(body)

                    catalog.videos.singleOrNull()
                        ?: error(
                            catalog.errors.firstOrNull()
                                ?: "Nie znaleziono filmu."
                        )
                })
            }

            override fun onFailure(
                call: Call<String>,
                t: Throwable
            ) {
                if (!call.isCanceled) {
                    onResult(Result.failure(t))
                }
            }
        })

        return request
    }
}