package io.github.luchen022.meatshell.android

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private val ProfileWriteLock = Any()

enum class AuthMethod { Password, PrivateKey }

data class Profile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val host: String,
    val port: Int,
    val username: String,
    val auth: AuthMethod,
    val credentials: String? = null,
) {
    val endpoint: String get() {
        val normalized = host.lowercase(Locale.ROOT)
        return if (':' in normalized) "[$normalized]:$port" else "$normalized:$port"
    }
}

class ProfileStore(context: Context) {
    private val preferences = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    fun load(): List<Profile> {
        val json = JSONArray(preferences.getString("profiles", "[]"))
        return List(json.length()) { index ->
            val row = json.getJSONObject(index)
            Profile(
                id = row.getString("id"),
                name = row.getString("name"),
                host = row.getString("host"),
                port = row.getInt("port"),
                username = row.getString("username"),
                auth = AuthMethod.valueOf(row.getString("auth")),
                credentials = row.opt("credentials") as? String,
            )
        }
    }

    fun update(change: (List<Profile>) -> List<Profile>): List<Profile> = synchronized(ProfileWriteLock) {
        change(load()).also(::save)
    }

    private fun save(profiles: List<Profile>) {
        val json = JSONArray()
        for (profile in profiles) {
            json.put(JSONObject()
                .put("id", profile.id)
                .put("name", profile.name)
                .put("host", profile.host)
                .put("port", profile.port)
                .put("username", profile.username)
                .put("auth", profile.auth.name)
                .put("credentials", profile.credentials))
        }
        check(preferences.edit().putString("profiles", json.toString()).commit()) {
            "无法保存会话"
        }
    }
}

class TrustedHosts(context: Context) {
    private val preferences = context.getSharedPreferences("trusted_hosts", Context.MODE_PRIVATE)

    fun fingerprint(endpoint: String): String? = preferences.getString(endpoint, null)

    fun remember(endpoint: String, fingerprint: String): Boolean =
        preferences.edit().putString(endpoint, fingerprint).commit()

    fun forget(endpoint: String): Boolean = preferences.edit().remove(endpoint).commit()
}
