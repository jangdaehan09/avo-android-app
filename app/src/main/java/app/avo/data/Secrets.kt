package app.avo.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * AI API keys and the login session. Encrypted with the Android Keystore and never sent to the a:vo server.
 * Keys only ever leave the phone in the request to that AI's own company.
 */
object Secrets {
    private lateinit var p: SharedPreferences
    fun init(c: Context) {
        p = try {
            val mk = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(c, "avo_secrets", mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        } catch (e: Exception) {
            // A broken keystore entry (rare, after a restore) would otherwise crash every launch: start clean.
            c.deleteSharedPreferences("avo_secrets")
            // the master key itself may be the broken part; without removing it the second try throws too and every launch crashes
            runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(MasterKey.DEFAULT_MASTER_KEY_ALIAS) }
            val mk = MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
            EncryptedSharedPreferences.create(c, "avo_secrets", mk,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        }
    }
    fun apiKey(agent: String): String? = p.getString("key_$agent", null)
    fun setApiKey(agent: String, key: String?) = p.edit().apply { if (key == null) remove("key_$agent") else putString("key_$agent", key) }.apply()
    fun model(agent: String): String? = p.getString("model_$agent", null)
    fun setModel(agent: String, m: String) = p.edit().putString("model_$agent", m).apply()
    fun imageModel(agent: String): String? = p.getString("img_$agent", null)
    fun setImageModel(agent: String, m: String?) = p.edit().apply { if (m == null) remove("img_$agent") else putString("img_$agent", m) }.apply()
    fun roomKey(agent: String): String? = p.getString("room_$agent", null)
    fun setRoomKey(agent: String, v: String?) = p.edit().apply { if (v == null) remove("room_$agent") else putString("room_$agent", v) }.apply()

    var accessToken: String?
        get() = p.getString("at", null)
        set(v) = p.edit().putString("at", v).apply()
    var refreshToken: String?
        get() = p.getString("rt", null)
        set(v) = p.edit().putString("rt", v).apply()
    var expiresAt: Long
        get() = p.getLong("exp", 0)
        set(v) = p.edit().putLong("exp", v).apply()
    var userId: String?
        get() = p.getString("uid", null)
        set(v) = p.edit().putString("uid", v).apply()
    var email: String?
        get() = p.getString("email", null)
        set(v) = p.edit().putString("email", v).apply()
    fun clearSession() = p.edit().remove("at").remove("rt").remove("exp").remove("uid").remove("email").apply()
    fun clearAll() = p.edit().clear().apply()
}
