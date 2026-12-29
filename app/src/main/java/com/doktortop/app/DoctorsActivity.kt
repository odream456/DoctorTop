package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.SearchState
import com.doktortop.app.data.Specialties
import com.doktortop.app.ui.DoctorAdapter
import com.doktortop.app.util.Geo
import com.doktortop.app.util.RealtimeStream
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip

/**
 * Screen B — Search Results.
 * Filters: query, specialty, location/district, distance, available now, accepting walk-ins,
 * language, verified price, accessibility. Sorted by verified readiness & distance (never invented ratings).
 */
class DoctorsActivity : AppCompatActivity() {

    private lateinit var adapter: DoctorAdapter
    private var stream: RealtimeStream? = null

    private lateinit var etSearch: EditText
    private lateinit var chipAvailable: Chip
    private lateinit var chipWalkIns: Chip
    private lateinit var chipSpecialty: Chip
    private lateinit var chipLanguage: Chip
    private lateinit var tvCount: TextView
    private lateinit var progress: ProgressBar
    private lateinit var emptyBox: View
    private lateinit var tvEmptyText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_doctors)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvDemoBanner).visibility =
            if (AppPrefs.isDemoMode(this)) View.VISIBLE else View.GONE

        etSearch = findViewById(R.id.etSearchDoctors)
        chipAvailable = findViewById(R.id.chipAvailableNow)
        chipWalkIns = findViewById(R.id.chipWalkIns)
        chipSpecialty = findViewById(R.id.chipSpecialty)
        chipLanguage = findViewById(R.id.chipLanguage)
        tvCount = findViewById(R.id.tvCount)
        progress = findViewById(R.id.progressDoctors)
        emptyBox = findViewById(R.id.emptyBox)
        tvEmptyText = findViewById(R.id.tvEmptyText)

        adapter = DoctorAdapter(
            emptyList(),
            onClick = { doc ->
                AppPrefs.pushRecentDoctor(this, doc.id)
                startActivity(Intent(this, DoctorDetailActivity::class.java).putExtra(DoctorDetailActivity.EXTRA_ID, doc.id))
            },
            onDirections = { doc -> Geo.openRoute(this, doc.clinic.latitude, doc.clinic.longitude) },
            onConfirm = { doc ->
                startActivity(Intent(this, ConfirmVisitActivity::class.java).putExtra(ConfirmVisitActivity.EXTRA_DOCTOR_ID, doc.id))
            }
        )
        val recycler = findViewById<RecyclerView>(R.id.recyclerDoctors)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        etSearch.setText(SearchState.filter.query)
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                SearchState.filter.query = s?.toString()?.trim() ?: ""
                loadDoctors()
            }
        })

        chipAvailable.isChecked = SearchState.filter.availableNow
        chipWalkIns.isChecked = SearchState.filter.acceptingWalkIns

        chipAvailable.setOnCheckedChangeListener { _, checked ->
            SearchState.filter.availableNow = checked
            loadDoctors()
        }
        chipWalkIns.setOnCheckedChangeListener { _, checked ->
            SearchState.filter.acceptingWalkIns = checked
            loadDoctors()
        }
        chipSpecialty.setOnClickListener { showSpecialtyPicker() }
        chipLanguage.setOnClickListener { showLanguagePicker() }
        findViewById<TextView>(R.id.tvFilterDialog).setOnClickListener { showMoreFiltersDialog() }

        findViewById<MaterialButton>(R.id.btnShowAll).setOnClickListener {
            SearchState.reset()
            etSearch.setText("")
            chipAvailable.isChecked = false
            chipWalkIns.isChecked = false
            updateFilterLabels()
            loadDoctors()
        }

        stream = RealtimeStream(this, onEvent = { loadDoctors() })
        updateFilterLabels()
    }

    override fun onResume() {
        super.onResume()
        loadDoctors()
        stream?.start()
    }

    override fun onPause() {
        stream?.stop()
        super.onPause()
    }

    private fun updateFilterLabels() {
        chipSpecialty.text = if (SearchState.filter.specialty.isBlank()) {
            getString(R.string.specialty)
        } else {
            getString(Specialties.label(SearchState.filter.specialty))
        }
        chipLanguage.text = if (SearchState.filter.language.isBlank()) {
            getString(R.string.language)
        } else {
            SearchState.filter.language.uppercase()
        }
    }

    private fun showSpecialtyPicker() {
        val keys = listOf("") + Specialties.all
        val labels = (listOf(getString(R.string.filter_any)) + Specialties.all.map { getString(Specialties.label(it)) }).toTypedArray()
        val cur = keys.indexOf(SearchState.filter.specialty).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.specialty)
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                SearchState.filter.specialty = keys[which]
                updateFilterLabels()
                loadDoctors()
            }.show()
    }

    private fun showLanguagePicker() {
        val codes = arrayOf("", "uz", "ru", "en")
        val labels = arrayOf(getString(R.string.filter_any), "O'zbekcha (UZ)", "Русский (RU)", "English (EN)")
        val cur = codes.indexOf(SearchState.filter.language).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.language)
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                SearchState.filter.language = codes[which]
                updateFilterLabels()
                loadDoctors()
            }.show()
    }

    private fun showMoreFiltersDialog() {
        val options = arrayOf(
            getString(R.string.filter_dist_any),
            getString(R.string.filter_dist_5km),
            getString(R.string.filter_dist_15km),
            getString(R.string.filter_access_wheelchair),
            getString(R.string.filter_clear_all)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.more_filters)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> SearchState.filter.maxDistanceKm = null
                    1 -> SearchState.filter.maxDistanceKm = 5.0
                    2 -> SearchState.filter.maxDistanceKm = 15.0
                    3 -> SearchState.filter.accessibility =
                        if (SearchState.filter.accessibility == "wheelchair_ramp") "" else "wheelchair_ramp"
                    4 -> {
                        SearchState.reset()
                        etSearch.setText("")
                        chipAvailable.isChecked = false
                        chipWalkIns.isChecked = false
                        updateFilterLabels()
                    }
                }
                loadDoctors()
            }.show()
    }

    private fun loadDoctors() {
        progress.visibility = View.VISIBLE
        ApiClient.listDoctors(this, SearchState.filter, UserLocation.lat, UserLocation.lng) { res ->
            if (isFinishing || isDestroyed) return@listDoctors
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    val list = res.data
                    tvCount.text = getString(R.string.doctors_found, list.size)
                    emptyBox.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    tvEmptyText.setText(R.string.no_doctors)
                    adapter.submit(list)
                }
                is ApiResult.Err -> {
                    emptyBox.visibility = View.VISIBLE
                    tvEmptyText.text = getString(R.string.network_error_banner, res.message)
                    adapter.submit(emptyList())
                }
            }
        }
    }
}
