package com.example.component_management_system.data

import android.content.Context
import com.example.component_management_system.BuildConfig

/** 本地会话：JWT、用户信息、服务器地址。 */
object SessionStore {
    private const val PREF = "elem_session"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun token(context: Context): String = prefs(context).getString("token", "").orEmpty()

    fun baseUrl(context: Context): String {
        val saved = prefs(context).getString("baseUrl", "").orEmpty()
        val raw = if (saved.isBlank()) BuildConfig.API_BASE_URL else saved
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun save(context: Context, token: String, userJson: String, baseUrl: String) {
        val normalized = if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/"
        prefs(context).edit()
            .putString("token", token)
            .putString("user", userJson)
            .putString("baseUrl", normalized)
            .apply()
    }

    /** 保存后端地址：自动补全协议与 /api/，切换后需重新登录。 */
    fun setBaseUrl(context: Context, url: String) {
        var value = url.trim().trimEnd('/')
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://$value"
        }
        if (!value.endsWith("/api")) value = "$value/api"
        prefs(context).edit().putString("baseUrl", "$value/").apply()
    }

    fun displayName(context: Context): String {
        val json = userObject(context) ?: return ""
        return json.optString("displayName").ifBlank { json.optString("username") }
    }

    fun username(context: Context): String =
        userObject(context)?.optString("username").orEmpty()

    fun email(context: Context): String =
        userObject(context)?.optString("email").orEmpty()

    fun role(context: Context): String =
        userObject(context)?.optString("role").orEmpty().ifBlank { "user" }

    fun status(context: Context): String =
        userObject(context)?.optString("status").orEmpty().ifBlank { "active" }

    fun isAdmin(context: Context): Boolean = role(context) == "admin"

    private fun userObject(context: Context): org.json.JSONObject? {
        val raw = prefs(context).getString("user", "").orEmpty()
        return try {
            org.json.JSONObject(raw)
        } catch (e: Exception) {
            null
        }
    }

    fun isLoggedIn(context: Context): Boolean = token(context).isNotBlank()

    /** 是否亮色主题（默认深色）。 */
    fun isLightTheme(context: Context): Boolean = prefs(context).getBoolean("lightTheme", false)

    fun setLightTheme(context: Context, light: Boolean) {
        prefs(context).edit().putBoolean("lightTheme", light).apply()
    }

    /** 换绑邮箱等操作后刷新本地缓存的用户信息。 */
    fun updateUser(context: Context, userJson: String) {
        if (userJson.isBlank()) return
        prefs(context).edit().putString("user", userJson).apply()
    }

    fun clear(context: Context) {
        val base = prefs(context).getString("baseUrl", "").orEmpty()
        val light = prefs(context).getBoolean("lightTheme", false)
        prefs(context).edit().clear()
            .putString("baseUrl", base)
            .putBoolean("lightTheme", light)
            .apply()
    }
}
