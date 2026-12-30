package com.doktortop.app.util

import android.content.Intent
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.AccountActivity
import com.doktortop.app.MainActivity
import com.doktortop.app.MapActivity
import com.doktortop.app.MyVisitsActivity
import com.doktortop.app.R
import com.doktortop.app.SavedClinicsActivity

/**
 * Cohesive DoctorTop 4.0 bottom navigation binder across patient tabs:
 * Home, Map, My Visits, Saved Clinics, and Profile.
 */
object NavHelper {
    enum class Tab { HOME, MAP, VISITS, SAVED, PROFILE }

    fun bind(activity: AppCompatActivity, active: Tab) {
        val items = listOf(
            Triple(R.id.navHome, Tab.HOME, MainActivity::class.java),
            Triple(R.id.navMap, Tab.MAP, MapActivity::class.java),
            Triple(R.id.navVisits, Tab.VISITS, MyVisitsActivity::class.java),
            Triple(R.id.navSaved, Tab.SAVED, SavedClinicsActivity::class.java),
            Triple(R.id.navProfile, Tab.PROFILE, AccountActivity::class.java)
        )
        val icons = mapOf(
            Tab.HOME to "⌂",
            Tab.MAP to "◎",
            Tab.VISITS to "✓",
            Tab.SAVED to "★",
            Tab.PROFILE to "●"
        )
        val labels = mapOf(
            Tab.HOME to R.string.nav_home,
            Tab.MAP to R.string.nav_map,
            Tab.VISITS to R.string.nav_visits,
            Tab.SAVED to R.string.nav_saved,
            Tab.PROFILE to R.string.nav_profile
        )

        val activeColor = ContextCompat.getColor(activity, R.color.primary)
        val idleColor = ContextCompat.getColor(activity, R.color.text_muted)

        for ((viewId, tab, targetClass) in items) {
            val tv = activity.findViewById<TextView>(viewId) ?: continue
            val isCurrent = tab == active
            tv.text = "${icons[tab]}\n${activity.getString(labels[tab]!!)}"
            tv.setTextColor(if (isCurrent) activeColor else idleColor)
            tv.setBackgroundResource(if (isCurrent) R.drawable.bg_badge_on else android.R.color.transparent)
            tv.setOnClickListener {
                if (!isCurrent) {
                    val intent = Intent(activity, targetClass)
                    intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    activity.startActivity(intent)
                    activity.overridePendingTransition(0, 0)
                }
            }
        }
    }
}
