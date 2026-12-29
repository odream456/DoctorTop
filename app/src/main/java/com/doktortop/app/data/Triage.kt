package com.doktortop.app.data

/**
 * Safe, non-diagnostic care-area navigation helper.
 *
 * Medical Safety Note:
 * Previous prototype versions included an unvalidated 3-question urgency scorer that
 * could reassure patients with "Mild — rest and drink fluids." That unvalidated clinical
 * triage logic has been intentionally removed. DoctorTop is a healthcare access platform
 * (never a diagnostic or clinical triage tool). For any emergency, users are directed
 * immediately to local emergency services (103 in Uzbekistan).
 */
object SpecialtyGuide {
    data class CareCategory(
        val specialtyKey: String,
        val titleRes: Int,
        val subtitleRes: Int
    )

    fun categories(): List<CareCategory> = listOf(
        CareCategory("therapist", com.doktortop.app.R.string.sp_therapist, com.doktortop.app.R.string.cat_therapist_sub),
        CareCategory("cardiologist", com.doktortop.app.R.string.sp_cardiologist, com.doktortop.app.R.string.cat_cardio_sub),
        CareCategory("pediatrician", com.doktortop.app.R.string.sp_pediatrician, com.doktortop.app.R.string.cat_peds_sub),
        CareCategory("neurologist", com.doktortop.app.R.string.sp_neurologist, com.doktortop.app.R.string.cat_neuro_sub),
        CareCategory("orthopedist", com.doktortop.app.R.string.sp_orthopedist, com.doktortop.app.R.string.cat_ortho_sub),
        CareCategory("gynecologist", com.doktortop.app.R.string.sp_gynecologist, com.doktortop.app.R.string.cat_gyn_sub),
        CareCategory("gastroenterologist", com.doktortop.app.R.string.sp_gastroenterologist, com.doktortop.app.R.string.cat_gastro_sub),
        CareCategory("dermatologist", com.doktortop.app.R.string.sp_dermatologist, com.doktortop.app.R.string.cat_derm_sub),
        CareCategory("dentist", com.doktortop.app.R.string.sp_dentist, com.doktortop.app.R.string.cat_dentist_sub),
        CareCategory("ophthalmologist", com.doktortop.app.R.string.sp_ophthalmologist, com.doktortop.app.R.string.cat_oph_sub)
    )
}
