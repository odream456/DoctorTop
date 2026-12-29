package com.doktortop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.DoctorFilter
import com.doktortop.app.data.DoctorProfile
import com.doktortop.app.data.Role
import com.doktortop.app.data.SearchState
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.ui.DoctorAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.LocationHelper
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * Screen A — Patient Home.
 * Headline: "Find a doctor who's ready to see you."
 * Supports search, location selector (manual or opt-in GPS), active Go-Ready status,
 * nearby verified doctors, recently viewed doctors, and unobstructed Emergency 103 access.
 */
class MainActivity : AppCompatActivity() {

    private var stream: RealtimeStream? = null
    private lateinit var tvDemoBanner: TextView
    private lateinit var tvLocationSelector: TextView
    private lateinit var tvLiveStatus: TextView
    private lateinit var tvOfflineBanner: TextView
    private lateinit var progressHome: ProgressBar
    private lateinit var nearbyContainer: LinearLayout
    private lateinit var tvRecentHeader: TextView
    private lateinit var recentContainer: LinearLayout
    private lateinit var activeVisitCard: View
    private lateinit var tvActiveVisitBadge: TextView
    private lateinit var tvActiveVisitTitle: TextView
    private lateinit var tvActiveVisitSub: TextView
    private lateinit var etSearch: EditText

    private var activeVisit: VisitRequest? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val me = AppPrefs.currentUser(this)
        if (me == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        if (me.role == Role.DOCTOR) {
            startActivity(Intent(this, DoctorDashboardActivity::class.java))
            finish()
            return
        }
        if (me.role == Role.CLINIC_ADMIN || me.role == Role.SUPER_ADMIN) {
            startActivity(Intent(this, AdminActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_main)

        tvDemoBanner = findViewById(R.id.tvDemoBanner)
        tvLocationSelector = findViewById(R.id.tvLocationSelector)
        tvLiveStatus = findViewById(R.id.tvLiveStatus)
        tvOfflineBanner = findViewById(R.id.tvOfflineBanner)
        progressHome = findViewById(R.id.progressHome)
        nearbyContainer = findViewById(R.id.nearbyContainer)
        tvRecentHeader = findViewById(R.id.tvRecentHeader)
        recentContainer = findViewById(R.id.recentContainer)
        activeVisitCard = findViewById(R.id.activeVisitCard)
        tvActiveVisitBadge = findViewById(R.id.tvActiveVisitBadge)
        tvActiveVisitTitle = findViewById(R.id.tvActiveVisitTitle)
        tvActiveVisitSub = findViewById(R.id.tvActiveVisitSub)
        etSearch = findViewById(R.id.etHomeSearch)

        // Use last-known GPS silently ONLY if permission was already granted; never nag on launch!
        if (LocationHelper.hasPermission(this)) {
            LocationHelper.lastKnown(this)?.let { UserLocation.setGps(it) }
        }

        tvLocationSelector.setOnClickListener {
            UiHelper.showLocationSelectorDialog(this) {
                bindLocation()
                loadHomeData()
            }
        }

        val triggerSearch = {
            SearchState.filter = DoctorFilter(
                query = etSearch.text.toString().trim(),
                countryCode = UserLocation.countryCode
            )
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnHomeSearchGo).setOnClickListener { triggerSearch() }
        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                triggerSearch(); true
            } else false
        }

        findViewById<MaterialButton>(R.id.btnFindAvailable).setOnClickListener {
            SearchState.filter = DoctorFilter(availableNow = true, countryCode = UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnQuickAvailableNow).setOnClickListener {
            SearchState.filter = DoctorFilter(acceptingWalkIns = true, countryCode = UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnQuickMap).setOnClickListener {
            SearchState.reset(UserLocation.countryCode)
            startActivity(Intent(this, MapActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnBrowseSpecialties).setOnClickListener {
            startActivity(Intent(this, CheckerActivity::class.java))
        }
        findViewById<TextView>(R.id.tvSeeAllNearby).setOnClickListener {
            SearchState.reset(UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<TextView>(R.id.tvAccount).setOnClickListener {
            startActivity(Intent(this, AccountActivity::class.java))
        }
        findViewById<View>(R.id.btnEmergency).setOnClickListener {
            UiHelper.openEmergencyDialog(this)
        }
        activeVisitCard.setOnClickListener {
            val v = activeVisit ?: return@setOnClickListener
            if (v.status == VisitStatus.ACCEPTED || v.status == VisitStatus.ARRIVED) {
                startActivity(Intent(this, VisitPassActivity::class.java).putExtra(VisitPassActivity.EXTRA_VISIT_ID, v.id))
            } else {
                startActivity(Intent(this, ConfirmVisitActivity::class.java).putExtra(ConfirmVisitActivity.EXTRA_VISIT_ID, v.id))
            }
        }

        stream = RealtimeStream(
            context = this,
            onEvent = { loadHomeData() },
            onConnectionChanged = { connected ->
                tvLiveStatus.setText(if (connected) R.string.live_on else R.string.live_off)
            }
        )
    }

    override fun onResume() {
        super.onResume()
        bindLocation()
        tvDemoBanner.visibility = if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE
        loadHomeData()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun bindLocation() {
        tvLocationSelector.text = if (UserLocation.isReal) {
            "📍 ${getString(R.string.location_gps_active)} (${UserLocation.countryCode}) ▾"
        } else {
            "📍 ${UserLocation.label.ifBlank { UserLocation.countryCode }} ▾"
        }
        findViewById<TextView>(R.id.tvEmergencyTitle).text = UiHelper.emergencyButtonLabel(this)
    }

    private fun loadHomeData() {
        progressHome.visibility = View.VISIBLE
        ApiClient.listDoctors(this, DoctorFilter(countryCode = UserLocation.countryCode), UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listDoctors
            progressHome.visibility = View.GONE
            tvDemoBanner.visibility = if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    tvOfflineBanner.visibility = View.GONE
                    renderNearbyAndRecent(res.data)
                }
                is ApiResult.Err -> {
                    tvOfflineBanner.text = getString(R.string.network_error_banner, res.message)
                    tvOfflineBanner.visibility = View.VISIBLE
                }
            }
        }

        ApiClient.listVisitRequests(this) { res ->
            if (isFinishing || isDestroyed) return@listVisitRequests
            when (res) {
                is ApiResult.Ok -> {
                    val active = res.data.firstOrNull {
                        it.status in setOf(VisitStatus.PENDING, VisitStatus.ACCEPTED, VisitStatus.ALTERNATIVE_TIME, VisitStatus.ARRIVED)
                    }
                    activeVisit = active
                    renderActiveVisit(active)
                }
                is ApiResult.Err -> {
                    if (res.httpStatus == 401) {
                        UiHelper.logout(this)
                    }
                }
            }
        }
    }

    private fun renderActiveVisit(visit: VisitRequest?) {
        if (visit == null) {
            activeVisitCard.visibility = View.GONE
            return
        }
        activeVisitCard.visibility = View.VISIBLE
        tvActiveVisitBadge.text = "${visit.confirmationRef} · ${UiHelper.visitStatusLabel(this, visit.status)}"
        tvActiveVisitTitle.text = "${visit.doctorName} — ${visit.clinicName}"
        val win = UiHelper.formatWindow(
            visit.acceptedArrivalStart ?: visit.requestedArrivalStart,
            visit.acceptedArrivalEnd ?: visit.requestedArrivalEnd,
            visit.clinicTimezone
        )
        tvActiveVisitSub.text = getString(R.string.visit_window_line, win, UiHelper.formatTime(visit.expiresAt, visit.clinicTimezone))
    }

    private fun renderNearbyAndRecent(doctors: List<DoctorProfile>) {
        nearbyContainer.removeAllViews()
        val topNearby = doctors.take(3)
        for (doc in topNearby) {
            inflateDoctorCard(nearbyContainer, doc)
        }

        recentContainer.removeAllViews()
        val recentIds = AppPrefs.recentDoctorIds(this)
        val recentDocs = recentIds.mapNotNull { id -> doctors.find { it.id == id } }
        tvRecentHeader.visibility = if (recentDocs.isEmpty()) View.GONE else View.VISIBLE
        for (doc in recentDocs) {
            inflateDoctorCard(recentContainer, doc)
        }
    }

    private fun inflateDoctorCard(parent: LinearLayout, doc: DoctorProfile) {
        val v = LayoutInflater.from(this).inflate(R.layout.item_doctor, parent, false)
        DoctorAdapter.VH(v).bind(
            doc,
            onClick = { openProfile(it) },
            onDirections = { Geo.openRoute(this, it.clinic.latitude, it.clinic.longitude) },
            onConfirm = { openConfirm(it) }
        )
        parent.addView(v)
    }

    private fun openProfile(doc: DoctorProfile) {
        AppPrefs.pushRecentDoctor(this, doc.id)
        startActivity(Intent(this, DoctorDetailActivity::class.java).putExtra(DoctorDetailActivity.EXTRA_ID, doc.id))
    }

    private fun openConfirm(doc: DoctorProfile) {
        startActivity(Intent(this, ConfirmVisitActivity::class.java).putExtra(ConfirmVisitActivity.EXTRA_DOCTOR_ID, doc.id))
    }
}
