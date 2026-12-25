package com.madmax.player.adapters.ui.lists

import com.madmax.player.utils.queuedrag.QueueDragItem
import com.madmax.player.utils.queuedrag.QueueDragSource

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.AsyncDifferConfig
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import com.madmax.player.R
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.AdapterStyleGridBinding
import com.madmax.player.databinding.AdapterStyleLabelsBinding
import com.madmax.player.databinding.AdapterYearListBinding
import com.madmax.player.decorations.fastscroll.FastScrollAdapter
import com.madmax.player.decorations.overscroll.VerticalListViewHolder
import com.madmax.player.glide.util.AudioCoverUtils.loadArtCoverWithPayload
import com.madmax.player.preferences.YearPreferences
import com.madmax.player.repository.models.YearGroup
import com.madmax.player.shared.utils.ViewUtils.gone

class AdapterYear(initial: List<YearGroup>) : FastScrollAdapter<VerticalListViewHolder>(), QueueDragSource {

    private var callbacks: GeneralAdapterCallbacks? = null

    private val listUpdateCallback = object : ListUpdateCallback {
        override fun onInserted(position: Int, count: Int) {
            if (count > 100) notifyDataSetChanged()
            else notifyItemRangeInserted(position, count)
        }

        override fun onRemoved(position: Int, count: Int) {
            if (count > 100) notifyDataSetChanged()
            else notifyItemRangeRemoved(position, count)
        }

        override fun onMoved(fromPosition: Int, toPosition: Int) {
            notifyItemMoved(fromPosition, toPosition)
        }

        override fun onChanged(position: Int, count: Int, payload: Any?) {
            notifyItemRangeChanged(position, count, payload)
        }
    }

    private val diffCallback = object : DiffUtil.ItemCallback<YearGroup>() {
        override fun areItemsTheSame(oldItem: YearGroup, newItem: YearGroup) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: YearGroup, newItem: YearGroup) = oldItem == newItem
    }

    private val differ = AsyncListDiffer(
            listUpdateCallback,
            AsyncDifferConfig.Builder(diffCallback).build()
    )

    private val list: List<YearGroup> get() = differ.currentList

    init {
        setHasStableIds(true)
        differ.submitList(initial.toList())
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VerticalListViewHolder {
        return when (viewType) {
            CommonPreferencesConstants.GRID_TYPE_GRID -> {
                GridHolder(AdapterStyleGridBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
            CommonPreferencesConstants.GRID_TYPE_LABEL -> {
                LabelHolder(AdapterStyleLabelsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
            else -> {
                ListHolder(AdapterYearListBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            }
        }
    }

    override fun onBind(holder: VerticalListViewHolder, position: Int, isLightBind: Boolean) {
        val yearGroup = list[position]
        when (holder) {
            is GridHolder -> holder.bind(yearGroup, isLightBind)
            is ListHolder -> holder.bind(yearGroup, isLightBind)
            is LabelHolder -> holder.bind(yearGroup, isLightBind)
        }
    }

    override fun getItemId(position: Int): Long = list[position].id
    override fun getItemCount(): Int = list.size

    override fun queueDragItem(position: Int): QueueDragItem? =
            list.getOrNull(position)?.let { QueueDragItem.Paths(it.songPaths, QueueDragItem.Order.YEAR) }
    override fun getItemViewType(position: Int): Int {
        val mode = YearPreferences.getGridSize()
        return when {
            mode.isLabel -> CommonPreferencesConstants.GRID_TYPE_LABEL
            mode.isGrid -> CommonPreferencesConstants.GRID_TYPE_GRID
            else -> CommonPreferencesConstants.GRID_TYPE_LIST
        }
    }

    inner class GridHolder(private val binding: AdapterStyleGridBinding) : VerticalListViewHolder(binding.root) {
        fun bind(yearGroup: YearGroup, isLightBind: Boolean) {
            binding.title.text = yearGroup.year
            binding.secondaryDetail.text = context.resources.getQuantityString(
                    R.plurals.number_of_songs, yearGroup.songCount, yearGroup.songCount)
            binding.tertiaryDetail.gone(false)
            if (isLightBind) return
            binding.albumArt.loadArtCoverWithPayload(yearGroup)
            binding.container.setOnClickListener { callbacks?.onYearGroupClicked(yearGroup, it) }
        }
    }

    inner class ListHolder(private val binding: AdapterYearListBinding) : VerticalListViewHolder(binding.root) {
        fun bind(yearGroup: YearGroup, isLightBind: Boolean) {
            binding.name.text = yearGroup.year
            binding.songCount.text = context.resources.getQuantityString(
                    R.plurals.number_of_songs, yearGroup.songCount, yearGroup.songCount)
            if (isLightBind) return
            binding.cover.loadArtCoverWithPayload(yearGroup)
            binding.container.setOnClickListener { callbacks?.onYearGroupClicked(yearGroup, it) }
        }
    }

    inner class LabelHolder(private val binding: AdapterStyleLabelsBinding) : VerticalListViewHolder(binding.root) {
        fun bind(yearGroup: YearGroup, isLightBind: Boolean) {
            binding.title.text = yearGroup.year
            binding.secondaryDetail.text = context.resources.getQuantityString(
                    R.plurals.number_of_songs, yearGroup.songCount, yearGroup.songCount)
            binding.tertiaryDetail.gone(false)
            if (isLightBind) return
            binding.container.setOnClickListener { callbacks?.onYearGroupClicked(yearGroup, it) }
        }
    }

    fun setCallbackListener(listener: GeneralAdapterCallbacks) {
        this.callbacks = listener
    }

    fun updateList(newYears: List<YearGroup>) {
        differ.submitList(newYears.toList())
    }
}

