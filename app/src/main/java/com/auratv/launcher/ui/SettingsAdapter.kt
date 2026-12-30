package com.auratv.launcher.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.auratv.launcher.databinding.ItemSettingEntryBinding

data class SettingEntry(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val badge: String = "",
    val onClick: () -> Unit
)

class SettingsAdapter(
    private var entries: List<SettingEntry> = emptyList()
) : RecyclerView.Adapter<SettingsAdapter.SettingViewHolder>() {

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = entries[position].id.hashCode().toLong()

    fun submitList(newList: List<SettingEntry>) {
        entries = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SettingViewHolder {
        val binding = ItemSettingEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return SettingViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SettingViewHolder, position: Int) {
        holder.bind(entries[position])
    }

    override fun getItemCount(): Int = entries.size

    inner class SettingViewHolder(private val binding: ItemSettingEntryBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SettingEntry) {
            binding.tvSettingTitle.text = item.title
            if (item.subtitle.isEmpty()) {
                binding.tvSettingSubtitle.visibility = View.GONE
            } else {
                binding.tvSettingSubtitle.visibility = View.VISIBLE
                binding.tvSettingSubtitle.text = item.subtitle
            }
            if (item.badge.isEmpty()) {
                binding.tvSettingBadge.visibility = View.GONE
            } else {
                binding.tvSettingBadge.visibility = View.VISIBLE
                binding.tvSettingBadge.text = item.badge
            }
            binding.root.setOnClickListener { item.onClick() }
        }
    }
}
