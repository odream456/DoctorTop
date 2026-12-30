package com.doktortop.app.data

import android.content.Context
import com.doktortop.app.demo.DemoModeManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Intelligent Offline-Aware Cache for DoctorTop 4.0.
 * Stores previously retrieved clinics, doctors, visits, and saved clinics with exact
 * synchronization timestamps so offline views remain honest and never claim cached
 * operational availability is live.
 * Strictly refuses to expose production-derived cached data while Demo Mode is active.
 */
object LocalCache {
    private const val FILE = "doctortop_offline_cache_v4"

    private fun p(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    data class Snapshot<T>(val data: T, val syncedAt: Long)

    fun saveRaw(ctx: Context, key: String, rawJson: String, now: Long = System.currentTimeMillis()) {
        if (!DemoModeManager.shouldAllowProductionCache()) return
        p(ctx).edit()
            .putString("data_$key", rawJson)
            .putLong("ts_$key", now)
            .apply()
    }

    fun readRaw(ctx: Context, key: String): Snapshot<String>? {
        if (!DemoModeManager.shouldAllowProductionCache()) return null
        val sp = p(ctx)
        val raw = sp.getString("data_$key", null) ?: return null
        val ts = sp.getLong("ts_$key", 0L)
        if (ts <= 0L) return null
        return Snapshot(raw, ts)
    }

    fun lastSyncedAt(ctx: Context, key: String): Long = p(ctx).getLong("ts_$key", 0L)

    fun clearAll(ctx: Context) {
        p(ctx).edit().clear().apply()
    }

    fun loadCachedClinics(ctx: Context): Snapshot<List<Clinic>>? {
        val snap = readRaw(ctx, "clinics") ?: return null
        return try {
            val root = JSONObject(snap.data)
            val arr = root.optJSONArray("clinics") ?: JSONArray()
            val list = ArrayList<Clinic>(arr.length())
            for (i in 0 until arr.length()) {
                val c = ApiClient.parseClinicPublic(arr.getJSONObject(i))
                // Mark cached pulse explicitly OFFLINE so cached data is never presented as live
                val offlinePulse = c.effectivePulse().copy(freshness = Freshness.OFFLINE)
                list.add(c.copy(clinicPulse = offlinePulse))
            }
            Snapshot(list, snap.syncedAt)
        } catch (_: Exception) {
            null
        }
    }

    fun loadCachedDoctors(ctx: Context): Snapshot<List<DoctorProfile>>? {
        val snap = readRaw(ctx, "doctors") ?: return null
        return try {
            val root = JSONObject(snap.data)
            val arr = root.optJSONArray("doctors") ?: JSONArray()
            val list = ArrayList<DoctorProfile>(arr.length())
            for (i in 0 until arr.length()) {
                val d = ApiClient.parseDoctorPublic(arr.getJSONObject(i))
                val offlineAv = d.availability.copy(freshness = Freshness.OFFLINE)
                list.add(d.copy(availability = offlineAv))
            }
            Snapshot(list, snap.syncedAt)
        } catch (_: Exception) {
            null
        }
    }

    fun loadCachedVisits(ctx: Context): Snapshot<List<VisitRequest>>? {
        val snap = readRaw(ctx, "visits") ?: return null
        return try {
            val root = JSONObject(snap.data)
            val arr = root.optJSONArray("visitRequests") ?: JSONArray()
            val list = ArrayList<VisitRequest>(arr.length())
            for (i in 0 until arr.length()) {
                list.add(ApiClient.parseVisitPublic(arr.getJSONObject(i)))
            }
            Snapshot(list, snap.syncedAt)
        } catch (_: Exception) {
            null
        }
    }
}
