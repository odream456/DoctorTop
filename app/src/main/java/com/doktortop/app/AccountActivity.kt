package com.doktortop.app

import android.Manifest
import android.os.Bundle
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.demo.DemoEntryOrigin
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.util.Geo
import com.doktortop.app.util.LocationHelper
import com.doktortop.app.util.NavHelper
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText

class AccountActivity : AppCompatActivity() {

    private lateinit var tvCoords: TextView
    private lateinit var tvLocationNote: TextView

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) refreshGps() else {
                UiHelper.toast(this, R.string.location_declined_manual_hint)
                showLocation()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val me = AppPrefs.currentUser(this)
        if (me == null) {
            finish()
            return
        }
        setContentView(R.layout.activity_account)
        NavHelper.bind(this, NavHelper.Tab.PROFILE)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.tvProfileName).text = me.fullName
        findViewById<TextView>(R.id.tvProfileRole).text = UiHelper.roleLabel(this, me.role)
        findViewById<TextView>(R.id.tvProfileUsername).text = "@${me.username}"

        val etPhone = findViewById<TextInputEditText>(R.id.etPhoneProfile)
        etPhone.setText(me.phone)
        findViewById<MaterialButton>(R.id.btnSaveProfile).setOnClickListener {
            ApiClient.updateProfile(
                this, me.fullName, etPhone.text.toString().trim(),
                UserLocation.countryCode, AppPrefs.language(this)
            ) { res ->
                when (res) {
                    is ApiResult.Ok -> UiHelper.toast(this, R.string.profile_saved)
                    is ApiResult.Err -> UiHelper.toastText(this, res.message)
                }
            }
        }

        tvCoords = findViewById(R.id.tvCoords)
        tvLocationNote = findViewById(R.id.tvLocationNote)
        findViewById<MaterialButton>(R.id.btnPickManualLocation).setOnClickListener {
            UiHelper.showLocationSelectorDialog(this) { showLocation() }
        }
        findViewById<MaterialButton>(R.id.btnRefreshLocation).setOnClickListener {
            if (LocationHelper.hasPermission(this)) refreshGps()
            else permissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        findViewById<MaterialButton>(R.id.btnAccountInnovationDemo).setOnClickListener {
            DemoModeManager.enterDemoMode(this, DemoEntryOrigin.ACCOUNT)
            startActivity(android.content.Intent(this, InnovationCenterActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.btnServer).setOnClickListener { UiHelper.showServerDialog(this) }
        findViewById<MaterialButton>(R.id.btnLanguage).setOnClickListener { UiHelper.showLanguageDialog(this) }
        findViewById<MaterialButton>(R.id.btnTheme).setOnClickListener { UiHelper.showThemeDialog(this) }
        findViewById<MaterialButton>(R.id.btnLogout).setOnClickListener { UiHelper.logout(this) }

        showLocation()
    }

    private fun refreshGps() {
        LocationHelper.requestFresh(this) { loc ->
            if (isFinishing || isDestroyed) return@requestFresh
            if (loc != null) UserLocation.setGps(loc)
            showLocation()
        }
    }

    private fun showLocation() {
        if (UserLocation.isReal) {
            tvCoords.text = "${Geo.format5(UserLocation.lat)}, ${Geo.format5(UserLocation.lng)}"
            tvLocationNote.setText(R.string.location_gps_active)
        } else {
            tvCoords.text = UserLocation.label
            tvLocationNote.setText(R.string.location_manual_note)
        }
    }
}
