package com.funeingresos.app

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView

data class DockItem(
    val iconOutline: Int,
    val iconFilled: Int,
    val contentDesc: String,
    val screenIndex: Int
)

class DockAdapter(
    private val items: List<DockItem>,
    private val onItemClick: (Int) -> Unit
) : RecyclerView.Adapter<DockAdapter.ViewHolder>() {

    private var selectedPosition = 0

    inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.iv_icon)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_dock, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val isSelected = position == selectedPosition

        holder.ivIcon.setImageResource(if (isSelected) item.iconFilled else item.iconOutline)
        holder.ivIcon.setColorFilter(
            if (isSelected) Color.WHITE else Color.parseColor("#8E8E93")
        )
        holder.ivIcon.contentDescription = item.contentDesc
        holder.itemView.setOnClickListener { onItemClick(item.screenIndex) }
    }

    override fun getItemCount(): Int = items.size

    fun setSelectedPosition(position: Int) {
        val oldPosition = selectedPosition
        selectedPosition = position
        notifyItemChanged(oldPosition)
        notifyItemChanged(selectedPosition)
    }
}