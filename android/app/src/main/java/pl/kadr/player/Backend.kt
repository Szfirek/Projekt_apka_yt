package pl.kadr.player

import okhttp3.OkHttpClient
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.scalars.ScalarsConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.POST
import java.io.IOException
import java.util.concurrent.TimeUnit
import retrofit2.http.DELETE

internal interface KadrApi {
    @Headers("Content-Type: application/json")
    @POST("resolve")
    suspend fun resolve(@Body json: String): Response<String>

    @GET("history")
    suspend fun history(): Response<String>

    @DELETE("history")
    suspend fun clearHistory(): Response<String>

    @Headers("Content-Type: application/json")
    @POST("history")
    suspend fun saveHistory(@Body json: String): Response<String>
}

internal class Backend(private val settings: ServerSettings) {
    private val api: KadrApi by lazy {
        require(settings.address.isNotEmpty()) { "Ustaw adres serwera Kadr." }
        val http = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .followRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                if (settings.token.isNotEmpty()) {
                    request.header("Authorization", "Bearer ${settings.token}")
                }
                chain.proceed(request.build())
            }.build()
        Retrofit.Builder()
            .baseUrl(settings.address)
            .client(http)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build().create(KadrApi::class.java)
    }

    suspend fun resolve(link: String): Video {
        val payload = JSONObject().put("url", link).toString()
        val catalog = VideoCatalog.parse(api.resolve(payload).checked())
        return catalog.videos.singleOrNull()
            ?: throw IOException("Serwer nie zwrócił jednego filmu.")
    }
    suspend fun clearHistory() {
        val result = WatchEntry.decode(
            api.clearHistory().checked()
        )

        if (result.isNotEmpty()) {
            throw ApiError("Serwer nie wyczyścił historii.")
        }
    }
    suspend fun history(pending: List<WatchEntry>): List<WatchEntry> {
        val response = if (pending.isEmpty()) api.history()
            else api.saveHistory(WatchEntry.encode(pending))
        return WatchEntry.decode(response.checked())
    }

    private fun Response<String>.checked(): String {
        if (isSuccessful) return body() ?: throw IOException("Pusta odpowiedź serwera.")
        val error = when (code()) {
            400 -> runCatching { JSONObject(errorBody()?.string().orEmpty()).getString("detail") }
                .getOrNull()?.take(160) ?: "Nieprawidłowy link."
            401 -> "Sprawdź token w ustawieniach serwera."
            403 -> "Niedozwolone źródło filmu."
            404 -> "Film jest niedostępny lub wymaga logowania."
            422 -> "Nieprawidłowe dane żądania."
            502 -> "Serwer nie mógł pobrać danych filmu. Spróbuj ponownie później."
            503 -> "Usługa jest chwilowo niedostępna."
            else -> "Serwer Kadr zwrócił błąd HTTP ${code()}."
        }
        throw ApiError(error, code())
    }
}

internal class ApiError(message: String, val status: Int = 0) : IOException(message)
