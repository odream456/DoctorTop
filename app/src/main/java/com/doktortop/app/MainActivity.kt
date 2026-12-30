package com.doktortop.app

import android.content.Intent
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
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicFilter
import com.doktortop.app.data.DoctorFilter
import com.doktortop.app.data.DoctorProfile
import com.doktortop.app.data.Freshness
import com.doktortop.app.data.LocalCache
import com.doktortop.app.data.Role
import com.doktortop.app.data.SearchState
import com.doktortop.app.data.VisitRequest
import com.doktortop.app.data.VisitStatus
import com.doktortop.app.demo.DemoEntryOrigin
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.ui.DoctorAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.LocationHelper
import com.doktortop.app.util.NavHelper
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton

/**
 * DoctorTop 4.0 — Home ("Before You Go").
 * Displays personalized greeting, unread notifications, discovery shortcuts,
 * active Go-Ready visits, live Clinic Pulse cards, saved clinics, nearby doctors,
 * offline-aware cached fallbacks, unobstructed Emergency access, and unified bottom nav.
 */
class MainActivity : AppCompatActivity() {

    private var stream: RealtimeStream? = null
    private lateinit var tvDemoBanner: TextView
    private lateinit var tvGreeting: TextView
    private lateinit var tvNotificationsBtn: TextView
    private lateinit var tvLocationSelector: TextView
    private lateinit var tvLiveStatus: TextView
    private lateinit var offlineBannerBox: View
    private lateinit var tvOfflineBanner: TextView
    private lateinit var progressHome: ProgressBar
    private lateinit var tvEmptyClinicsHome: TextView
    private lateinit var clinicPulseContainer: LinearLayout
    private lateinit var nearbyContainer: LinearLayout
    private lateinit var tvSavedHeader: TextView
    private lateinit var savedHomeContainer: LinearLayout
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

        if (DemoModeManager.isDemoMode(this)) {
            startActivity(Intent(this, InnovationCenterActivity::class.java))
            finish()
            return
        }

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
        NavHelper.bind(this, NavHelper.Tab.HOME)

        tvDemoBanner = findViewById(R.id.tvDemoBanner)
        tvGreeting = findViewById(R.id.tvGreeting)
        tvNotificationsBtn = findViewById(R.id.tvNotificationsBtn)
        tvLocationSelector = findViewById(R.id.tvLocationSelector)
        tvLiveStatus = findViewById(R.id.tvLiveStatus)
        offlineBannerBox = findViewById(R.id.offlineBannerBox)
        tvOfflineBanner = findViewById(R.id.tvOfflineBanner)
        progressHome = findViewById(R.id.progressHome)
        tvEmptyClinicsHome = findViewById(R.id.tvEmptyClinicsHome)
        clinicPulseContainer = findViewById(R.id.clinicPulseContainer)
        nearbyContainer = findViewById(R.id.nearbyContainer)
        tvSavedHeader = findViewById(R.id.tvSavedHeader)
        savedHomeContainer = findViewById(R.id.savedHomeContainer)
        tvRecentHeader = findViewById(R.id.tvRecentHeader)
        recentContainer = findViewById(R.id.recentContainer)
        activeVisitCard = findViewById(R.id.activeVisitCard)
        tvActiveVisitBadge = findViewById(R.id.tvActiveVisitBadge)
        tvActiveVisitTitle = findViewById(R.id.tvActiveVisitTitle)
        tvActiveVisitSub = findViewById(R.id.tvActiveVisitSub)
        etSearch = findViewById(R.id.etHomeSearch)

        val firstName = me.fullName.trim().substringBefore(" ").ifBlank { me.username }
        tvGreeting.text = getString(R.string.home_greeting, firstName)

        if (LocationHelper.hasPermission(this)) {
            LocationHelper.lastKnown(this)?.let { UserLocation.setGps(it) }
        }

        tvNotificationsBtn.setOnClickListener {
            startActivity(Intent(this, NotificationsActivity::class.java))
        }

        tvLocationSelector.setOnClickListener {
            UiHelper.showLocationSelectorDialog(this) {
                bindLocation()
                loadHomeData()
            }
        }

        findViewById<MaterialButton>(R.id.btnRetryHome).setOnClickListener { loadHomeData() }

        val triggerSearch = {
            val q = etSearch.text.toString().trim()
            SearchState.filter = DoctorFilter(query = q, countryCode = UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnHomeSearchGo).setOnClickListener { triggerSearch() }
        etSearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                triggerSearch(); true
            } else false
        }

        // 4 Discovery Shortcuts
        findViewById<MaterialButton>(R.id.btnShortcutNearbyClinics).setOnClickListener {
            startActivity(Intent(this, MapActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnShortcutAvailDocs).setOnClickListener {
            SearchState.filter = DoctorFilter(availableNow = true, countryCode = UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnShortcutOpenClinics).setOnClickListener {
            startActivity(Intent(this, MapActivity::class.java).putExtra(MapActivity.EXTRA_OPEN_NOW, true))
        }
        findViewById<MaterialButton>(R.id.btnShortcutWalkins).setOnClickListener {
            SearchState.filter = DoctorFilter(acceptingWalkIns = true, countryCode = UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnOpenInnovationCenter).setOnClickListener {
            DemoModeManager.enterDemoMode(this, DemoEntryOrigin.HOME)
            startActivity(Intent(this, InnovationCenterActivity::class.java))
        }

        findViewById<TextView>(R.id.tvSeeAllClinics).setOnClickListener {
            startActivity(Intent(this, MapActivity::class.java))
        }
        findViewById<TextView>(R.id.tvSeeAllNearby).setOnClickListener {
            SearchState.reset(UserLocation.countryCode)
            startActivity(Intent(this, DoctorsActivity::class.java))
        }
        findViewById<TextView>(R.id.tvAllVisitsLink).setOnClickListener {
            startActivity(Intent(this, MyVisitsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnBrowseSpecialties).setOnClickListener {
            startActivity(Intent(this, CheckerActivity::class.java))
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
        if (DemoModeManager.isDemoMode(this)) {
            startActivity(Intent(this, InnovationCenterActivity::class.java))
            return
        }
        NavHelper.bind(this, NavHelper.Tab.HOME)
        bindLocation()
        tvDemoBanner.visibility = if (AppPrefs.isDemoMode(this) || DemoModeManager.isDemoMode(this)) View.VISIBLE else View.GONE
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

        // 1. Clinic Pulse Feed
        ApiClient.listClinicsFiltered(
            this,
            ClinicFilter(countryCode = UserLocation.countryCode),
            UserLocation.lat,
            UserLocation.lng
        ) { res ->
            if (isFinishing || isDestroyed) return@listClinicsFiltered
            progressHome.visibility = View.GONE
            tvDemoBanner.visibility = if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    offlineBannerBox.visibility = View.GONE
                    renderClinicPulseFeed(res.data)
                }
                is ApiResult.Err -> {
                    val cached = LocalCache.loadCachedClinics(this)
                    if (cached != null && cached.data.isNotEmpty()) {
                        tvOfflineBanner.text = getString(R.string.offline_cached_banner, UiHelper.formatTime(cached.syncedAt))
                        offlineBannerBox.visibility = View.VISIBLE
                        renderClinicPulseFeed(cached.data)
                    } else {
                        tvOfflineBanner.text = getString(R.string.network_error_banner, res.message)
                        offlineBannerBox.visibility = View.VISIBLE
                        renderClinicPulseFeed(emptyList())
                    }
                }
            }
        }

        // 2. Nearby & Recently Viewed Doctors
        ApiClient.listDoctors(this, DoctorFilter(countryCode = UserLocation.countryCode), UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listDoctors
            when (res) {
                is ApiResult.Ok -> renderNearbyAndRecent(res.data)
                is ApiResult.Err -> {
                    LocalCache.loadCachedDoctors(this)?.let { renderNearbyAndRecent(it.data) }
                }
            }
        }

        // 3. Active Go-Ready Visits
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
                    } else {
                        LocalCache.loadCachedVisits(this)?.let { snap ->
                            val active = snap.data.firstOrNull {
                                it.status in setOf(VisitStatus.PENDING, VisitStatus.ACCEPTED, VisitStatus.ALTERNATIVE_TIME, VisitStatus.ARRIVED)
                            }
                            activeVisit = active
                            renderActiveVisit(active)
                        }
                    }
                }
            }
        }

        // 4. Saved Clinics Preview (4.0 endpoint, gracefully hidden if empty or 404)
        ApiClient.listSavedClinics(this, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listSavedClinics
            if (res is ApiResult.Ok && res.data.isNotEmpty()) {
                tvSavedHeader.visibility = View.VISIBLE
                savedHomeContainer.removeAllViews()
                for (c in res.data.take(2)) addClinicPulseCard(savedHomeContainer, c)
            } else {
                tvSavedHeader.visibility = View.GONE
                savedHomeContainer.removeAllViews()
            }
        }

        // 5. Unread Notification Badge (4.0 endpoint, graceful if 404)
        ApiClient.listNotifications(this) { res ->
            if (isFinishing || isDestroyed) return@listNotifications
            if (res is ApiResult.Ok && res.data.unreadCount > 0) {
                tvNotificationsBtn.text = "🔔 ${res.data.unreadCount}"
            } else {
                tvNotificationsBtn.text = "🔔"
            }
        }
    }

    private fun renderClinicPulseFeed(clinics: List<Clinic>) {
        clinicPulseContainer.removeAllViews()
        if (clinics.isEmpty()) {
            tvEmptyClinicsHome.visibility = View.VISIBLE
            return
        }
        tvEmptyClinicsHome.visibility = View.GONE
        for (c in clinics.take(3)) {
            addClinicPulseCard(clinicPulseContainer, c)
        }
    }

    private fun addClinicPulseCard(parent: LinearLayout, clinic: Clinic) {
        val pulse = clinic.effectivePulse()
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_card)
            val pad = UiHelper.dp(this@MainActivity, 14)
            setPadding(pad, pad, pad, pad)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = UiHelper.dp(this@MainActivity, 10)
            layoutParams = lp
            isClickable = true
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@MainActivity, ClinicDetailActivity::class.java).putExtra(ClinicDetailActivity.EXTRA_CLINIC_ID, clinic.id))
            }
        }

        val title = TextView(this).apply {
            val dist = clinic.distanceKm?.let { " · ${Geo.formatKm(it)}" } ?: ""
            text = "${clinic.name}$dist"
            setTextColor(getColor(R.color.text_primary))
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val addr = TextView(this).apply {
            text = clinic.address
            setTextColor(getColor(R.color.text_muted))
            textSize = 12f
        }
        val pulseView = TextView(this).apply {
            text = UiHelper.pulseSummaryLines(this@MainActivity, pulse)
            setTextColor(
                when (pulse.freshness) {
                    Freshness.FRESH -> getColor(R.color.status_green)
                    Freshness.STALE, Freshness.OFFLINE -> getColor(R.color.status_amber)
                    Freshness.UNKNOWN -> getColor(R.color.text_secondary)
                }
            )
            textSize = 12.5f
            setPadding(0, UiHelper.dp(this@MainActivity, 6), 0, 0)
        }
        card.addView(title)
        card.addView(addr)
        card.addView(pulseView)
        parent.addView(card)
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
        for (doc in doctors.take(3)) inflateDoctorCard(nearbyContainer, doc)

        recentContainer.removeAllViews()
        val recentIds = AppPrefs.recentDoctorIds(this)
        val recentDocs = recentIds.mapNotNull { id -> doctors.find { it.id == id } }
        tvRecentHeader.visibility = if (recentDocs.isEmpty()) View.GONE else View.VISIBLE
        for (doc in recentDocs) inflateDoctorCard(recentContainer, doc)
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
