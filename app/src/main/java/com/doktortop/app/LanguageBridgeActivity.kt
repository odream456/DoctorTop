package com.doktortop.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.SupportedLanguages
import com.doktortop.app.demo.BridgeCategory
import com.doktortop.app.demo.BridgePhrase
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.LanguageBridgeRepository
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/**
 * Feature 5 — DoctorTop Language Bridge Activity.
 * 100% offline curated static trilingual reception & logistics phrases (UZ / RU / EN).
 * Includes full-screen readable Presentation Card mode and Clipboard copy.
 * Strictly organizational logistics — never performs medical diagnosis or clinical translation.
 */
class LanguageBridgeActivity : AppCompatActivity() {

    companion object {
        fun shouldShowDemoBanner(isDemoMode: Boolean): Boolean = isDemoMode
    }

    private lateinit var demoBannerRoot: View
    private lateinit var btnPatientLang: MaterialButton
    private lateinit var btnClinicLang: MaterialButton
    private lateinit var catChipGroup: ChipGroup
    private lateinit var phrasesContainer: LinearLayout

    private var patientLang = "en"
    private var clinicLang = "uz"
    private var selectedCategory: BridgeCategory? = null

    private val langs = SupportedLanguages.all.map { it.tag }.toTypedArray()
    private val langLabels = SupportedLanguages.all.map { "${it.nativeName} (${it.tag.uppercase()})" }.toTypedArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        patientLang = AppPrefs.language(this)
        if (patientLang == clinicLang) {
            clinicLang = if (patientLang == "en") "uz" else "en"
        }
        setContentView(R.layout.activity_language_bridge)

        demoBannerRoot = findViewById(R.id.demoBannerRoot)
        updateDemoBannerVisibility()

        btnPatientLang = findViewById(R.id.btnPatientLang)
        btnClinicLang = findViewById(R.id.btnClinicLang)
        catChipGroup = findViewById(R.id.chipGroupBridgeCategory)
        phrasesContainer = findViewById(R.id.bridgePhrasesContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }

        btnPatientLang.setOnClickListener { pickLanguage(isPatient = true) }
        btnClinicLang.setOnClickListener { pickLanguage(isPatient = false) }
        findViewById<MaterialButton>(R.id.btnSwapLangs).setOnClickListener {
            val tmp = patientLang
            patientLang = clinicLang
            clinicLang = tmp
            renderLangButtons()
            renderPhrases()
        }

        renderLangButtons()
        buildCategoryChips()
        renderPhrases()
    }

    override fun onResume() {
        super.onResume()
        updateDemoBannerVisibility()
    }

    private fun updateDemoBannerVisibility() {
        demoBannerRoot.visibility = if (shouldShowDemoBanner(DemoModeManager.isDemoMode(this))) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    private fun pickLanguage(isPatient: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(if (isPatient) R.string.bridge_pick_patient_lang else R.string.bridge_pick_clinic_lang)
            .setItems(langLabels) { _, which ->
                if (isPatient) patientLang = langs[which] else clinicLang = langs[which]
                renderLangButtons()
                renderPhrases()
            }
            .show()
    }

    private fun renderLangButtons() {
        btnPatientLang.text = getString(R.string.bridge_patient_lang_fmt, patientLang.uppercase())
        btnClinicLang.text = getString(R.string.bridge_clinic_lang_fmt, clinicLang.uppercase())
    }

    private fun buildCategoryChips() {
        catChipGroup.removeAllViews()
        val entries: List<Pair<String, BridgeCategory?>> = listOf(
            getString(R.string.radar_filter_all) to null,
            getString(R.string.bridge_cat_arrival) to BridgeCategory.ARRIVAL_CHECKIN,
            getString(R.string.bridge_cat_confirm) to BridgeCategory.APPOINTMENT_CONFIRMATION,
            getString(R.string.bridge_cat_queue) to BridgeCategory.QUEUE_WAITING,
            getString(R.string.bridge_cat_docs) to BridgeCategory.DOCUMENTS_RECEPTION,
            getString(R.string.bridge_cat_access) to BridgeCategory.ACCESSIBILITY_ASSISTANCE,
            getString(R.string.bridge_cat_directions) to BridgeCategory.DIRECTIONS_ENTRANCE,
            getString(R.string.bridge_cat_followup) to BridgeCategory.FOLLOWUP_LOGISTICS
        )
        entries.forEach { (label, cat) ->
            val chip = Chip(this).apply {
                text = label
                isCheckable = true
                isChecked = cat == selectedCategory
                setOnClickListener {
                    selectedCategory = cat
                    buildCategoryChips()
                    renderPhrases()
                }
            }
            catChipGroup.addView(chip)
        }
    }

    private fun renderPhrases() {
        val list = LanguageBridgeRepository.search(selectedCategory)
        phrasesContainer.removeAllViews()

        list.forEach { phrase ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@LanguageBridgeActivity, R.drawable.bg_card)
                setPadding(32, 26, 32, 26)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 18 }
            }

            card.addView(TextView(this).apply {
                text = "${patientLang.uppercase()}: ${phrase.textFor(patientLang)}"
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.text_secondary))
            })

            card.addView(TextView(this).apply {
                text = "${clinicLang.uppercase()}: ${phrase.textFor(clinicLang)}"
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.heading_text))
                setPadding(0, 8, 0, 12)
            })

            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val btnCard = MaterialButton(this).apply {
                text = getString(R.string.bridge_show_card_btn)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 10 }
                setOnClickListener { showPresentationCard(phrase) }
            }
            val btnCopy = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.bridge_copy_btn)
                setOnClickListener {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("DoctorTop Language Bridge", phrase.textFor(clinicLang)))
                    Toast.makeText(this@LanguageBridgeActivity, R.string.bridge_copied_toast, Toast.LENGTH_SHORT).show()
                }
            }
            row.addView(btnCard)
            row.addView(btnCopy)
            card.addView(row)
            phrasesContainer.addView(card)
        }
    }

    private fun showPresentationCard(phrase: BridgePhrase) {
        val presentation = LanguageBridgeRepository.buildPresentationCard(phrase, patientLang, clinicLang)
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(52, 44, 52, 32)
            setBackgroundColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.surface))
        }
        view.addView(TextView(this).apply {
            text = "${presentation.clinicLang.uppercase()} — ${getString(R.string.bridge_show_reception)}"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.primary))
        })
        view.addView(TextView(this).apply {
            text = presentation.clinicText
            textSize = 24f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.heading_text))
            setPadding(0, 18, 0, 22)
        })
        view.addView(TextView(this).apply {
            text = "${presentation.patientLang.uppercase()}: ${presentation.patientText}"
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.text_secondary))
        })
        view.addView(TextView(this).apply {
            text = getString(R.string.bridge_disclaimer)
            textSize = 11f
            setTextColor(ContextCompat.getColor(this@LanguageBridgeActivity, R.color.text_muted))
            setPadding(0, 20, 0, 0)
        })

        AlertDialog.Builder(this)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }
}
