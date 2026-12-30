package com.doktortop.app

import android.os.Bundle
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.doktortop.app.demo.CareCircleRepository
import com.doktortop.app.demo.CarePermission
import com.doktortop.app.demo.DemoCompanion
import com.doktortop.app.demo.DemoLocalizer
import com.doktortop.app.demo.DemoModeManager
import com.doktortop.app.demo.DemoSandboxRepository
import com.google.android.material.button.MaterialButton

/**
 * Feature 3 — DoctorTop Care Circle Activity.
 * Privacy-first trusted companion coordination inside the Demo Sandbox.
 * Granular permissions, instant revocation, sharing history, and guaranteed private-note isolation.
 */
class CareCircleActivity : AppCompatActivity() {

    companion object {
        fun permissionStringRes(p: CarePermission): Int = DemoLocalizer.carePermissionRes(p)
    }

    private lateinit var careRepo: CareCircleRepository
    private lateinit var companionsContainer: LinearLayout
    private lateinit var historyContainer: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!DemoModeManager.isDemoMode(this)) DemoModeManager.enterDemoMode(this)
        setContentView(R.layout.activity_care_circle)

        careRepo = CareCircleRepository(DemoSandboxRepository.get(this))
        companionsContainer = findViewById(R.id.careCompanionsContainer)
        historyContainer = findViewById(R.id.careHistoryContainer)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnAddCompanion).setOnClickListener { showAddCompanionDialog() }

        render()
    }

    private fun render() {
        companionsContainer.removeAllViews()
        val companions = careRepo.listCompanions()
        companions.forEach { comp -> companionsContainer.addView(buildCompanionCard(comp)) }

        historyContainer.removeAllViews()
        val history = careRepo.listShareHistory()
        history.forEach { ev ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(this@CareCircleActivity, R.drawable.bg_card)
                setPadding(28, 20, 28, 20)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 12 }
            }
            card.addView(TextView(this).apply {
                text = "${DemoLocalizer.careActionLabel(this@CareCircleActivity, ev.action)} • ${ev.companionName}"
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(this@CareCircleActivity, R.color.heading_text))
            })
            card.addView(TextView(this).apply {
                text = ev.details
                textSize = 12f
                setTextColor(ContextCompat.getColor(this@CareCircleActivity, R.color.text_secondary))
                setPadding(0, 4, 0, 0)
            })
            historyContainer.addView(card)
        }
    }

    private fun buildCompanionCard(comp: DemoCompanion): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@CareCircleActivity, R.drawable.bg_card)
            setPadding(32, 26, 32, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 18 }
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(TextView(this).apply {
            text = "${comp.name} (${comp.relationship})"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@CareCircleActivity, R.color.heading_text))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = if (comp.active) getString(R.string.care_status_active) else getString(R.string.care_status_revoked)
            textSize = 11f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@CareCircleActivity, if (comp.active) R.color.status_green else R.color.status_red))
            background = ContextCompat.getDrawable(this@CareCircleActivity, if (comp.active) R.drawable.bg_badge_on else R.drawable.bg_badge_err)
            setPadding(16, 6, 16, 6)
        })
        card.addView(header)

        val permsLabel = if (comp.permissions.isEmpty()) {
            getString(R.string.care_no_perms)
        } else {
            comp.permissions.joinToString(" • ") { permissionLabel(it) }
        }
        card.addView(TextView(this).apply {
            text = permsLabel
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@CareCircleActivity, R.color.text_secondary))
            setPadding(0, 8, 0, 12)
        })

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnPerms = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.care_edit_perms_btn)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
            setOnClickListener { showEditPermissionsDialog(comp) }
        }
        val btnPreview = MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = getString(R.string.care_preview_btn)
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 6 }
            setOnClickListener { showSharedPreviewDialog(comp) }
        }
        val btnRevoke = MaterialButton(this).apply {
            text = if (comp.active) getString(R.string.care_revoke_btn) else getString(R.string.care_restore_btn)
            textSize = 11f
            setBackgroundColor(ContextCompat.getColor(this@CareCircleActivity, if (comp.active) R.color.status_red else R.color.primary))
            setOnClickListener {
                if (comp.active) {
                    careRepo.revokeAccess(comp.id)
                    Toast.makeText(this@CareCircleActivity, R.string.care_revoked_toast, Toast.LENGTH_SHORT).show()
                } else {
                    careRepo.restoreAccess(comp.id)
                    Toast.makeText(this@CareCircleActivity, R.string.care_restored_toast, Toast.LENGTH_SHORT).show()
                }
                render()
            }
        }
        row.addView(btnPerms)
        row.addView(btnPreview)
        row.addView(btnRevoke)
        card.addView(row)

        return card
    }

    private fun showAddCompanionDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 28, 48, 12)
        }
        val etName = EditText(this).apply { hint = getString(R.string.care_name_hint) }
        val etRel = EditText(this).apply { hint = getString(R.string.care_rel_hint) }
        layout.addView(etName)
        layout.addView(etRel)

        val checkBoxes = LinkedHashMap<CarePermission, CheckBox>()
        CarePermission.entries.forEach { perm ->
            val cb = CheckBox(this).apply {
                text = permissionLabel(perm)
                isChecked = perm == CarePermission.VIEW_APPOINTMENT_TIME || perm == CarePermission.VIEW_VISIT_STATUS
            }
            checkBoxes[perm] = cb
            layout.addView(cb)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.care_add_companion_btn)
            .setView(layout)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val name = etName.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) {
                    Toast.makeText(this, R.string.care_name_required, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val selected = checkBoxes.filterValues { it.isChecked }.keys
                careRepo.addCompanion(name, etRel.text?.toString().orEmpty(), selected)
                render()
                Toast.makeText(this, R.string.care_added_toast, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showEditPermissionsDialog(comp: DemoCompanion) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }
        val checkBoxes = LinkedHashMap<CarePermission, CheckBox>()
        CarePermission.entries.forEach { perm ->
            val cb = CheckBox(this).apply {
                text = permissionLabel(perm)
                isChecked = perm in comp.permissions
            }
            checkBoxes[perm] = cb
            layout.addView(cb)
        }

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.care_edit_perms_title, comp.name))
            .setView(layout)
            .setPositiveButton(R.string.save) { _, _ ->
                val selected = checkBoxes.filterValues { it.isChecked }.keys
                careRepo.updatePermissions(comp.id, selected)
                render()
                Toast.makeText(this, R.string.care_perms_updated_toast, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showSharedPreviewDialog(comp: DemoCompanion) {
        val preview = careRepo.projectSharedPreview(comp.id) ?: return
        val msg = if (!preview.active) {
            getString(R.string.care_preview_revoked_msg)
        } else {
            val hidden = getString(R.string.care_preview_hidden)
            buildString {
                append(getString(R.string.care_preview_time_fmt, preview.appointmentTime ?: hidden)).append("\n")
                append(getString(R.string.care_preview_location_fmt, preview.clinicLocation ?: hidden)).append("\n")
                append(getString(R.string.care_preview_status_fmt, preview.visitStatus ?: hidden)).append("\n")
                append(getString(R.string.care_preview_arrival_fmt, preview.arrivalInformation ?: hidden)).append("\n\n")
                append("🔒 ").append(getString(R.string.care_preview_private_notice))
            }
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.care_preview_title, comp.name))
            .setMessage(msg)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun permissionLabel(p: CarePermission): String = getString(permissionStringRes(p))
}
