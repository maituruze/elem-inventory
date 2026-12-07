package com.example.component_management_system

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.example.component_management_system.data.PartItem
import com.example.component_management_system.databinding.ItemPartBinding

class PartAdapter(
    private val showEdit: Boolean = false,
    private val onEdit: (PartItem) -> Unit = {},
    private val onCustomAdjust: (PartItem) -> Unit,
) : RecyclerView.Adapter<PartAdapter.ViewHolder>() {

    private val items = mutableListOf<PartItem>()

    fun submit(list: List<PartItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemPartBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPartBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val part = items[position]
        val context = holder.itemView.context
        with(holder.binding) {
            txtComment.text = part.comment
            txtCategory.text = part.category.ifBlank { "未分类" }
            txtFootprint.text = part.footprint.ifBlank { "—" }
            txtStock.text = "${part.stock}"
            val meta = buildList {
                add("位号 ${part.designator.ifBlank { "—" }}")
                add("库位 ${part.location.ifBlank { "—" }}")
                if (part.price > 0) add("¥${"%.2f".format(part.price)}")
            }.joinToString(" · ")
            txtMeta.text = meta

            val statusColor = when (part.status) {
                "bad" -> R.color.elem_bad
                "warn" -> R.color.elem_warn
                else -> R.color.elem_good
            }
            val color = ContextCompat.getColor(context, statusColor)
            txtStatus.setTextColor(color)
            txtStatus.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 34))
            txtStock.setTextColor(
                if (part.status == "bad") color else ContextCompat.getColor(context, R.color.elem_text)
            )
            when (part.status) {
                "bad" -> txtStatus.text = "缺货"
                "warn" -> txtStatus.text = "低库存"
                else -> txtStatus.text = "正常"
            }
            btnAdjust.setOnClickListener { onCustomAdjust(part) }
            btnEdit.visibility = if (showEdit) android.view.View.VISIBLE else android.view.View.GONE
            btnEdit.setOnClickListener { onEdit(part) }
        }
        Lang.apply(holder.itemView)
    }

    override fun getItemCount(): Int = items.size
}
