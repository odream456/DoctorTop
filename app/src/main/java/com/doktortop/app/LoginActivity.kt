package com.doktortop.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.AppPrefs
import com.doktortop.app.data.GeoCatalogStore
import com.doktortop.app.data.Role
import com.doktortop.app.data.SessionUser
import com.doktortop.app.data.SupportedLanguages
import com.doktortop.app.demo.DemoEntryOrigin
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoNetworkPolicy
import com.doktortop.app.util.UiHelper
import com.doktortop.app.util.UserLocation
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textfield.TextInputEditText

class LoginActivity : AppCompatActivity() {

    private var registerMode = false

    private lateinit var registerFields: LinearLayout
    private lateinit var etFullName: TextInputEditText
    private lateinit var etEmail: TextInputEditText
    private lateinit var etPhone: TextInputEditText
    private lateinit var etUsername: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var cbRememberMe: MaterialCheckBox
    private lateinit var btnLanguageSelector: MaterialButton
    private lateinit var tvError: TextView
    private lateinit var progress: ProgressBar
    private lateinit var btnSubmit: MaterialButton
    private lateinit var tvDemoBanner: TextView
    private lateinit var btnEmergencyLogin: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (DemoModeManager.isDemoMode(this)) {
            DemoModeManager.markColdResumeIfActive(this)
            startActivity(Intent(this, InnovationCenterActivity::class.java))
            finish()
            return
        }

        val existing = AppPrefs.currentUser(this)
        if (existing != null) {
            openHome(existing)
            return
        }

        setContentView(R.layout.activity_login)

        registerFields = findViewById(R.id.registerFields)
        etFullName = findViewById(R.id.etFullName)
        etEmail = findViewById(R.id.etEmail)
        etPhone = findViewById(R.id.etPhone)
        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        cbRememberMe = findViewById(R.id.cbRememberMe)
        btnLanguageSelector = findViewById(R.id.btnLanguageSelector)
        tvError = findViewById(R.id.tvError)
        progress = findViewById(R.id.progressLogin)
        btnSubmit = findViewById(R.id.btnSubmit)
        tvDemoBanner = findViewById(R.id.tvDemoBanner)
        btnEmergencyLogin = findViewById(R.id.btnEmergencyLogin)

        cbRememberMe.isChecked = false
        updateLanguagePill()
        btnLanguageSelector.setOnClickListener {
            UiHelper.showLanguageDialog(this) { updateLanguagePill() }
        }

        if (AppPrefs.consumeSessionExpiredNotice(this)) {
            showError(getString(R.string.session_expired_notice))
        }

        findViewById<MaterialButtonToggleGroup>(R.id.toggleMode)
            .addOnButtonCheckedListener { _, checkedId, isChecked ->
                if (isChecked) setMode(checkedId == R.id.btnModeRegister)
            }

        btnSubmit.setOnClickListener { submit() }
        findViewById<MaterialButton>(R.id.btnExploreDemo).setOnClickListener {
            DemoModeManager.enterDemoMode(this, DemoEntryOrigin.LOGIN)
            startActivity(Intent(this, InnovationCenterActivity::class.java))
        }
        // Emergency help is NEVER gated by registration, login, or location permissions
        btnEmergencyLogin.text = UiHelper.emergencyButtonLabel(this)
        btnEmergencyLogin.setOnClickListener { UiHelper.openEmergencyDialog(this) }

        findViewById<TextView>(R.id.tvServer).setOnClickListener {
            UiHelper.showServerDialog(this) { refreshServerBanner() }
        }

        setMode(false)
        refreshServerBanner()
    }

    private fun refreshServerBanner() {
        if (!DemoNetworkPolicy.isRemoteAllowed()) return
        GeoCatalogStore.refreshAsync(this) { cat ->
            if (isFinishing || isDestroyed) return@refreshAsync
            UserLocation.loadSavedLocation(this)
            tvDemoBanner.visibility = if (cat.demoMode) View.VISIBLE else View.GONE
            btnEmergencyLogin.text = UiHelper.emergencyButtonLabel(this)
        }
    }

    private fun updateLanguagePill() {
        val current = SupportedLanguages.find(AppPrefs.language(this))
        btnLanguageSelector.text = "${current.nativeName} ▾"
    }

    private fun setMode(register: Boolean) {
        registerMode = register
        registerFields.visibility = if (register) View.VISIBLE else View.GONE
        btnSubmit.setText(if (register) R.string.btn_register else R.string.btn_login)
        tvError.visibility = View.GONE
    }

    private fun setBusy(busy: Boolean) {
        progress.visibility = if (busy) View.VISIBLE else View.GONE
        btnSubmit.isEnabled = !busy
    }

    private fun submit() {
        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()
        tvError.visibility = View.GONE

        if (registerMode) {
            val fullName = etFullName.text.toString().trim()
            val email = etEmail.text.toString().trim().ifBlank { null }
            val phone = etPhone.text.toString().trim()
            if (fullName.isBlank() || username.isBlank() || password.isBlank()) {
                showError(getString(R.string.err_fill_all))
                return
            }
            if (password.length < 8) {
                showError(getString(R.string.err_password_short))
                return
            }
            val rememberMe = cbRememberMe.isChecked
            setBusy(true)
            ApiClient.registerPatient(
                this, fullName, username, email, password, phone,
                UserLocation.countryCode, AppPrefs.language(this), rememberMe
            ) { res ->
                setBusy(false)
                when (res) {
                    is ApiResult.Ok -> openHome(res.data.user)
                    is ApiResult.Err -> showError(res.message)
                }
            }
        } else {
            if (username.isBlank() || password.isBlank()) {
                showError(getString(R.string.err_fill_all))
                return
            }
            val rememberMe = cbRememberMe.isChecked
            setBusy(true)
            ApiClient.login(this, username, password, rememberMe) { res ->
                setBusy(false)
                when (res) {
                    is ApiResult.Ok -> openHome(res.data.user)
                    is ApiResult.Err -> showError(res.message)
                }
            }
        }
    }

    private fun showError(msg: String) {
        tvError.text = msg
        tvError.visibility = View.VISIBLE
    }

    private fun openHome(user: SessionUser) {
        val target = when (user.role) {
            Role.DOCTOR -> DoctorDashboardActivity::class.java
            Role.CLINIC_ADMIN, Role.SUPER_ADMIN -> AdminActivity::class.java
            Role.PATIENT -> MainActivity::class.java
        }
        startActivity(Intent(this, target))
        finish()
    }
}
