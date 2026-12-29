package com.doktortop.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.doktortop.app.R
import com.google.android.material.button.MaterialButton

class AdminAction(val label: String, val danger: Boolean, val run: () -> Unit)
class AdminRow(val title: String, val subtitle: String, val actions: List<AdminAction>)

class AdminAdapter(private var rows: List<AdminRow>) : RecyclerView.Adapter<AdminAdapter.VH>() {

    fun submit(newRows: List<AdminRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(rows[position])

    override fun getItemCount(): Int = rows.size

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        private val tvTitle: TextView = view.findViewById(R.id.tvAdminTitle)
        private val tvSubtitle: TextView = view.findViewById(R.id.tvAdminSubtitle)
        private val actionsRow: LinearLayout = view.findViewById(R.id.actionsRow)

        fun bind(row: AdminRow) {
            val ctx = itemView.context
            tvTitle.text = row.title
            tvSubtitle.text = row.subtitle
            actionsRow.removeAllViews()
            for (action in row.actions) {
                val b = LayoutInflater.from(ctx)
                    .inflate(R.layout.btn_action, actionsRow, false) as MaterialButton
                b.text = action.label
                if (action.danger) b.setTextColor(ctx.getColor(R.color.danger))
                b.setOnClickListener { action.run() }
                actionsRow.addView(b)
            }
        }
    }
}
