package com.madmax.player.adapters.ui.lists

import com.madmax.player.utils.queuedrag.QueueDragItem
import com.madmax.player.utils.queuedrag.QueueDragSource

import com.madmax.player.core.library.TrackNumbers
import com.madmax.player.preferences.LibraryPreferences
import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.AsyncDifferConfig
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.AdapterStyleGridBinding
import com.madmax.player.databinding.AdapterStyleLabelsBinding
import com.madmax.player.databinding.AdapterStyleListBinding
import com.madmax.player.decorations.fastscroll.FastScrollAdapter
import com.madmax.player.decorations.overscroll.VerticalListViewHolder
import com.madmax.player.decorations.utils.TextViewUtils.setTextOrUnknown
import com.madmax.player.glide.util.AudioCoverUtils.loadArtCoverWithPayload
import com.madmax.player.preferences.SongsPreferences
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.utils.AudioUtils.getProperAlbum
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle
import com.madmax.player.utils.AdapterUtils.addAudioQualityIcon
import com.bumptech.glide.Glide

class AdapterSongs(initial: List<Audio>) : FastScrollAdapter<VerticalListViewHolder>(), QueueDragSource {

    private var generalAdapterCallbacks: GeneralAdapterCallbacks? = null

    private val listUpdateCallback = object : ListUpdateCallback {
        @SuppressLint("NotifyDataSetChanged")
        override fun onInserted(position: Int, count: Int) {
            if (count > 100) {
                notifyDataSetChanged()
            } else {
                notifyItemRangeInserted(position, count)
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        override fun onRemoved(position: Int, count: Int) {
            if (count > 100) {
                notifyDataSetChanged()
            } else {
                notifyItemRangeRemoved(position, count)
            }
        }

        override fun onMoved(fromPosition: Int, toPosition: Int) {
            notifyItemMoved(fromPosition, toPosition)
        }

        override fun onChanged(position: Int, count: Int, payload: Any?) {
            notifyItemRangeChanged(position, count, payload)
        }
    }

    private val diffCallback = object : DiffUtil.ItemCallback<Audio>() {
        override fun areItemsTheSame(oldItem: Audio, newItem: Audio) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Audio, newItem: Audio): Boolean {
            return oldItem.title == newItem.title &&
                    oldItem.artist == newItem.artist &&
                    oldItem.album == newItem.album &&
                    oldItem.duration == newItem.duration &&
                    oldItem.uri == newItem.uri
        }
    }

    private val differ = AsyncListDiffer(
            listUpdateCallback,
            AsyncDifferConfig.Builder(diffCallback).build()
    )

    private val songs: List<Audio> get() = differ.currentList

    var layoutMode: CommonPreferencesConstants.LayoutMode = SongsPreferences.getGridSize()

    init {
        setHasStableIds(true)
        // Seed the tracked ID so the first song-change correctly un-highlights the
        // item that was highlighted by the initial full bind (which reads MediaPlaybackManager directly).
        differ.submitList(initial.toList())
    }

    override fun getItemId(position: Int): Long = songs[position].id

    override fun getItemViewType(position: Int): Int {
        return when {
            layoutMode.isLabel -> CommonPreferencesConstants.GRID_TYPE_LABEL
            layoutMode.isGrid -> CommonPreferencesConstants.GRID_TYPE_GRID
            else -> CommonPreferencesConstants.GRID_TYPE_LIST
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VerticalListViewHolder {
        return when (viewType) {
            CommonPreferencesConstants.GRID_TYPE_GRID -> GridHolder(AdapterStyleGridBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            CommonPreferencesConstants.GRID_TYPE_LABEL -> LabelHolder(AdapterStyleLabelsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
            else -> ListHolder(AdapterStyleListBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        }
    }

    override fun onBind(holder: VerticalListViewHolder, position: Int, isLightBind: Boolean) {
        val song = songs[position]
        when (holder) {
            is ListHolder -> holder.bind(song, isLightBind)
            is GridHolder -> holder.bind(song, isLightBind)
            is LabelHolder -> holder.bind(song, isLightBind)
        }
    }

    override fun getItemCount(): Int = songs.size

    override fun queueDragItem(position: Int): QueueDragItem? =
            songs.getOrNull(position)?.let { QueueDragItem.Song(it) }

    override fun onViewRecycled(holder: VerticalListViewHolder) {
        holder.itemView.clearAnimation()
        super.onViewRecycled(holder)
        when (holder) {
            is ListHolder -> Glide.with(holder.binding.cover).clear(holder.binding.cover)
            is GridHolder -> Glide.with(holder.binding.albumArt).clear(holder.binding.albumArt)
            is LabelHolder -> Unit
        }
    }

    fun setGeneralAdapterCallbacks(callbacks: GeneralAdapterCallbacks) {
        this.generalAdapterCallbacks = callbacks
    }

    fun updateSongs(newSongs: List<Audio>) {
        differ.submitList(newSongs.toList())
    }

    inner class ListHolder(val binding: AdapterStyleListBinding) : VerticalListViewHolder(binding.root) {
        fun bindSelectionState(song: Audio) {
            binding.container.setAudioID(song.id)
        }

        fun bind(audio: Audio, isLightBind: Boolean) {
            binding.title.setTextOrUnknown(TrackNumbers.title(audio.getProperTitle(), audio.trackNumber,
                    audio.discNumber, LibraryPreferences.getTrackNumbersMode(), TrackNumbers.WHERE_LIST))
            binding.secondaryDetail.setTextOrUnknown(audio.getProperArtists())
            binding.tertiaryDetail.setTextOrUnknown(audio.getProperAlbum())
            binding.title.addAudioQualityIcon(audio)
            bindSelectionState(audio)
            if (isLightBind) return
            binding.cover.loadArtCoverWithPayload(audio)
            binding.container.setOnLongClickListener {
                generalAdapterCallbacks?.onSongLongClicked(songs, bindingAdapterPosition, binding.cover)
                true
            }
            binding.container.setOnClickListener {
                generalAdapterCallbacks?.onSongClicked(songs, bindingAdapterPosition, it)
            }
        }
    }

    inner class GridHolder(val binding: AdapterStyleGridBinding) : VerticalListViewHolder(binding.root) {
        fun bindSelectionState(song: Audio) {
            binding.container.setAudioID(song.id)
        }

        fun bind(audio: Audio, isLightBind: Boolean) {
            binding.container.enableGridMode = true
            binding.title.setTextOrUnknown(audio.getProperTitle())
            binding.secondaryDetail.setTextOrUnknown(audio.getProperArtists())
            binding.tertiaryDetail.setTextOrUnknown(audio.getProperAlbum())
            bindSelectionState(audio)
            if (isLightBind) return
            binding.albumArt.loadArtCoverWithPayload(audio)

            binding.container.setOnLongClickListener {
                generalAdapterCallbacks?.onSongLongClicked(songs, bindingAdapterPosition, binding.albumArt)
                true
            }
            binding.container.setOnClickListener {
                generalAdapterCallbacks?.onSongClicked(songs, bindingAdapterPosition, it)
            }
        }
    }

    inner class LabelHolder(val binding: AdapterStyleLabelsBinding) : VerticalListViewHolder(binding.root) {
        fun bind(audio: Audio, isLightBind: Boolean) {
            binding.title.setTextOrUnknown(audio.getProperTitle())
            binding.secondaryDetail.setTextOrUnknown(audio.getProperArtists())
            binding.tertiaryDetail.setTextOrUnknown(audio.getProperAlbum())
            binding.title.addAudioQualityIcon(audio)
            binding.container.setAudioID(audio.id)
            if (isLightBind) return
            binding.container.setOnLongClickListener {
                generalAdapterCallbacks?.onSongLongClicked(songs, bindingAdapterPosition, null)
                true
            }
            binding.container.setOnClickListener {
                generalAdapterCallbacks?.onSongClicked(songs, bindingAdapterPosition, it)
            }
        }
    }
}