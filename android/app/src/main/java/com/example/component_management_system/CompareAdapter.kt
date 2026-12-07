package com.example.component_management_system

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.example.component_management_system.data.CompareItem
import com.example.component_management_system.databinding.ItemCompareBinding

class CompareAdapter : RecyclerView.Adapter<CompareAdapter.ViewHolder>() {

    private val items = mutableListOf<CompareItem>()

    fun submit(list: List<CompareItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemCompareBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCompareBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        with(holder.binding) {
            txtCompareModel.text = item.comment.ifBlank { "-" }
            val des = item.designator.take(40).ifBlank { "—" }
            txtCompareMeta.text = "${item.footprint.ifBlank { "—" }} · 需求 ${item.needTotal} · 库存 ${item.stock} · 位号 $des"
            txtCompareBuy.text = if (item.buyNeed > 0) "缺 ${item.buyNeed}" else "充足"
            txtCompareBuy.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (item.buyNeed > 0) R.color.elem_bad else R.color.elem_good,
                )
            )
            val statusColorRes = when (item.status) {
                "ok", "enough" -> R.color.elem_good
                "extra_purchase", "extra" -> R.color.elem_warn
                "unknown" -> R.color.elem_muted
                else -> R.color.elem_bad
            }
            val statusColor = ContextCompat.getColor(context, statusColorRes)
            txtCompareStatus.text = item.statusLabel
            txtCompareStatus.setTextColor(statusColor)
            txtCompareStatus.background = ContextCompat.getDrawable(context, R.drawable.bg_status_pill)
            txtCompareStatus.backgroundTintList =
                ColorStateList.valueOf(ColorUtils.setAlphaComponent(statusColor, 34))
        }
        Lang.apply(holder.itemView)
    }

    override fun getItemCount(): Int = items.size
}
