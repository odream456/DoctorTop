package com.doktortop.app.data

import androidx.annotation.StringRes
import com.doktortop.app.R

/**
 * Medical specialties directory for DoctorTop.
 * Strictly used for non-diagnostic search & filtering — NEVER for AI diagnosis,
 * automated disease prediction, or unvalidated symptom severity scoring.
 */
object Specialties {
    val all = listOf(
        "therapist", "cardiologist", "pediatrician", "neurologist", "orthopedist",
        "gynecologist", "gastroenterologist", "dermatologist", "dentist", "ophthalmologist"
    )

    @StringRes
    fun label(key: String): Int = when (key.lowercase()) {
        "therapist" -> R.string.sp_therapist
        "neurologist" -> R.string.sp_neurologist
        "cardiologist" -> R.string.sp_cardiologist
        "pediatrician" -> R.string.sp_pediatrician
        "orthopedist" -> R.string.sp_orthopedist
        "gynecologist" -> R.string.sp_gynecologist
        "gastroenterologist" -> R.string.sp_gastroenterologist
        "dermatologist" -> R.string.sp_dermatologist
        "dentist" -> R.string.sp_dentist
        "ophthalmologist" -> R.string.sp_ophthalmologist
        else -> R.string.sp_therapist
    }
}
