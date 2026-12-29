package com.doktortop.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.DoctorFilter
import com.doktortop.app.data.SearchState
import com.doktortop.app.ui.PlaceAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.PinFactory
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.chip.Chip
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/**
 * Screen F — Map & Directions.
 * Displays Qarshi/Qashqadaryo clinics on OpenStreetMap with separate Open / Verified On-site / Walk-in info,
 * estimated travel time, and turn-by-turn Google Maps directions. Works gracefully without GPS permission.
 */
class MapActivity : AppCompatActivity() {

    private lateinit var map: MapView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: PlaceAdapter
    private lateinit var chipWorking: Chip
    private lateinit var tvHint: TextView
    private var stream: RealtimeStream? = null

    private var allClinics: List<Clinic> = emptyList()
    private var shownClinics: List<Clinic> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        tvHint = findViewById(R.id.tvMapHint)
        chipWorking = findViewById(R.id.chipMapWorking)
        recycler = findViewById(R.id.recyclerPlaces)

        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
        map.controller.setZoom(14.0)
        map.controller.setCenter(GeoPoint(UserLocation.lat, UserLocation.lng))

        adapter = PlaceAdapter(
            emptyList(),
            onSelect = { index -> select(index) },
            onDoctors = { clinic ->
                SearchState.filter = DoctorFilter(clinicId = clinic.id, acceptingWalkIns = chipWorking.isChecked)
                startActivity(Intent(this, DoctorsActivity::class.java))
            },
            onDirections = { clinic -> Geo.openRoute(this, clinic.latitude, clinic.longitude) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        chipWorking.setOnCheckedChangeListener { _, _ -> applyFilter(true) }
        tvHint.visibility = if (isOnline()) View.GONE else View.VISIBLE

        stream = RealtimeStream(this, onEvent = { loadClinics(false) })
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        loadClinics(true)
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        map.onDetach()
        super.onDestroy()
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun loadClinics(fit: Boolean) {
        ApiClient.listClinics(this, UserLocation.countryCode, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listClinics
            when (res) {
                is ApiResult.Ok -> {
                    allClinics = res.data
                    applyFilter(fit)
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }

    private fun applyFilter(fit: Boolean) {
        shownClinics = if (chipWorking.isChecked) {
            allClinics.filter { it.acceptingWalkInsCount > 0 }
        } else {
            allClinics
        }
        adapter.submit(shownClinics)
        drawPins()
        if (fit) map.post { fitMap() }
    }

    private fun drawPins() {
        map.overlays.clear()
        for ((index, c) in shownClinics.withIndex()) {
            val m = Marker(map)
            m.position = GeoPoint(c.latitude, c.longitude)
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            m.icon = PinFactory.create(
                this,
                c.acceptingWalkInsCount.coerceAtLeast(c.totalDoctors),
                c.acceptingWalkInsCount > 0,
                c.clinicStatus == ClinicStatus.OPEN
            )
            m.title = c.name
            m.setOnMarkerClickListener { _, _ ->
                select(index)
                true
            }
            map.overlays.add(m)
        }

        val you = Marker(map)
        you.position = GeoPoint(UserLocation.lat, UserLocation.lng)
        you.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        you.icon = ContextCompat.getDrawable(this, R.drawable.ic_user_dot)
        you.title = getString(R.string.map_you)
        map.overlays.add(you)
        map.invalidate()
    }

    private fun select(index: Int) {
        if (index < 0 || index >= shownClinics.size) return
        val c = shownClinics[index]
        adapter.selected = index
        adapter.notifyDataSetChanged()
        recycler.scrollToPosition(index)
        map.controller.animateTo(GeoPoint(c.latitude, c.longitude))
    }

    private fun fitMap() {
        val points = ArrayList<GeoPoint>()
        for (c in shownClinics) points.add(GeoPoint(c.latitude, c.longitude))
        points.add(GeoPoint(UserLocation.lat, UserLocation.lng))
        if (points.size < 2) {
            map.controller.setZoom(14.5)
            map.controller.setCenter(points.first())
            return
        }
        try {
            val box = BoundingBox.fromGeoPoints(points).increaseByScale(1.35f)
            map.zoomToBoundingBox(box, false)
        } catch (_: Exception) {
            map.controller.setZoom(13.0)
            map.controller.setCenter(points[0])
        }
    }
}
