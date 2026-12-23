package com.madmax.player.adapters.home.sub

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.madmax.player.R
import com.madmax.player.databinding.AdapterCarouselBinding
import com.madmax.player.decorations.overscroll.HorizontalListViewHolder
import com.madmax.player.glide.util.AudioCoverUtils.loadArtCoverWithPayload
import com.madmax.player.models.ArtFlowData
import com.madmax.player.repository.models.Album
import com.madmax.player.repository.models.Artist
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.Genre
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle
import com.madmax.player.shared.utils.ViewUtils.gone

class AdapterCarouselItems(private val data: ArtFlowData<Any>) : RecyclerView.Adapter<AdapterCarouselItems.Holder>() {

    private var adapterCarouselCallbacks: AdapterCarouselCallbacks? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = AdapterCarouselBinding.inflate(
                LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun getItemCount(): Int {
        return data.items.size
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        if (data.items.isNotEmpty()) {
            val item = data.items[position]
            holder.binding.art.loadArtCoverWithPayload(item)

            when (item) {
                is Audio -> {
                    holder.binding.title.text = item.getProperTitle()
                    holder.binding.artist.text = item.getProperArtists()
                }
                is Album -> {
                    holder.binding.title.text = item.name ?: holder.getContext().getString(R.string.unknown)
                    holder.binding.artist.text = item.artist ?: holder.getContext().getString(R.string.unknown)
                }
                is Artist -> {
                    holder.binding.title.text = item.name ?: holder.getContext().getString(R.string.unknown)
                    holder.binding.artist.gone()
                }
                is Genre -> {
                    holder.binding.title.text = item.name ?: holder.getContext().getString(R.string.unknown)
                    holder.binding.artist.gone()
                    holder.binding.container.transitionName = item.toString()
                }
            }

            holder.binding.container.setOnClickListener {
                adapterCarouselCallbacks?.onClicked(holder.binding.container, position)
            }
        }
    }

    fun setAdapterCarouselCallbacks(callbacks: AdapterCarouselCallbacks) {
        this.adapterCarouselCallbacks = callbacks
    }

    inner class Holder(val binding: AdapterCarouselBinding) : HorizontalListViewHolder(binding.root)

    companion object {
        interface AdapterCarouselCallbacks {
            fun onClicked(view: View, position: Int)
        }
    }
}