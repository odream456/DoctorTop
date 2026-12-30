package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicFilter
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.LocalCache
import com.doktortop.app.demo.DemoNetworkPolicy
import com.doktortop.app.ui.PlaceAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.NavHelper
import com.doktortop.app.util.PinFactory
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import kotlin.math.floor

/**
 * DoctorTop 4.0 — Smart Healthcare Discovery & Map.
 * Features debounced search, combined filters, zoom-aware marker clustering,
 * synchronized Map/List toggle, expandable Clinic Preview Sheet with Clinic Pulse,
 * offline-aware caching, and unified bottom navigation.
 */
class MapActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_OPEN_NOW = "open_now"
    }

    private lateinit var map: MapView
    private lateinit var mapContainer: View
    private lateinit var listContainer: View
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: PlaceAdapter
    private lateinit var etSearch: EditText
    private lateinit var chipOpenNow: Chip
    private lateinit var chipAvailDocs: Chip
    private lateinit var chipWorking: Chip
    private lateinit var chipVerified: Chip
    private lateinit var tvHint: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var progress: ProgressBar
    private lateinit var previewSheet: View
    private lateinit var tvPreviewName: TextView
    private lateinit var tvPreviewAddress: TextView
    private lateinit var tvPreviewPulse: TextView

    private var stream: RealtimeStream? = null
    private val debounceHandler = Handler(Looper.getMainLooper())
    private var debounceRunnable: Runnable? = null

    private var shownClinics: List<Clinic> = emptyList()
    private var selectedClinic: Clinic? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_map)
        NavHelper.bind(this, NavHelper.Tab.MAP)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        mapContainer = findViewById(R.id.mapContainer)
        listContainer = findViewById(R.id.listContainer)
        tvHint = findViewById(R.id.tvMapHint)
        tvEmpty = findViewById(R.id.tvMapEmpty)
        progress = findViewById(R.id.progressMap)
        etSearch = findViewById(R.id.etMapSearch)
        chipOpenNow = findViewById(R.id.chipOpenNow)
        chipAvailDocs = findViewById(R.id.chipAvailDocs)
        chipWorking = findViewById(R.id.chipMapWorking)
        chipVerified = findViewById(R.id.chipVerifiedOnly)
        recycler = findViewById(R.id.recyclerPlaces)

        previewSheet = findViewById(R.id.clinicPreviewSheet)
        tvPreviewName = findViewById(R.id.tvPreviewName)
        tvPreviewAddress = findViewById(R.id.tvPreviewAddress)
        tvPreviewPulse = findViewById(R.id.tvPreviewPulse)

        findViewById<TextView>(R.id.tvPreviewClose).setOnClickListener {
            previewSheet.visibility = View.GONE
            selectedClinic = null
        }
        findViewById<MaterialButton>(R.id.btnPreviewViewClinic).setOnClickListener {
            val c = selectedClinic ?: return@setOnClickListener
            openClinicDetail(c)
        }
        findViewById<MaterialButton>(R.id.btnPreviewDirections).setOnClickListener {
            val c = selectedClinic ?: return@setOnClickListener
            Geo.openRoute(this, c.latitude, c.longitude)
        }

        if (intent.getBooleanExtra(EXTRA_OPEN_NOW, false)) {
            chipOpenNow.isChecked = true
        }

        map = findViewById(R.id.map)
        map.setUseDataConnection(DemoNetworkPolicy.isRemoteAllowed())
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
        map.controller.setZoom(13.5)
        map.controller.setCenter(GeoPoint(UserLocation.lat, UserLocation.lng))
        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean = false
            override fun onZoom(event: ZoomEvent?): Boolean {
                drawPins()
                return false
            }
        })

        adapter = PlaceAdapter(
            emptyList(),
            onSelect = { index ->
                val c = shownClinics.getOrNull(index) ?: return@PlaceAdapter
                openClinicDetail(c)
            },
            onDoctors = { clinic -> openClinicDetail(clinic) },
            onDirections = { clinic -> Geo.openRoute(this, clinic.latitude, clinic.longitude) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<MaterialButtonToggleGroup>(R.id.toggleMapList)
            .addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (!isChecked) return@addOnButtonCheckedListener
                val showList = checkedId == R.id.btnViewList
                mapContainer.visibility = if (showList) View.GONE else View.VISIBLE
                listContainer.visibility = if (showList) View.VISIBLE else View.GONE
            }

        val onFilterChange = { _: Any?, _: Boolean -> loadClinics(true) }
        chipOpenNow.setOnCheckedChangeListener(onFilterChange)
        chipAvailDocs.setOnCheckedChangeListener(onFilterChange)
        chipWorking.setOnCheckedChangeListener(onFilterChange)
        chipVerified.setOnCheckedChangeListener(onFilterChange)

        findViewById<Chip>(R.id.chipResetFilters).setOnClickListener {
            etSearch.setText("")
            chipOpenNow.isChecked = false
            chipAvailDocs.isChecked = false
            chipWorking.isChecked = false
            chipVerified.isChecked = false
            loadClinics(true)
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                debounceRunnable?.let { debounceHandler.removeCallbacks(it) }
                debounceRunnable = Runnable { loadClinics(true) }
                debounceHandler.postDelayed(debounceRunnable!!, 320L)
            }
        })

        stream = RealtimeStream(this, onEvent = { loadClinics(false) })
    }

    override fun onResume() {
        super.onResume()
        NavHelper.bind(this, NavHelper.Tab.MAP)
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
        debounceRunnable?.let { debounceHandler.removeCallbacks(it) }
        map.onDetach()
        super.onDestroy()
    }

    private fun currentFilter() = ClinicFilter(
        query = etSearch.text.toString().trim(),
        countryCode = UserLocation.countryCode,
        openNow = chipOpenNow.isChecked,
        availableDoctors = chipAvailDocs.isChecked,
        acceptingWalkIns = chipWorking.isChecked,
        verifiedOnly = chipVerified.isChecked
    )

    private fun loadClinics(fit: Boolean) {
        progress.visibility = View.VISIBLE
        val filter = currentFilter()
        ApiClient.listClinicsFiltered(this, filter, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listClinicsFiltered
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    tvHint.visibility = View.GONE
                    shownClinics = res.data
                    bindData(fit)
                }
                is ApiResult.Err -> {
                    val cached = LocalCache.loadCachedClinics(this)
                    if (cached != null) {
                        tvHint.text = getString(R.string.offline_cached_banner, UiHelper.formatTime(cached.syncedAt))
                        tvHint.visibility = View.VISIBLE
                        shownClinics = filterLocally(cached.data, filter)
                        bindData(fit)
                    } else {
                        tvHint.text = getString(R.string.network_error_banner, res.message)
                        tvHint.visibility = View.VISIBLE
                        shownClinics = emptyList()
                        bindData(false)
                    }
                }
            }
        }
    }

    private fun filterLocally(list: List<Clinic>, f: ClinicFilter): List<Clinic> {
        val q = f.query.lowercase()
        return list.filter { c ->
            if (q.isNotBlank() && !("${c.name} ${c.address} ${c.city} ${c.district ?: ""}").lowercase().contains(q)) return@filter false
            if (f.openNow && c.clinicStatus != ClinicStatus.OPEN) return@filter false
            if (f.availableDoctors && c.verifiedOnSiteCount <= 0) return@filter false
            if (f.acceptingWalkIns && c.acceptingWalkInsCount <= 0) return@filter false
            if (f.verifiedOnly && c.verifiedStatus != "VERIFIED") return@filter false
            true
        }
    }

    private fun bindData(fit: Boolean) {
        adapter.submit(shownClinics)
        tvEmpty.visibility = if (shownClinics.isEmpty()) View.VISIBLE else View.GONE
        drawPins()
        if (fit) map.post { fitMap() }
    }

    private fun drawPins() {
        map.overlays.clear()

        // Only plot clinics that have real non-zero coordinates
        val validClinics = shownClinics.filter { it.latitude != 0.0 || it.longitude != 0.0 }
        val zoom = map.zoomLevelDouble

        if (zoom < 13.0 && validClinics.size > 3) {
            // Zoom-aware grid spatial clustering
            val cellDeg = if (zoom < 10.0) 0.25 else 0.03
            val buckets = LinkedHashMap<String, MutableList<Clinic>>()
            for (c in validClinics) {
                val key = "${floor(c.latitude / cellDeg).toInt()}_${floor(c.longitude / cellDeg).toInt()}"
                buckets.getOrPut(key) { ArrayList() }.add(c)
            }
            for (group in buckets.values) {
                if (group.size == 1) {
                    addClinicMarker(group.first())
                } else {
                    val avgLat = group.map { it.latitude }.average()
                    val avgLng = group.map { it.longitude }.average()
                    val anyWalkIn = group.any { it.acceptingWalkInsCount > 0 }
                    val anyOpen = group.any { it.clinicStatus == ClinicStatus.OPEN }
                    val m = Marker(map).apply {
                        position = GeoPoint(avgLat, avgLng)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = PinFactory.create(this@MapActivity, group.size, anyWalkIn, anyOpen)
                        title = getString(R.string.map_cluster_label, group.size)
                        setOnMarkerClickListener { _, _ ->
                            map.controller.animateTo(GeoPoint(avgLat, avgLng))
                            map.controller.setZoom((zoom + 2.0).coerceAtMost(15.5))
                            true
                        }
                    }
                    map.overlays.add(m)
                }
            }
        } else {
            for (c in validClinics) addClinicMarker(c)
        }

        val you = Marker(map).apply {
            position = GeoPoint(UserLocation.lat, UserLocation.lng)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = ContextCompat.getDrawable(this@MapActivity, R.drawable.ic_user_dot)
            title = getString(R.string.map_you)
        }
        map.overlays.add(you)
        map.invalidate()
    }

    private fun addClinicMarker(c: Clinic) {
        val m = Marker(map).apply {
            position = GeoPoint(c.latitude, c.longitude)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = PinFactory.create(
                this@MapActivity,
                c.acceptingWalkInsCount.coerceAtLeast(c.totalDoctors),
                c.acceptingWalkInsCount > 0,
                c.clinicStatus == ClinicStatus.OPEN
            )
            title = c.name
            setOnMarkerClickListener { _, _ ->
                showPreview(c)
                true
            }
        }
        map.overlays.add(m)
    }

    private fun showPreview(c: Clinic) {
        selectedClinic = c
        val dist = c.distanceKm?.let { " · ${Geo.formatKm(it)}" } ?: ""
        tvPreviewName.text = "${c.name}$dist"
        tvPreviewAddress.text = c.address
        tvPreviewPulse.text = UiHelper.pulseSummaryLines(this, c.effectivePulse())
        previewSheet.visibility = View.VISIBLE
        map.controller.animateTo(GeoPoint(c.latitude, c.longitude))
    }

    private fun openClinicDetail(c: Clinic) {
        startActivity(Intent(this, ClinicDetailActivity::class.java).putExtra(ClinicDetailActivity.EXTRA_CLINIC_ID, c.id))
    }

    private fun fitMap() {
        val points = ArrayList<GeoPoint>()
        for (c in shownClinics) {
            if (c.latitude != 0.0 || c.longitude != 0.0) points.add(GeoPoint(c.latitude, c.longitude))
        }
        points.add(GeoPoint(UserLocation.lat, UserLocation.lng))
        if (points.size < 2) {
            map.controller.setZoom(14.0)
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
