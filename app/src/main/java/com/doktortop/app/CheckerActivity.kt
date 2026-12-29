package com.doktortop.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.DoctorFilter
import com.doktortop.app.data.SearchState
import com.doktortop.app.data.SpecialtyGuide
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation

/**
 * Medically safe Specialty Navigator.
 * Replaces the legacy unvalidated symptom-severity scorer.
 * Provides direct navigation to verified available doctors by specialty and country-configurable emergency access.
 */
class CheckerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_checker)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnEmergencyTop).setOnClickListener {
            UiHelper.openEmergencyDialog(this)
        }

        val container = findViewById<LinearLayout>(R.id.specialtyContainer)
        for (cat in SpecialtyGuide.categories()) {
            val row = layoutInflater.inflate(R.layout.item_info_row, container, false)
            row.findViewById<TextView>(R.id.tvLabel).setText(cat.titleRes)
            row.findViewById<TextView>(R.id.tvValue).setText(cat.subtitleRes)
            row.setBackgroundResource(R.drawable.bg_card_soft)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = 18
            row.layoutParams = lp
            row.setPadding(32, 28, 32, 28)
            row.setOnClickListener {
                SearchState.filter = DoctorFilter(specialty = cat.specialtyKey, countryCode = UserLocation.countryCode, availableNow = true)
                startActivity(Intent(this, DoctorsActivity::class.java))
            }
            container.addView(row)
        }
    }
}
