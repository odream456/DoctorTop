package com.doktortop.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.doktortop.app.R
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.GeoCatalogStore
import com.doktortop.app.data.GeoLocation
import com.doktortop.app.data.Rules
import java.util.Locale

object Geo {
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double =
        Rules.distanceMeters(lat1, lon1, lat2, lon2) / 1000.0

    fun format1(value: Double): String = IntlFormat.formatDecimal(value, 1, Locale.getDefault())
    fun format5(value: Double): String = IntlFormat.formatDecimal(value, 5, Locale.getDefault())
    fun formatKm(km: Double): String = "${format1(km)} km"

    fun openRoute(context: Context, lat: Double, lng: Double) {
        val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.maps_not_found, Toast.LENGTH_SHORT).show()
        }
    }

    fun openPoint(context: Context, lat: Double, lng: Double) {
        val uri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$lat,$lng")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.maps_not_found, Toast.LENGTH_SHORT).show()
        }
    }
}

/**
 * Country-independent current user location state.
 * Loaded dynamically from GeoCatalogStore (defaulting to configured demo location if none selected).
 * Supports optional one-shot GPS or manual Country -> City/Location selection without continuous tracking.
 */
object UserLocation {
    var countryCode: String = "UZ"
    var locationId: String = "loc-uz-qarshi-central"
    var lat: Double = 38.8606
    var lng: Double = 65.7891
    var timezone: String = "Asia/Tashkent"
    var isReal: Boolean = false
    var label: String = ""

    fun loadSavedLocation(context: Context) {
        val loc = GeoCatalogStore.selectedLocation(context)
        countryCode = loc.countryCode
        locationId = loc.id
        timezone = loc.timezone
        if (!isReal) {
            lat = loc.latitude
            lng = loc.longitude
            label = loc.displayLabel()
        }
    }

    fun setManualLocation(context: Context, loc: GeoLocation) {
        AppPrefs.saveSelectedLocation(context, loc.countryCode, loc.id)
        countryCode = loc.countryCode
        locationId = loc.id
        lat = loc.latitude
        lng = loc.longitude
        timezone = loc.timezone
        label = loc.displayLabel()
        isReal = false
    }

    fun setGps(location: Location) {
        lat = location.latitude
        lng = location.longitude
        isReal = true
    }
}

object LocationHelper {
    fun hasFine(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasPermission(context: Context): Boolean =
        hasFine(context) ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun allowedProviders(context: Context, lm: LocationManager): List<String> {
        val all = ArrayList<String>()
        if (hasFine(context)) all.add(LocationManager.GPS_PROVIDER)
        all.add(LocationManager.NETWORK_PROVIDER)
        return all.filter {
            try { lm.isProviderEnabled(it) } catch (_: Exception) { false }
        }
    }

    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        var best: Location? = null
        for (provider in allowedProviders(context, lm)) {
            val l = try { lm.getLastKnownLocation(provider) } catch (_: SecurityException) { null } ?: continue
            val current = best
            if (current == null || l.accuracy < current.accuracy) best = l
        }
        return best
    }

    @SuppressLint("MissingPermission")
    fun requestFresh(context: Context, onResult: (Location?) -> Unit) {
        if (!hasPermission(context)) {
            onResult(null)
            return
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = allowedProviders(context, lm)
        if (providers.isEmpty()) {
            onResult(lastKnown(context))
            return
        }

        val handler = Handler(Looper.getMainLooper())
        var done = false
        var listener: LocationListener? = null

        fun complete(loc: Location?) {
            if (done) return
            done = true
            listener?.let { try { lm.removeUpdates(it) } catch (_: Exception) {} }
            handler.removeCallbacksAndMessages(null)
            onResult(loc ?: lastKnown(context))
        }

        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) { complete(location) }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        }
        listener = l

        var started = 0
        for (p in providers) {
            try {
                lm.requestLocationUpdates(p, 0L, 0f, l, Looper.getMainLooper())
                started++
            } catch (_: Exception) {}
        }
        if (started == 0) {
            complete(null)
            return
        }
        handler.postDelayed({ complete(null) }, 10_000)
    }
}
