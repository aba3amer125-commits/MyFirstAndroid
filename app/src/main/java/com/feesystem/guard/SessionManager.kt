package com.feesystem.guard

import android.content.Context

/** حفظ عنوان الخادم والتوكن في الجهاز. */
class SessionManager(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("guard_session", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString("base_url", "") ?: ""
        set(value) {
            prefs.edit().putString("base_url", value).apply()
        }

    var token: String
        get() = prefs.getString("token", "") ?: ""
        set(value) {
            prefs.edit().putString("token", value).apply()
        }

    var guardName: String
        get() = prefs.getString("guard_name", "") ?: ""
        set(value) {
            prefs.edit().putString("guard_name", value).apply()
        }

    var username: String
        get() = prefs.getString("username", "") ?: ""
        set(value) {
            prefs.edit().putString("username", value).apply()
        }

    fun clearToken() {
        prefs.edit().remove("token").apply()
    }
}
