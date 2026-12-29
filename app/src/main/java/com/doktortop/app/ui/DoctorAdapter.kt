package com.doktortop.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.R
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.DoctorProfile
import com.doktortop.app.data.Rules
import com.doktortop.app.data.Specialties
import com.doktortop.app.util.Geo
import com.doktortop.app.util.IntlFormat
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

class DoctorAdapter(
    private var items: List<DoctorProfile>,
    private val onClick: (DoctorProfile) -> Unit,
    private val onDirections: (DoctorProfile) -> Unit,
    private val onConfirm: (DoctorProfile) -> Unit
) : RecyclerView.Adapter<DoctorAdapter.VH>() {

    fun submit(newItems: List<DoctorProfile>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_doctor, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) =
        holder.bind(items[position], onClick, onDirections, onConfirm)

    override fun getItemCount(): Int = items.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvInitials: TextView = view.findViewById(R.id.tvAvatarInitials)
        private val tvName: TextView = view.findViewById(R.id.tvDoctorName)
        private val tvSpecialty: TextView = view.findViewById(R.id.tvSpecialtyLine)
        private val tvClinicBadge: TextView = view.findViewById(R.id.tvClinicStatusBadge)
        private val tvOnSiteBadge: TextView = view.findViewById(R.id.tvOnSiteBadge)
        private val tvWalkInBadge: TextView = view.findViewById(R.id.tvWalkInBadge)
        private val tvFreshness: TextView = view.findViewById(R.id.tvFreshnessLine)
        private val tvHospital: TextView = view.findViewById(R.id.tvHospital)
        private val tvMeta: TextView = view.findViewById(R.id.tvMetaRow)
        private val btnDirections: MaterialButton = view.findViewById(R.id.btnDirections)
        private val btnConfirm: MaterialButton = view.findViewById(R.id.btnConfirmTravel)

        fun bind(
            doc: DoctorProfile,
            onClick: (DoctorProfile) -> Unit,
            onDirections: (DoctorProfile) -> Unit,
            onConfirm: (DoctorProfile) -> Unit
        ) {
            val ctx = itemView.context
            val av = doc.availability

            tvInitials.text = doc.initials
            tvName.text = doc.fullName
            val qualTag = when (doc.qualificationStatus) {
                "VERIFIED" -> ctx.getString(R.string.qual_verified_tag)
                "DEMO" -> ctx.getString(R.string.qual_demo_tag)
                else -> ctx.getString(R.string.qual_unverified_tag)
            }
            tvSpecialty.text = "${ctx.getString(Specialties.label(doc.specialty))} · $qualTag"

            tvClinicBadge.text = UiHelper.clinicStatusLabel(ctx, av.clinicStatus)
            when (av.clinicStatus) {
                ClinicStatus.OPEN -> {
                    tvClinicBadge.setBackgroundResource(R.drawable.bg_badge_on)
                    tvClinicBadge.setTextColor(ctx.getColor(R.color.status_green))
                }
                ClinicStatus.CLOSED, ClinicStatus.TEMPORARILY_CLOSED -> {
                    tvClinicBadge.setBackgroundResource(R.drawable.bg_badge_err)
                    tvClinicBadge.setTextColor(ctx.getColor(R.color.status_red))
                }
                ClinicStatus.UNCONFIRMED -> {
                    tvClinicBadge.setBackgroundResource(R.drawable.bg_badge_warn)
                    tvClinicBadge.setTextColor(ctx.getColor(R.color.status_amber))
                }
            }

            tvOnSiteBadge.text = UiHelper.onSiteLabel(ctx, av)
            if (av.doctorVerifiedOnSite) {
                tvOnSiteBadge.setBackgroundResource(R.drawable.bg_badge_on)
                tvOnSiteBadge.setTextColor(ctx.getColor(R.color.status_green))
            } else {
                tvOnSiteBadge.setBackgroundResource(R.drawable.bg_badge_off)
                tvOnSiteBadge.setTextColor(ctx.getColor(R.color.status_neutral))
            }

            tvWalkInBadge.text = UiHelper.walkInLabel(ctx, av)
            when {
                av.acceptingWalkInsNow -> {
                    tvWalkInBadge.setBackgroundResource(R.drawable.bg_badge_on)
                    tvWalkInBadge.setTextColor(ctx.getColor(R.color.status_green))
                }
                av.walkInStatus.name == "BUSY" || av.walkInStatus.name == "ON_BREAK" -> {
                    tvWalkInBadge.setBackgroundResource(R.drawable.bg_badge_warn)
                    tvWalkInBadge.setTextColor(ctx.getColor(R.color.status_amber))
                }
                else -> {
                    tvWalkInBadge.setBackgroundResource(R.drawable.bg_badge_off)
                    tvWalkInBadge.setTextColor(ctx.getColor(R.color.status_neutral))
                }
            }

            tvFreshness.text = UiHelper.freshnessLabel(ctx, av)
            tvHospital.text = "${doc.clinic.name} · ${doc.clinic.locationSummary()}"

            val distStr = doc.distanceKm?.let { km ->
                val mins = Rules.estimatedDriveMinutes(km)
                "${ctx.getString(R.string.distance_km, Geo.format1(km))} (~${mins}m)"
            } ?: ""
            val langs = doc.languages.joinToString("/").uppercase()
            val feeStr = doc.consultationFee?.takeIf { it.verified }?.let {
                IntlFormat.formatMoney(it.minorUnits, it.currencyCode)
            } ?: ctx.getString(R.string.fee_unverified_short)
            tvMeta.text = listOf(distStr, langs, feeStr).filter { it.isNotBlank() }.joinToString(" · ")

            btnConfirm.isEnabled = av.acceptingWalkInsNow
            btnConfirm.alpha = if (av.acceptingWalkInsNow) 1f else 0.45f

            itemView.setOnClickListener { onClick(doc) }
            btnDirections.setOnClickListener { onDirections(doc) }
            btnConfirm.setOnClickListener { onConfirm(doc) }
        }
    }
}
