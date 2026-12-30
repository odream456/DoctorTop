package com.doktortop.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.doktortop.app.LoginActivity
import com.doktortop.app.R
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.Availability
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.Freshness
import com.doktortop.app.data.GeoCatalogStore
import com.doktortop.app.data.Role
import com.doktortop.app.data.VisitStatus

object UiHelper {

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun toast(context: Context, resId: Int) =
        Toast.makeText(context, resId, Toast.LENGTH_SHORT).show()

    fun toastText(context: Context, text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun formatTime(ms: Long?, timezone: String = UserLocation.timezone): String =
        if (ms == null || ms <= 0L) "—" else IntlFormat.formatTimeInZone(ms, timezone)

    fun formatWindow(start: Long?, end: Long?, clinicTimezone: String = UserLocation.timezone): String =
        IntlFormat.formatWindowDual(start, end, clinicTimezone)

    fun roleLabel(context: Context, role: Role): String = context.getString(
        when (role) {
            Role.PATIENT -> R.string.role_patient
            Role.DOCTOR -> R.string.role_doctor
            Role.CLINIC_ADMIN -> R.string.role_clinic_admin
            Role.SUPER_ADMIN -> R.string.role_super_admin
        }
    )

    fun clinicStatusLabel(ctx: Context, status: ClinicStatus): String = ctx.getString(
        when (status) {
            ClinicStatus.OPEN -> R.string.badge_clinic_open
            ClinicStatus.CLOSED -> R.string.badge_clinic_closed
            ClinicStatus.TEMPORARILY_CLOSED -> R.string.badge_clinic_temp_closed
            ClinicStatus.UNCONFIRMED -> R.string.badge_clinic_unconfirmed
        }
    )

    fun onSiteLabel(ctx: Context, av: Availability): String = when {
        av.doctorVerifiedOnSite -> ctx.getString(R.string.badge_doctor_verified_onsite)
        av.freshness == Freshness.UNKNOWN -> ctx.getString(R.string.badge_verification_expired)
        av.shiftStatus.name == "ON_SHIFT" -> ctx.getString(R.string.badge_onsite_unconfirmed)
        else -> ctx.getString(R.string.badge_off_duty)
    }

    fun walkInLabel(ctx: Context, av: Availability): String = when {
        av.acceptingWalkInsNow -> {
            val cap = av.walkInCapacityRemaining
            if (cap != null) ctx.getString(R.string.badge_accepting_walkins_cap, cap)
            else ctx.getString(R.string.badge_accepting_walkins)
        }
        av.walkInStatus.name == "BUSY" -> ctx.getString(R.string.badge_busy)
        av.walkInStatus.name == "ON_BREAK" -> ctx.getString(R.string.badge_on_break)
        else -> ctx.getString(R.string.badge_not_accepting)
    }

    fun freshnessLabel(ctx: Context, av: Availability): String {
        val mins = av.minutesSinceUpdate
        return when {
            av.doctorVerifiedOnSite && mins != null -> ctx.getString(R.string.verified_mins_ago, mins)
            av.freshness == Freshness.UNKNOWN -> ctx.getString(R.string.status_expired_public)
            av.freshness == Freshness.OFFLINE -> ctx.getString(R.string.status_offline_public)
            mins != null -> ctx.getString(R.string.updated_mins_ago, mins)
            else -> ctx.getString(R.string.status_unconfirmed_public)
        }
    }

    fun visitStatusLabel(ctx: Context, status: VisitStatus): String = ctx.getString(
        when (status) {
            VisitStatus.PENDING -> R.string.visit_status_pending
            VisitStatus.ACCEPTED -> R.string.visit_status_accepted
            VisitStatus.ALTERNATIVE_TIME -> R.string.visit_status_alternative
            VisitStatus.UNAVAILABLE -> R.string.visit_status_unavailable
            VisitStatus.EXPIRED -> R.string.visit_status_expired
            VisitStatus.CANCELLED -> R.string.visit_status_cancelled
            VisitStatus.ARRIVED -> R.string.visit_status_arrived
            VisitStatus.COMPLETED -> R.string.visit_status_completed
        }
    )

    fun pulseFreshnessLabel(ctx: Context, pulse: com.doktortop.app.data.ClinicPulse): String = when (pulse.freshness) {
        Freshness.FRESH -> ctx.getString(R.string.pulse_fresh, pulse.minutesSinceUpdate ?: 0)
        Freshness.STALE -> ctx.getString(R.string.pulse_stale, pulse.minutesSinceUpdate ?: pulse.freshWindowMinutes)
        Freshness.OFFLINE -> ctx.getString(R.string.pulse_offline)
        Freshness.UNKNOWN -> ctx.getString(R.string.pulse_unknown_time)
    }

    fun pulseSummaryLines(ctx: Context, pulse: com.doktortop.app.data.ClinicPulse): String {
        val cStatus = when (pulse.clinicStatus) {
            "OPEN" -> ctx.getString(R.string.pulse_open)
            "CLOSED" -> ctx.getString(R.string.pulse_closed)
            else -> ctx.getString(R.string.pulse_unknown)
        }
        val dStatus = when (pulse.doctorStatus) {
            "AVAILABLE" -> ctx.getString(R.string.pulse_available, pulse.availableDoctorsCount)
            "UNAVAILABLE" -> ctx.getString(R.string.pulse_unavailable)
            else -> ctx.getString(R.string.pulse_unknown)
        }
        val wStatus = when (pulse.walkInStatus) {
            "ACCEPTING" -> ctx.getString(R.string.pulse_accepting)
            "NOT_ACCEPTING" -> ctx.getString(R.string.pulse_not_accepting)
            else -> ctx.getString(R.string.pulse_unknown)
        }
        val wait = if (pulse.waitEstimateMinutes != null) {
            ctx.getString(R.string.wait_time_minutes, pulse.waitEstimateMinutes)
        } else {
            ctx.getString(R.string.wait_time_unavailable)
        }
        return "${ctx.getString(R.string.pulse_clinic_label)}: $cStatus  ·  " +
            "${ctx.getString(R.string.pulse_doctor_label)}: $dStatus\n" +
            "${ctx.getString(R.string.pulse_walkin_label)}: $wStatus  ·  " +
            "${ctx.getString(R.string.pulse_wait_label)}: $wait\n" +
            "${ctx.getString(R.string.pulse_updated_label)}: ${pulseFreshnessLabel(ctx, pulse)}"
    }

    /**
     * Country-configurable emergency access dialog.
     * Uses ONLY verified public emergency numbers for the selected country (never assumes 103 works globally
     * and never invents a number). Works without login, registration, or location permissions.
     */
    fun openEmergencyDialog(activity: AppCompatActivity) {
        val countryCode = UserLocation.countryCode
        val lang = AppPrefs.language(activity)
        val country = GeoCatalogStore.countryByCode(activity, countryCode)
        val countryName = country?.localizedName(lang) ?: countryCode
        val contacts = GeoCatalogStore.emergencyForCountry(activity, countryCode)

        if (contacts.isEmpty()) {
            AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.emergency_dialog_title, countryName))
                .setMessage(activity.getString(R.string.emergency_unconfigured_fallback, countryName))
                .setPositiveButton(R.string.cancel, null)
                .show()
            return
        }

        val primary = contacts.first()
        val details = buildString {
            append(primary.localizedInstructions(lang))
            append("\n\n")
            for (c in contacts) {
                append("• ${c.category}: ${c.phoneNumber}\n")
            }
            append("\n")
            append(activity.getString(R.string.emergency_source_line, primary.sourceName, primary.verifiedAt))
        }

        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.emergency_dialog_title, countryName))
            .setMessage(details)
            .setPositiveButton(activity.getString(R.string.call_number_btn, primary.phoneNumber)) { _, _ ->
                activity.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${primary.phoneNumber}")))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Short emergency label for home/buttons based on selected country. */
    fun emergencyButtonLabel(ctx: Context): String {
        val contacts = GeoCatalogStore.emergencyForCountry(ctx, UserLocation.countryCode)
        val primary = contacts.firstOrNull()
        return if (primary != null) {
            ctx.getString(R.string.home_emergency_number, primary.phoneNumber)
        } else {
            ctx.getString(R.string.home_emergency_generic)
        }
    }

    /** Dynamic Country -> Location selector backed by /api/geo/catalog. Zero hardcoded country lists. */
    fun showLocationSelectorDialog(activity: AppCompatActivity, onSelected: () -> Unit) {
        val cat = GeoCatalogStore.current(activity)
        val lang = AppPrefs.language(activity)
        val countries = cat.countries
        if (countries.isEmpty()) return

        val countryLabels = countries.map { "${it.localizedName(lang)} (${it.code})" }.toTypedArray()
        val curIdx = countries.indexOfFirst { it.code.equals(UserLocation.countryCode, ignoreCase = true) }.coerceAtLeast(0)

        AlertDialog.Builder(activity)
            .setTitle(R.string.select_country_title)
            .setSingleChoiceItems(countryLabels, curIdx) { dialog, which ->
                dialog.dismiss()
                val chosen = countries[which]
                val locs = GeoCatalogStore.locationsForCountry(activity, chosen.code)
                if (locs.isEmpty()) {
                    AppPrefs.saveSelectedLocation(activity, chosen.code, "")
                    UserLocation.countryCode = chosen.code
                    UserLocation.label = chosen.localizedName(lang)
                    onSelected()
                } else if (locs.size == 1) {
                    UserLocation.setManualLocation(activity, locs.first())
                    onSelected()
                } else {
                    val locLabels = locs.map { it.displayLabel() }.toTypedArray()
                    val curLoc = locs.indexOfFirst { it.id == UserLocation.locationId }.coerceAtLeast(0)
                    AlertDialog.Builder(activity)
                        .setTitle(R.string.select_location_title)
                        .setSingleChoiceItems(locLabels, curLoc) { d2, w2 ->
                            d2.dismiss()
                            UserLocation.setManualLocation(activity, locs[w2])
                            onSelected()
                        }
                        .setNegativeButton(R.string.cancel, null)
                        .show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun showMenu(
        activity: AppCompatActivity,
        anchor: View,
        extras: List<Pair<String, () -> Unit>> = emptyList()
    ) {
        val all = ArrayList(extras)
        all.add(activity.getString(R.string.server_title) to { showServerDialog(activity) })
        all.add(activity.getString(R.string.language) to { showLanguageDialog(activity) })
        all.add(activity.getString(R.string.theme) to { showThemeDialog(activity) })
        all.add(activity.getString(R.string.logout) to { logout(activity) })

        val popup = PopupMenu(activity, anchor)
        all.forEachIndexed { index, pair -> popup.menu.add(0, index, index, pair.first) }
        popup.setOnMenuItemClickListener { menuItem ->
            all[menuItem.itemId].second.invoke()
            true
        }
        popup.show()
    }

    fun logout(activity: AppCompatActivity) {
        AppPrefs.clearSession(activity)
        val intent = Intent(activity, LoginActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(intent)
    }

    fun showServerDialog(activity: AppCompatActivity, onSaved: () -> Unit = {}) {
        val pad = dp(activity, 20)
        val box = LinearLayout(activity)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(pad, dp(activity, 8), pad, 0)

        val help = TextView(activity)
        help.setText(R.string.server_help)
        help.textSize = 14f
        box.addView(help)

        val input = EditText(activity)
        input.hint = "https://doctortop.onrender.com"
        input.setText(AppPrefs.serverUrl(activity))
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        box.addView(input)

        AlertDialog.Builder(activity)
            .setTitle(R.string.server_title)
            .setView(box)
            .setPositiveButton(R.string.save) { _, _ ->
                AppPrefs.setServerUrl(activity, input.text.toString())
                toast(activity, R.string.server_connecting)
                ApiClient.fetchGeoCatalog(activity) { res ->
                    when (res) {
                        is ApiResult.Ok -> {
                            UserLocation.loadSavedLocation(activity)
                            toast(activity, R.string.server_ok)
                            onSaved()
                        }
                        is ApiResult.Err -> toastText(activity, activity.getString(R.string.server_fail) + " (${res.message})")
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun showLanguageDialog(activity: AppCompatActivity, onSelected: (String) -> Unit = {}) {
        val langs = com.doktortop.app.data.SupportedLanguages.all
        val names = langs.map { it.nativeName }.toTypedArray()
        val currentTag = AppPrefs.language(activity)
        val current = langs.indexOfFirst { it.tag == currentTag }.coerceAtLeast(0)
        AlertDialog.Builder(activity)
            .setTitle(R.string.language)
            .setSingleChoiceItems(names, current) { dialog, which ->
                dialog.dismiss()
                val chosenTag = langs[which].tag
                if (chosenTag != currentTag) {
                    AppPrefs.setLanguage(activity, chosenTag)
                }
                onSelected(chosenTag)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    fun showThemeDialog(activity: AppCompatActivity) {
        val modes = intArrayOf(
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES,
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        )
        val names = arrayOf(
            activity.getString(R.string.theme_light),
            activity.getString(R.string.theme_dark),
            activity.getString(R.string.theme_system)
        )
        val current = modes.indexOf(AppPrefs.themeMode(activity)).coerceAtLeast(0)
        AlertDialog.Builder(activity)
            .setTitle(R.string.theme)
            .setSingleChoiceItems(names, current) { dialog, which ->
                dialog.dismiss()
                AppPrefs.setThemeMode(activity, modes[which])
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
