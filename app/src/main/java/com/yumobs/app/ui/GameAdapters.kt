package com.yumobs.app.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.yumobs.app.R
import com.yumobs.app.databinding.ItemAddGameBinding
import com.yumobs.app.databinding.ItemGameCardBinding
import com.yumobs.app.databinding.ItemPickerAppBinding
import com.yumobs.app.model.SavedGame

class AddedGamesAdapter(
    private val pm: PackageManager,
    private val onGameClick: (SavedGame) -> Unit,
    private val onGameRemove: (SavedGame) -> Unit,
    private val onAddClick: () -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<SavedGame>()

    companion object {
        private const val TYPE_GAME = 0
        private const val TYPE_ADD = 1
    }

    fun submitList(newList: List<SavedGame>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size + 1

    override fun getItemViewType(position: Int): Int {
        return if (position < items.size) TYPE_GAME else TYPE_ADD
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_GAME) {
            GameViewHolder(ItemGameCardBinding.inflate(inflater, parent, false))
        } else {
            AddViewHolder(ItemAddGameBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is GameViewHolder && position < items.size) {
            val game = items[position]
            holder.binding.tvGameName.text = game.name
            val icon = try {
                pm.getApplicationIcon(game.packageName)
            } catch (_: Exception) {
                holder.itemView.context.getDrawable(R.drawable.ic_yumobs_logo)
            }
            holder.binding.ivGameIcon.setImageDrawable(icon)
            holder.binding.root.setOnClickListener { onGameClick(game) }
            holder.binding.btnRemoveGame.setOnClickListener { onGameRemove(game) }
        } else if (holder is AddViewHolder) {
            holder.binding.root.setOnClickListener { onAddClick() }
        }
    }

    class GameViewHolder(val binding: ItemGameCardBinding) : RecyclerView.ViewHolder(binding.root)
    class AddViewHolder(val binding: ItemAddGameBinding) : RecyclerView.ViewHolder(binding.root)
}

data class PickerAppInfo(
    val name: String,
    val packageName: String,
    val icon: Drawable
)

class AppPickerAdapter(
    private val onSelect: (PickerAppInfo) -> Unit
) : RecyclerView.Adapter<AppPickerAdapter.PickerVH>() {

    private var allApps = listOf<PickerAppInfo>()
    private var filteredApps = listOf<PickerAppInfo>()

    fun submitApps(apps: List<PickerAppInfo>) {
        allApps = apps
        filteredApps = apps
        notifyDataSetChanged()
    }

    fun filter(query: String) {
        val q = query.trim().lowercase()
        filteredApps = if (q.isEmpty()) {
            allApps
        } else {
            allApps.filter {
                it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = filteredApps.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PickerVH {
        val binding = ItemPickerAppBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return PickerVH(binding)
    }

    override fun onBindViewHolder(holder: PickerVH, position: Int) {
        val app = filteredApps[position]
        holder.binding.tvAppName.text = app.name
        holder.binding.tvPackageName.text = app.packageName
        holder.binding.ivAppIcon.setImageDrawable(app.icon)
        holder.binding.root.setOnClickListener { onSelect(app) }
    }

    class PickerVH(val binding: ItemPickerAppBinding) : RecyclerView.ViewHolder(binding.root)
}
