package com.example.component_management_system

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.example.component_management_system.data.BinItem
import com.example.component_management_system.databinding.ItemBinBinding

class BinAdapter(
    private val onClick: (BinItem) -> Unit,
) : RecyclerView.Adapter<BinAdapter.ViewHolder>() {

    private val items = mutableListOf<BinItem>()

    fun submit(list: List<BinItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemBinBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemBinBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        with(holder.binding) {
            txtBinCode.text = item.code
            txtBinName.text = item.name.ifBlank { "料盒 ${item.code}" }
            txtBinMeta.text = "${item.count} 种 · 在库 ${item.stock}" +
                if (item.warn > 0) " · ${item.warn} 项待处理" else ""
            val (label, colorRes) = when (item.health) {
                "bad" -> "缺货" to R.color.elem_bad
                "warn" -> "需补货" to R.color.elem_warn
                "blank" -> "空置" to R.color.elem_dim
                else -> "正常" to R.color.elem_good
            }
            val color = ContextCompat.getColor(context, colorRes)
            txtBinHealth.text = label
            txtBinHealth.setTextColor(color)
            txtBinHealth.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(color, 34))
            root.setOnClickListener { onClick(item) }
        }
        Lang.apply(holder.itemView)
    }

    override fun getItemCount(): Int = items.size
}
