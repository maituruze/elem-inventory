package com.example.component_management_system

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.component_management_system.data.TransactionItem
import com.example.component_management_system.databinding.ItemTransactionBinding

class TransactionAdapter : RecyclerView.Adapter<TransactionAdapter.ViewHolder>() {

    private val items = mutableListOf<TransactionItem>()

    fun submit(list: List<TransactionItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    class ViewHolder(val binding: ItemTransactionBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemTransactionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context
        with(holder.binding) {
            val positive = item.changeQty >= 0
            txtTxChange.text = if (positive) "+${item.changeQty}" else "${item.changeQty}"
            txtTxChange.setTextColor(
                ContextCompat.getColor(context, if (positive) R.color.elem_good else R.color.elem_bad)
            )
            txtTxTitle.text = listOf(item.partNo, item.footprint)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .ifBlank { "-" }
            txtTxMeta.text = listOf(item.reason, item.username, item.createdAt)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            txtTxBalance.text = "结余 ${item.balance}"
        }
        Lang.apply(holder.itemView)
    }

    override fun getItemCount(): Int = items.size
}
