package pl.kadr.player

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class ServerSettings(val address: String, val token: String) {
    val historyName: String
        get() = MessageDigest.getInstance("SHA-256")
            .digest("$address\n$token".toByteArray())
            .joinToString("", prefix = "history_") { "%02x".format(it) }

    fun save(context: Context) {
        val encrypted = if (token.isEmpty()) "" else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(address.toByteArray())
            Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray()), Base64.NO_WRAP)
        }
        context.getSharedPreferences("server", Context.MODE_PRIVATE).edit()
            .putString("address", address)
            .putString("token", encrypted)
            .apply()
    }

    companion object {
        private const val ALIAS = "kadr-api"

        fun parse(address: String, token: String, debug: Boolean): ServerSettings {
            val url = address.trim().toHttpUrlOrNull()
            require(url != null && url.username.isEmpty() && url.password.isEmpty() &&
                url.query == null && url.fragment == null &&
                (url.isHttps || (debug && url.host == "127.0.0.1"))
            ) { "Wpisz adres HTTPS serwera, bez danych logowania." }
            require(token.isEmpty() || token.matches(Regex("[a-zA-Z0-9_-]{32,128}"))) {
                "Sprawdź token Kadr."
            }
            return ServerSettings(url.toString().trimEnd('/') + "/", token)
        }

        fun load(context: Context): ServerSettings {
            val prefs = context.getSharedPreferences("server", Context.MODE_PRIVATE)
            val default = if (BuildConfig.DEBUG) "http://127.0.0.1:8000/" else ""
            val address = prefs.getString("address", default).orEmpty()
            val encrypted = prefs.getString("token", "").orEmpty()
            if (address.isEmpty()) return ServerSettings("", "")
            val token = if (encrypted.isEmpty()) "" else runCatching {
                val data = Base64.decode(encrypted, Base64.NO_WRAP)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
                cipher.updateAAD(address.toByteArray())
                cipher.doFinal(data, 12, data.size - 12).decodeToString()
            }.getOrDefault("")
            return runCatching { parse(address, token, BuildConfig.DEBUG) }
                .getOrElse { ServerSettings(default, "") }
        }

        private fun key(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey(ALIAS, null) as? SecretKey
            if (key != null) return key
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            return generator.generateKey()
        }
    }
}
