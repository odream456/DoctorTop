package com.doktortop.app.data

import android.content.Context
import org.json.JSONObject

/**
 * Dynamic country, location, and emergency contact catalog loaded from /api/geo/catalog.
 * Adding a new country or city on the server automatically appears in the Android app
 * with zero client code changes. Includes a minimal safe offline fallback for the default DEMO location.
 */
object GeoCatalogStore {
    @Volatile
    private var catalog: GeoCatalog? = null

    private fun fallbackCatalog(): GeoCatalog = GeoCatalog(
        demoMode = true,
        defaultDemoLocationId = "loc-uz-qarshi-central",
        countries = listOf(
            CountryInfo(
                code = "UZ",
                names = mapOf("en" to "Uzbekistan", "uz" to "O'zbekiston", "ru" to "Узбекистан"),
                callingCode = "+998",
                defaultCurrency = "UZS",
                defaultTimezone = "Asia/Tashkent",
                defaultLanguage = "uz",
                adminDivisionLabel = "Region",
                hasDistricts = true
            )
        ),
        locations = listOf(
            GeoLocation(
                id = "loc-uz-qarshi-central",
                countryCode = "UZ",
                regionName = "Qashqadaryo",
                cityName = "Qarshi",
                districtName = "Central Qarshi",
                latitude = 38.8606,
                longitude = 65.7891,
                timezone = "Asia/Tashkent",
                isDefaultDemo = true
            )
        ),
        emergencyContacts = listOf(
            EmergencyContact(
                id = "emg-uz-amb-offline",
                countryCode = "UZ",
                regionName = null,
                category = "AMBULANCE",
                phoneNumber = "103",
                instructions = mapOf(
                    "en" to "For medical emergencies in Uzbekistan, call 103 (Ambulance) immediately.",
                    "uz" to "O'zbekistonda shoshilinch tibbiy holatda darhol 103 ga qo'ng'iroq qiling.",
                    "ru" to "При неотложном состоянии в Узбекистане немедленно звоните 103."
                ),
                sourceName = "Ministry of Health of the Republic of Uzbekistan",
                verifiedAt = "2026-01-01",
                verificationStatus = "VERIFIED_PUBLIC_SOURCE"
            )
        )
    )

    fun current(ctx: Context): GeoCatalog {
        catalog?.let { return it }
        val cached = AppPrefs.cachedCatalogJson(ctx)
        if (!cached.isNullOrBlank()) {
            try {
                val parsed = ApiClient.parseGeoCatalog(JSONObject(cached))
                catalog = parsed
                return parsed
            } catch (_: Exception) {
            }
        }
        return fallbackCatalog()
    }

    fun update(ctx: Context, newCatalog: GeoCatalog, rawJson: String) {
        catalog = newCatalog
        AppPrefs.saveCatalogJson(ctx, rawJson)
        AppPrefs.setDemoMode(ctx, newCatalog.demoMode)
    }

    fun refreshAsync(ctx: Context, onDone: (GeoCatalog) -> Unit = {}) {
        ApiClient.fetchGeoCatalog(ctx) { res ->
            if (res is ApiResult.Ok) onDone(res.data)
            else onDone(current(ctx))
        }
    }

    fun countryByCode(ctx: Context, code: String): CountryInfo? =
        current(ctx).countries.find { it.code.equals(code, ignoreCase = true) }

    fun locationsForCountry(ctx: Context, countryCode: String): List<GeoLocation> =
        current(ctx).locations.filter { it.countryCode.equals(countryCode, ignoreCase = true) }

    fun selectedLocation(ctx: Context): GeoLocation {
        val cat = current(ctx)
        val savedId = AppPrefs.selectedLocationId(ctx)
        return cat.locations.find { it.id == savedId }
            ?: cat.locations.find { it.isDefaultDemo }
            ?: cat.locations.firstOrNull()
            ?: fallbackCatalog().locations.first()
    }

    /** Returns ONLY verified emergency contacts configured for the specified country. Never guesses or falls back to another country's number! */
    fun emergencyForCountry(ctx: Context, countryCode: String): List<EmergencyContact> =
        current(ctx).emergencyContacts.filter {
            it.countryCode.equals(countryCode, ignoreCase = true) &&
                it.verificationStatus == "VERIFIED_PUBLIC_SOURCE"
        }
}
