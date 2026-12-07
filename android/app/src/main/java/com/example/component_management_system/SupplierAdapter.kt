package com.example.component_management_system

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.component_management_system.data.SupplierItem
import com.example.component_management_system.databinding.ItemSupplierBinding

class SupplierAdapter(
    private val onClick: (SupplierItem) -> Unit,
) : RecyclerView.Adapter<SupplierAdapter.ViewHolder>() {

    private val items = mutableListOf<SupplierItem>()

    fun submit(list: List<SupplierItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemSupplierBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSupplierBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        with(holder.binding) {
            txtSupplierName.text = item.name
            txtSupplierArchived.visibility = if (item.archived) View.VISIBLE else View.GONE
            txtSupplierTypes.text = if (item.types.isEmpty()) "商品类型：—" else item.types.joinToString(" · ")
            txtSupplierLink.text = item.link
            txtSupplierNote.text = item.note.ifBlank { "" }
            txtSupplierNote.visibility = if (item.note.isBlank()) View.GONE else View.VISIBLE
            root.setOnClickListener { onClick(item) }
        }
        Lang.apply(holder.itemView)
    }

    override fun getItemCount(): Int = items.size
}
