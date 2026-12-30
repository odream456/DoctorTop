package com.doktortop.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.R
import com.doktortop.app.data.Clinic
import com.doktortop.app.data.ClinicStatus
import com.doktortop.app.data.Rules
import com.doktortop.app.util.Geo
import com.doktortop.app.util.UiHelper
import com.google.android.material.button.MaterialButton

class PlaceAdapter(
    private var clinics: List<Clinic>,
    private val onSelect: (Int) -> Unit,
    private val onDoctors: (Clinic) -> Unit,
    private val onDirections: (Clinic) -> Unit
) : RecyclerView.Adapter<PlaceAdapter.VH>() {

    var selected = -1

    fun submit(newClinics: List<Clinic>) {
        clinics = newClinics
        selected = -1
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_place, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val c = clinics[position]
        val ctx = holder.itemView.context

        holder.itemView.setBackgroundResource(
            if (position == selected) R.drawable.bg_card_selected else R.drawable.bg_card
        )
        holder.tvName.text = c.name
        val km = c.distanceKm ?: 0.0
        val mins = Rules.estimatedDriveMinutes(km)
        holder.tvDistance.text = "📍 ${ctx.getString(R.string.distance_km, Geo.format1(km))} (~${mins}m) · ${c.address}\n${c.contactPhone}"

        val openText = UiHelper.clinicStatusLabel(ctx, c.clinicStatus)
        holder.tvStatus.text = "$openText · ${ctx.getString(R.string.clinic_verified_walkin_counts, c.verifiedOnSiteCount, c.acceptingWalkInsCount)}"
        holder.tvStatus.setTextColor(
            ctx.getColor(
                when {
                    c.acceptingWalkInsCount > 0 -> R.color.status_green
                    c.clinicStatus == ClinicStatus.OPEN -> R.color.heading_text
                    else -> R.color.text_muted
                }
            )
        )

        holder.itemView.setOnClickListener { onSelect(position) }
        holder.btnDoctors.setOnClickListener { onDoctors(c) }
        holder.btnDirections.setOnClickListener { onDirections(c) }
    }

    override fun getItemCount(): Int = clinics.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvPlaceName)
        val tvDistance: TextView = view.findViewById(R.id.tvPlaceDistance)
        val tvStatus: TextView = view.findViewById(R.id.tvPlaceStatus)
        val btnDoctors: MaterialButton = view.findViewById(R.id.btnPlaceDoctors)
        val btnDirections: MaterialButton = view.findViewById(R.id.btnPlaceDirections)
    }
}
