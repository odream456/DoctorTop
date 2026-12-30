package com.doktortop.app

import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.doktortop.app.data.ApiClient
import com.doktortop.app.data.ApiResult
import com.doktortop.app.data.PrepChecklistItem
import com.doktortop.app.data.VisitPreparation
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import java.util.UUID

/**
 * DoctorTop 5.0 — Before Your Visit (Private Patient Preparation & Timeline).
 * Personal notes remain private to the owning patient; questions are only shared on explicit opt-in.
 */
class VisitPrepActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_VISIT_ID = "visit_id"
    }

    private var visitId: String = ""
    private val checklist = ArrayList<PrepChecklistItem>()

    private lateinit var progress: ProgressBar
    private lateinit var tvDocs: TextView
    private lateinit var checklistContainer: LinearLayout
    private lateinit var etAddItem: EditText
    private lateinit var etQuestions: TextInputEditText
    private lateinit var etNotes: TextInputEditText
    private lateinit var cbShare: CheckBox
    private lateinit var tvTimeline: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        visitId = intent.getStringExtra(EXTRA_VISIT_ID) ?: ""
        if (visitId.isBlank()) {
            finish()
            return
        }
        setContentView(R.layout.activity_visit_prep)

        findViewById<TextView>(R.id.tvBack).setOnClickListener { finish() }
        progress = findViewById(R.id.progressPrep)
        tvDocs = findViewById(R.id.tvPrepDocs)
        checklistContainer = findViewById(R.id.prepChecklistContainer)
        etAddItem = findViewById(R.id.etAddChecklistItem)
        etQuestions = findViewById(R.id.etPrepQuestions)
        etNotes = findViewById(R.id.etPrepNotes)
        cbShare = findViewById(R.id.cbShareQuestions)
        tvTimeline = findViewById(R.id.tvPrepTimeline)

        findViewById<MaterialButton>(R.id.btnAddChecklistItem).setOnClickListener {
            val label = etAddItem.text.toString().trim()
            if (label.isNotBlank()) {
                checklist.add(PrepChecklistItem(UUID.randomUUID().toString(), label, false))
                etAddItem.setText("")
                renderChecklist()
            }
        }
        findViewById<MaterialButton>(R.id.btnSavePrep).setOnClickListener { savePrep() }
        loadPrep()
    }

    private fun loadPrep() {
        progress.visibility = View.VISIBLE
        ApiClient.getVisitPreparation(this, visitId) { res ->
            if (isFinishing || isDestroyed) return@getVisitPreparation
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> bind(res.data)
                is ApiResult.Err -> {
                    val msg = if (res.httpStatus == 404) getString(R.string.backend_upgrade_required) else res.message
                    UiHelper.toastText(this, msg)
                }
            }
        }
    }

    private fun bind(p: VisitPreparation) {
        tvDocs.text = if (p.requiredDocuments.isEmpty()) {
            getString(R.string.prep_docs_none)
        } else {
            p.requiredDocuments.joinToString("\n") { "• $it" }
        }
        checklist.clear()
        checklist.addAll(p.checklist)
        renderChecklist()
        etQuestions.setText(p.questionsText)
        etNotes.setText(p.personalNotes)
        cbShare.isChecked = p.shareQuestionsWithClinic
        tvTimeline.text = if (p.timeline.isEmpty()) "—" else p.timeline.joinToString("\n") {
            "• ${it.eventType} — ${UiHelper.formatTime(it.timestamp)}"
        }
    }

    private fun renderChecklist() {
        checklistContainer.removeAllViews()
        for (item in checklist) {
            val cb = CheckBox(this).apply {
                text = item.label
                isChecked = item.done
                setOnCheckedChangeListener { _, checked -> item.done = checked }
            }
            checklistContainer.addView(cb)
        }
    }

    private fun savePrep() {
        progress.visibility = View.VISIBLE
        ApiClient.saveVisitPreparation(
            this,
            visitId,
            checklist,
            etQuestions.text?.toString()?.trim() ?: "",
            etNotes.text?.toString()?.trim() ?: "",
            cbShare.isChecked
        ) { res ->
            if (isFinishing || isDestroyed) return@saveVisitPreparation
            progress.visibility = View.GONE
            when (res) {
                is ApiResult.Ok -> {
                    bind(res.data)
                    UiHelper.toast(this, R.string.prep_saved_toast)
                }
                is ApiResult.Err -> UiHelper.toastText(this, res.message)
            }
        }
    }
}
