package com.doktortop.app.demo

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Storage abstraction so DemoSandboxRepository runs identically on Android SQLite
 * (dedicated database file `doctortop_demo_sandbox_v51.db`, completely separate from production)
 * and in pure JVM unit tests via InMemoryDemoKeyValueStore.
 */
interface DemoKeyValueStore {
    fun readStateJson(): String?
    fun writeStateJson(json: String)
    fun clear()
}

class InMemoryDemoKeyValueStore : DemoKeyValueStore {
    private var snapshot: String? = null
    override fun readStateJson(): String? = snapshot
    override fun writeStateJson(json: String) { snapshot = json }
    override fun clear() { snapshot = null }
}

/**
 * Dedicated SQLite database for DoctorTop 5.1 Demo Sandbox.
 * Isolated file name: `doctortop_demo_sandbox_v51.db` — never touches production SharedPreferences or caches.
 */
class DemoSqlitePersistenceStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION),
    DemoKeyValueStore {

    companion object {
        const val DB_NAME = "doctortop_demo_sandbox_v51.db"
        private const val DB_VERSION = 1
        private const val TABLE = "demo_sandbox_snapshot"
        private const val ROW_ID = "primary_state"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE (
                id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    override fun readStateJson(): String? {
        val db = readableDatabase
        db.query(TABLE, arrayOf("payload_json"), "id = ?", arrayOf(ROW_ID), null, null, null).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    override fun writeStateJson(json: String) {
        val db = writableDatabase
        val cv = ContentValues().apply {
            put("id", ROW_ID)
            put("payload_json", json)
            put("updated_at", System.currentTimeMillis())
        }
        db.insertWithOnConflict(TABLE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun clear() {
        writableDatabase.delete(TABLE, null, null)
    }
}

object DemoStateCodec {
    fun encode(s: DemoSandboxState): String {
        val root = JSONObject()
        root.put("baseTimestampMs", s.baseTimestampMs)

        root.put("clinics", JSONArray().apply {
            s.clinics.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("address", c.address)
                    put("illustrativeDistrict", c.illustrativeDistrict)
                    put("schematicX", c.schematicX.toDouble())
                    put("schematicY", c.schematicY.toDouble())
                    put("clinicStatus", c.clinicStatus.name)
                    put("openingHour", c.openingHour)
                    put("closingHour", c.closingHour)
                    put("pulseUpdatedAtMs", c.pulseUpdatedAtMs)
                    put("accessibility", JSONObject().apply {
                        c.accessibility.forEach { (k, v) -> put(k.name, v.name) }
                    })
                    put("accessibilityNotes", c.accessibilityNotes)
                    put("languages", JSONArray(c.languages))
                    put("contactPhone", c.contactPhone)
                    put("requiredDocuments", JSONArray(c.requiredDocuments))
                    put("arrivalInstructions", c.arrivalInstructions)
                    put("feedbackSummary", c.feedbackSummary)
                    put("dataSource", c.dataSource)
                })
            }
        })

        root.put("doctors", JSONArray().apply {
            s.doctors.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("clinicId", d.clinicId)
                    put("fullName", d.fullName)
                    put("specialty", d.specialty)
                    put("languages", JSONArray(d.languages))
                    put("available", d.available)
                    put("statusKnown", d.statusKnown)
                    put("statusUpdatedAtMs", d.statusUpdatedAtMs)
                    put("demoWindows", JSONArray(d.demoWindows))
                    put("dataSource", d.dataSource)
                })
            }
        })

        root.put("services", JSONArray().apply {
            s.services.forEach { svc ->
                put(JSONObject().apply {
                    put("id", svc.id)
                    put("clinicId", svc.clinicId)
                    put("name", svc.name)
                    put("description", svc.description)
                    put("specialty", svc.specialty)
                    put("state", svc.state.name)
                    put("operatingHours", svc.operatingHours)
                    put("demoPriceUzs", svc.demoPriceUzs)
                    put("appointmentRequired", svc.appointmentRequired)
                    put("estimatedWindow", svc.estimatedWindow)
                    put("lastUpdatedAtMs", svc.lastUpdatedAtMs)
                    put("note", svc.note)
                    put("dataSource", svc.dataSource)
                })
            }
        })

        root.put("appointments", JSONArray().apply {
            s.appointments.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("confirmationRef", a.confirmationRef)
                    put("clinicId", a.clinicId)
                    put("doctorId", a.doctorId)
                    put("serviceId", a.serviceId)
                    put("status", a.status.name)
                    put("scheduledDateLabel", a.scheduledDateLabel)
                    put("scheduledWindowLabel", a.scheduledWindowLabel)
                    put("arrivalHourLocal", a.arrivalHourLocal)
                    put("arrivalMinuteLocal", a.arrivalMinuteLocal)
                    put("illustrativeTravelMinutes", a.illustrativeTravelMinutes)
                    put("requiredDocsComplete", a.requiredDocsComplete)
                    put("selectedAccessibilityNeeds", JSONArray(a.selectedAccessibilityNeeds.map { it.name }))
                    put("patientNotes", a.patientNotes)
                    put("prepChecklist", JSONArray().apply {
                        a.prepChecklist.forEach { i -> put(JSONObject().put("id", i.id).put("label", i.label).put("done", i.done)) }
                    })
                    put("recoveryState", a.recoveryState.name)
                    put("disruptionScenario", a.disruptionScenario?.name ?: JSONObject.NULL)
                    put("disruptionReason", a.disruptionReason)
                    put("originalClinicName", a.originalClinicName)
                    put("timeline", encodeTimeline(a.timeline))
                    put("dataSource", a.dataSource)
                })
            }
        })

        root.put("companions", JSONArray().apply {
            s.companions.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("relationship", c.relationship)
                    put("invited", c.invited)
                    put("active", c.active)
                    put("permissions", JSONArray(c.permissions.map { it.name }))
                    put("addedAtMs", c.addedAtMs)
                    put("dataSource", c.dataSource)
                })
            }
        })

        root.put("shareHistory", JSONArray().apply {
            s.shareHistory.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("companionId", e.companionId)
                    put("companionName", e.companionName)
                    put("action", e.action)
                    put("details", e.details)
                    put("timestampMs", e.timestampMs)
                })
            }
        })

        root.put("followUpPlans", JSONArray().apply {
            s.followUpPlans.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("appointmentId", p.appointmentId)
                    put("clinicId", p.clinicId)
                    put("clinicName", p.clinicName)
                    put("doctorName", p.doctorName)
                    put("suggestedFollowUpDate", p.suggestedFollowUpDate)
                    put("adminInstructions", p.adminInstructions)
                    put("pendingDocumentStatus", p.pendingDocumentStatus)
                    put("pendingLabStatus", p.pendingLabStatus)
                    put("documentCollectionStatus", p.documentCollectionStatus)
                    put("checklist", JSONArray().apply {
                        p.checklist.forEach { i -> put(JSONObject().put("id", i.id).put("label", i.label).put("state", i.state.name)) }
                    })
                    put("questionsForNextVisit", p.questionsForNextVisit)
                    put("privateNotes", p.privateNotes)
                    put("localReminderEnabled", p.localReminderEnabled)
                    put("localReminderLabel", p.localReminderLabel)
                    put("timeline", encodeTimeline(p.timeline))
                    put("dataSource", p.dataSource)
                })
            }
        })

        root.put("guidedState", JSONObject().apply {
            put("started", s.guidedState.started)
            put("currentStepIndex", s.guidedState.currentStepIndex)
            put("completedStepIds", JSONArray(s.guidedState.completedStepIds.toList()))
        })

        return root.toString()
    }

    fun decode(raw: String): DemoSandboxState {
        val root = JSONObject(raw)
        val clinics = parseArray(root.optJSONArray("clinics")) { o ->
            val accObj = o.optJSONObject("accessibility") ?: JSONObject()
            val accMap = LinkedHashMap<AccessibilityFeature, AccessibilityState>()
            for (f in AccessibilityFeature.entries) {
                accMap[f] = AccessibilityState.entries.find { it.name == accObj.optString(f.name) } ?: AccessibilityState.NOT_VERIFIED
            }
            DemoClinic(
                id = o.getString("id"),
                name = o.getString("name"),
                address = o.getString("address"),
                illustrativeDistrict = o.optString("illustrativeDistrict"),
                schematicX = o.optDouble("schematicX", 0.5).toFloat(),
                schematicY = o.optDouble("schematicY", 0.5).toFloat(),
                clinicStatus = DemoClinicStatus.entries.find { it.name == o.optString("clinicStatus") } ?: DemoClinicStatus.UNKNOWN,
                openingHour = o.optInt("openingHour", 8),
                closingHour = o.optInt("closingHour", 18),
                pulseUpdatedAtMs = o.optLong("pulseUpdatedAtMs"),
                accessibility = accMap,
                accessibilityNotes = o.optString("accessibilityNotes"),
                languages = parseStrings(o.optJSONArray("languages")),
                contactPhone = o.optString("contactPhone"),
                requiredDocuments = parseStrings(o.optJSONArray("requiredDocuments")),
                arrivalInstructions = o.optString("arrivalInstructions"),
                feedbackSummary = o.optString("feedbackSummary"),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val doctors = parseArray(root.optJSONArray("doctors")) { o ->
            DemoDoctor(
                id = o.getString("id"),
                clinicId = o.getString("clinicId"),
                fullName = o.getString("fullName"),
                specialty = o.getString("specialty"),
                languages = parseStrings(o.optJSONArray("languages")),
                available = o.optBoolean("available", true),
                statusKnown = o.optBoolean("statusKnown", true),
                statusUpdatedAtMs = o.optLong("statusUpdatedAtMs"),
                demoWindows = parseStrings(o.optJSONArray("demoWindows")),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val services = parseArray(root.optJSONArray("services")) { o ->
            DemoService(
                id = o.getString("id"),
                clinicId = o.getString("clinicId"),
                name = o.getString("name"),
                description = o.optString("description"),
                specialty = o.optString("specialty"),
                state = ServiceAvailabilityState.entries.find { it.name == o.optString("state") } ?: ServiceAvailabilityState.UNKNOWN,
                operatingHours = o.optString("operatingHours"),
                demoPriceUzs = o.optLong("demoPriceUzs"),
                appointmentRequired = o.optBoolean("appointmentRequired"),
                estimatedWindow = o.optString("estimatedWindow"),
                lastUpdatedAtMs = o.optLong("lastUpdatedAtMs"),
                note = o.optString("note"),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val appointments = parseArray(root.optJSONArray("appointments")) { o ->
            DemoAppointment(
                id = o.getString("id"),
                confirmationRef = o.getString("confirmationRef"),
                clinicId = o.getString("clinicId"),
                doctorId = o.getString("doctorId"),
                serviceId = o.getString("serviceId"),
                status = DemoAppointmentStatus.entries.find { it.name == o.optString("status") } ?: DemoAppointmentStatus.PENDING,
                scheduledDateLabel = o.optString("scheduledDateLabel"),
                scheduledWindowLabel = o.optString("scheduledWindowLabel"),
                arrivalHourLocal = o.optInt("arrivalHourLocal", 10),
                arrivalMinuteLocal = o.optInt("arrivalMinuteLocal", 0),
                illustrativeTravelMinutes = o.optInt("illustrativeTravelMinutes", 15),
                requiredDocsComplete = o.optBoolean("requiredDocsComplete", false),
                selectedAccessibilityNeeds = parseStrings(o.optJSONArray("selectedAccessibilityNeeds"))
                    .mapNotNull { n -> AccessibilityFeature.entries.find { it.name == n } }.toSet(),
                patientNotes = o.optString("patientNotes"),
                prepChecklist = parseArray(o.optJSONArray("prepChecklist")) { i ->
                    DemoChecklistItem(i.getString("id"), i.getString("label"), i.optBoolean("done"))
                },
                recoveryState = RecoveryState.entries.find { it.name == o.optString("recoveryState") } ?: RecoveryState.NONE,
                disruptionScenario = if (o.isNull("disruptionScenario")) null else DisruptionScenario.entries.find { it.name == o.optString("disruptionScenario") },
                disruptionReason = o.optString("disruptionReason"),
                originalClinicName = o.optString("originalClinicName"),
                timeline = decodeTimeline(o.optJSONArray("timeline")),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val companions = parseArray(root.optJSONArray("companions")) { o ->
            DemoCompanion(
                id = o.getString("id"),
                name = o.getString("name"),
                relationship = o.optString("relationship"),
                invited = o.optBoolean("invited", true),
                active = o.optBoolean("active", true),
                permissions = parseStrings(o.optJSONArray("permissions"))
                    .mapNotNull { n -> CarePermission.entries.find { it.name == n } }.toSet(),
                addedAtMs = o.optLong("addedAtMs"),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val shareHistory = parseArray(root.optJSONArray("shareHistory")) { o ->
            DemoShareEvent(
                id = o.getString("id"),
                companionId = o.getString("companionId"),
                companionName = o.optString("companionName"),
                action = o.optString("action"),
                details = o.optString("details"),
                timestampMs = o.optLong("timestampMs")
            )
        }
        val followUps = parseArray(root.optJSONArray("followUpPlans")) { o ->
            DemoFollowUpPlan(
                id = o.getString("id"),
                appointmentId = o.getString("appointmentId"),
                clinicId = o.getString("clinicId"),
                clinicName = o.optString("clinicName"),
                doctorName = o.optString("doctorName"),
                suggestedFollowUpDate = o.optString("suggestedFollowUpDate"),
                adminInstructions = o.optString("adminInstructions"),
                pendingDocumentStatus = o.optString("pendingDocumentStatus"),
                pendingLabStatus = o.optString("pendingLabStatus"),
                documentCollectionStatus = o.optString("documentCollectionStatus"),
                checklist = parseArray(o.optJSONArray("checklist")) { i ->
                    DemoFollowUpItem(
                        i.getString("id"),
                        i.getString("label"),
                        FollowUpItemState.entries.find { it.name == i.optString("state") } ?: FollowUpItemState.PENDING
                    )
                },
                questionsForNextVisit = o.optString("questionsForNextVisit"),
                privateNotes = o.optString("privateNotes"),
                localReminderEnabled = o.optBoolean("localReminderEnabled"),
                localReminderLabel = o.optString("localReminderLabel"),
                timeline = decodeTimeline(o.optJSONArray("timeline")),
                dataSource = o.optString("dataSource", "DEMO_DATA")
            )
        }
        val gs = root.optJSONObject("guidedState")
        val guided = if (gs != null) {
            DemoGuidedState(
                started = gs.optBoolean("started", false),
                currentStepIndex = gs.optInt("currentStepIndex", 0),
                completedStepIds = parseStrings(gs.optJSONArray("completedStepIds")).toSet()
            )
        } else DemoGuidedState()

        return DemoSandboxState(
            baseTimestampMs = root.optLong("baseTimestampMs", 1_767_090_000_000L),
            clinics = clinics,
            doctors = doctors,
            services = services,
            appointments = appointments,
            companions = companions,
            shareHistory = shareHistory,
            followUpPlans = followUps,
            guidedState = guided
        )
    }

    private fun encodeTimeline(list: List<DemoTimelineEvent>) = JSONArray().apply {
        list.forEach { e ->
            put(JSONObject().put("id", e.id).put("title", e.title).put("detail", e.detail).put("timestampMs", e.timestampMs))
        }
    }

    private fun decodeTimeline(arr: JSONArray?): List<DemoTimelineEvent> = parseArray(arr) { e ->
        DemoTimelineEvent(e.getString("id"), e.optString("title"), e.optString("detail"), e.optLong("timestampMs"))
    }

    private fun <T> parseArray(arr: JSONArray?, fn: (JSONObject) -> T): List<T> {
        if (arr == null) return emptyList()
        val out = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) out.add(fn(arr.getJSONObject(i)))
        return out
    }

    private fun parseStrings(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) out.add(arr.optString(i))
        return out
    }
}
