package com.madmax.player.adapters.home.main

import com.madmax.player.R
import com.madmax.player.core.ui.ProximaOptions
import com.madmax.player.core.ui.Skins
import com.madmax.player.preferences.ProximaPreferences
import com.madmax.player.preferences.UserInterfacePreferences
import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.AdapterHomeSimpleBinding
import com.madmax.player.databinding.AdapterHomeSimpleGridBinding
import com.madmax.player.databinding.AdapterHomeSimpleGroupBinding
import com.madmax.player.decorations.overscroll.VerticalListViewHolder
import com.madmax.player.viewmodels.panels.SimpleHomeViewModel.Companion.Group
import com.madmax.player.viewmodels.panels.SimpleHomeViewModel.Companion.Panel

class AdapterSimpleHome(private val data: MutableList<Any>) : RecyclerView.Adapter<VerticalListViewHolder>() {

    private var adapterSimpleHomeCallbacks: AdapterSimpleHomeCallbacks? = null
    private var layoutType: Int = CommonPreferencesConstants.GRID_TYPE_LIST

    /** Row counts by the row's title string id (R.string.songs -> "1,234"). */
    private var counts: Map<Int, String> = emptyMap()

    @SuppressLint("NotifyDataSetChanged")
    fun setCounts(newCounts: Map<Int, String>) {
        if (newCounts == counts) return
        counts = newCounts
        notifyDataSetChanged()
    }

    fun setLayoutType(type: Int) {
        layoutType = type
        notifyItemRangeChanged(0, itemCount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VerticalListViewHolder {
        return when (viewType) {
            VIEW_TYPE_GRID -> {
                GridHolder(AdapterHomeSimpleGridBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
            VIEW_TYPE_GROUP -> {
                GroupHolder(AdapterHomeSimpleGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
            // The Proxima skin's rows use their own layout with the same ids.
            VIEW_TYPE_SIMPLE_PROXIMA -> {
                SimpleHolder(AdapterHomeSimpleBinding.bind(LayoutInflater.from(parent.context)
                        .inflate(R.layout.adapter_home_simple_proxima, parent, false)))
            }
            else -> {
                SimpleHolder(AdapterHomeSimpleBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: VerticalListViewHolder, position: Int) {
        when (holder) {
            is GridHolder -> {
                val dataItem = data[position] as Panel
                holder.binding.title.text = holder.context.getString(dataItem.titleResId)
                holder.binding.icon.setImageResource(dataItem.iconResId)
                if (UserInterfacePreferences.getSkin() == Skins.SKIN_PROXIMA) {
                    holder.binding.container.setBackgroundResource(R.drawable.bg_proxima_row)
                    applyProximaIconTile(holder.binding.icon, holder.context.resources.displayMetrics.density)
                } else {
                    holder.binding.container.background = null
                    holder.binding.icon.setTileShape(-1f, false)
                }

                holder.binding.container.setOnClickListener {
                    adapterSimpleHomeCallbacks?.onItemClicked(dataItem, holder.bindingAdapterPosition, holder.binding.container)
                }
            }
            is SimpleHolder -> {
                val dataItem = data[position] as Panel
                holder.binding.title.text = holder.context.getString(dataItem.titleResId)
                holder.binding.icon.setImageResource(dataItem.iconResId)
                if (getItemViewType(position) == VIEW_TYPE_SIMPLE_PROXIMA) {
                    applyProximaIconTile(holder.binding.icon, holder.context.resources.displayMetrics.density)
                }
                val count = counts[dataItem.titleResId].orEmpty()
                holder.binding.count.text = count
                // No number: no empty pill (Proxima rows draw a background behind it).
                holder.binding.count.visibility = if (count.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE

                holder.binding.container.setOnClickListener {
                    adapterSimpleHomeCallbacks?.onItemClicked(dataItem, holder.bindingAdapterPosition, holder.binding.container)
                }
            }
            is GroupHolder -> {
                val dataItem = data[position] as Group
                holder.binding.groupTitle.text = holder.context.getString(dataItem.titleResId)
            }
        }
    }

    override fun getItemCount(): Int {
        return data.size
    }

    override fun getItemViewType(position: Int): Int {
        return when {
            data[position] is Group -> VIEW_TYPE_GROUP
            layoutType == CommonPreferencesConstants.GRID_TYPE_GRID -> VIEW_TYPE_GRID
            UserInterfacePreferences.getSkin() == Skins.SKIN_PROXIMA -> VIEW_TYPE_SIMPLE_PROXIMA
            else -> VIEW_TYPE_SIMPLE
        }
    }

    private fun applyProximaIconTile(
            icon: com.madmax.player.decorations.highlight.HighlightIcon,
            density: Float
    ) {
        when (ProximaPreferences.getLibraryIcons()) {
            ProximaOptions.ICONS_CIRCLE -> icon.setTileShape(PROXIMA_TILE_CIRCLE_DP * density, false)
            ProximaOptions.ICONS_PLAIN -> icon.setTileShape(-1f, true)
            else -> icon.setTileShape(-1f, false) // follows the app's corner setting
        }
    }

    inner class SimpleHolder(val binding: AdapterHomeSimpleBinding) : VerticalListViewHolder(binding.root)

    inner class GridHolder(val binding: AdapterHomeSimpleGridBinding) : VerticalListViewHolder(binding.root)

    inner class GroupHolder(val binding: AdapterHomeSimpleGroupBinding) : VerticalListViewHolder(binding.root)

    fun setAdapterSimpleHomeCallbacks(adapterSimpleHomeCallbacks: AdapterSimpleHomeCallbacks) {
        this.adapterSimpleHomeCallbacks = adapterSimpleHomeCallbacks
    }

    companion object {
        private const val VIEW_TYPE_SIMPLE = 1
        private const val VIEW_TYPE_GRID = 2
        const val VIEW_TYPE_GROUP = 3
        private const val VIEW_TYPE_SIMPLE_PROXIMA = 4
        private const val PROXIMA_TILE_CIRCLE_DP = 24f // half the 48dp tile

        interface AdapterSimpleHomeCallbacks : GeneralAdapterCallbacks {
            fun onItemClicked(panel: Panel, position: Int, view: View)
        }
    }
}
