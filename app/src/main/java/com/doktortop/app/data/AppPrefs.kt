package com.doktortop.app.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.doktortop.app.BuildConfig

/**
 * Country-independent user preferences, JWT session, selected geography, and cached catalog.
 * No countries, cities, currencies, or emergency numbers are hardcoded here.
 */
object AppPrefs {
    private const val FILE = "doctortop_prefs_v3"

    private fun p(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun language(ctx: Context): String =
        SupportedLanguages.normalize(p(ctx).getString("lang", SupportedLanguages.DEFAULT_TAG))

    fun setLanguage(ctx: Context, tag: String) {
        val normalized = SupportedLanguages.normalize(tag)
        p(ctx).edit().putString("lang", normalized).apply()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
    }

    fun themeMode(ctx: Context): Int =
        p(ctx).getInt("theme", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)

    fun setThemeMode(ctx: Context, mode: Int) {
        p(ctx).edit().putInt("theme", mode).apply()
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun serverUrl(ctx: Context): String {
        val saved = p(ctx).getString("server_url", null)?.trim()?.trimEnd('/')
        if (saved.isNullOrBlank() || saved == "https://doctortop-api.onrender.com") {
            return BuildConfig.DEFAULT_API_URL
        }
        return saved
    }

    fun setServerUrl(ctx: Context, raw: String) {
        var u = raw.trim().trimEnd('/')
        if (u.isNotEmpty() && !u.startsWith("http://") && !u.startsWith("https://")) {
            val isLocal = u.startsWith("localhost") || u.startsWith("127.0.0.1") || u.startsWith("10.0.2.2")
            u = if (isLocal) "http://$u" else "https://$u"
        }
        p(ctx).edit().putString("server_url", u).apply()
    }

    fun token(ctx: Context): String? {
        purgeLegacyPlaintextSession(ctx)
        return SecureSessionManager.get(ctx).token()
    }

    fun saveSession(
        ctx: Context,
        token: String,
        user: SessionUser,
        demoMode: Boolean,
        rememberMe: Boolean = false
    ) {
        val prevUserId = SecureSessionManager.get(ctx).currentUser()?.id
        if (prevUserId != null && prevUserId != user.id) {
            LocalCache.clearAll(ctx)
        }
        purgeLegacyPlaintextSession(ctx)
        SecureSessionManager.get(ctx).saveSession(token, user, demoMode, rememberMe)
        setDemoMode(ctx, demoMode)
    }

    fun updateSessionUser(ctx: Context, user: SessionUser) {
        SecureSessionManager.get(ctx).updateUser(user)
    }

    fun currentUser(ctx: Context): SessionUser? {
        purgeLegacyPlaintextSession(ctx)
        return SecureSessionManager.get(ctx).currentUser()
    }

    fun isRememberedSession(ctx: Context): Boolean =
        SecureSessionManager.get(ctx).isRemembered()

    fun consumeSessionExpiredNotice(ctx: Context): Boolean =
        SecureSessionManager.get(ctx).consumeExpiredNotice()

    fun isDemoMode(ctx: Context): Boolean = p(ctx).getBoolean("demo_mode", false)

    fun setDemoMode(ctx: Context, demo: Boolean) {
        p(ctx).edit().putBoolean("demo_mode", demo).apply()
    }

    fun saveServerCapabilities(ctx: Context, version: String, caps: Set<String>) {
        p(ctx).edit()
            .putString("server_version", version)
            .putStringSet("server_caps", caps)
            .apply()
    }

    fun serverVersion(ctx: Context): String = p(ctx).getString("server_version", "") ?: ""

    fun supportsCapability(ctx: Context, capability: String): Boolean {
        val caps = p(ctx).getStringSet("server_caps", null) ?: return true
        return caps.contains(capability)
    }

    fun clearSession(ctx: Context) {
        SecureSessionManager.get(ctx).clearSession()
        purgeLegacyPlaintextSession(ctx)
        LocalCache.clearAll(ctx)
    }

    /** Ensures no legacy unencrypted JWT or user fields remain in ordinary SharedPreferences. */
    fun purgeLegacyPlaintextSession(ctx: Context) {
        val sp = p(ctx)
        if (sp.contains("jwt_token") || sp.contains("user_id")) {
            sp.edit()
                .remove("jwt_token")
                .remove("user_id")
                .remove("user_role")
                .remove("user_name")
                .remove("user_username")
                .remove("user_email")
                .remove("user_phone")
                .remove("user_phone_verified")
                .remove("user_country")
                .remove("user_lang")
                .remove("user_clinic_id")
                .apply()
        }
    }

    fun selectedCountryCode(ctx: Context): String =
        p(ctx).getString("selected_country", "UZ") ?: "UZ"

    fun selectedLocationId(ctx: Context): String =
        p(ctx).getString("selected_location_id", "loc-uz-qarshi-central") ?: "loc-uz-qarshi-central"

    fun saveSelectedLocation(ctx: Context, countryCode: String, locationId: String) {
        p(ctx).edit()
            .putString("selected_country", countryCode.uppercase())
            .putString("selected_location_id", locationId)
            .apply()
    }

    fun cachedCatalogJson(ctx: Context): String? = p(ctx).getString("geo_catalog_json", null)

    fun saveCatalogJson(ctx: Context, rawJson: String) {
        p(ctx).edit().putString("geo_catalog_json", rawJson).apply()
    }

    fun recentDoctorIds(ctx: Context): List<String> {
        val raw = p(ctx).getString("recent_doctors", "") ?: ""
        return raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun pushRecentDoctor(ctx: Context, doctorId: String) {
        val list = recentDoctorIds(ctx).toMutableList()
        list.remove(doctorId)
        list.add(0, doctorId)
        p(ctx).edit().putString("recent_doctors", list.take(5).joinToString(",")).apply()
    }

    fun applySaved(ctx: Context) {
        AppCompatDelegate.setDefaultNightMode(themeMode(ctx))
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language(ctx)))
    }
}
