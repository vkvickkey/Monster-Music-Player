package com.madmax.player.adapters.ui.page

import com.madmax.player.R
import com.madmax.player.core.playback.AlbumShuffle
import com.madmax.player.databinding.AdapterStyleListBinding
import com.madmax.player.decorations.overscroll.VerticalListViewHolder
import com.madmax.player.decorations.utils.TextViewUtils.setTextOrUnknown
import com.madmax.player.glide.util.AudioCoverUtils.loadArtCoverWithPayload
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle
import com.madmax.player.utils.AdapterUtils.addAudioQualityIcon

/**
 * ViewHolder for a single song row inside a page (album, artist, genre, folder, or year).
 * Selection highlighting is handled automatically by [MediaAwareRippleConstraintLayout]
 * via [setAudioID] — no external payload or notify calls are required.
 *
 * When [showTrackInfo] is true (AlbumPage sorted by track number), the tertiary detail
 * shows the track position in the format {@code trackNumber/totalSongs} (e.g. "1/12"),
 * replacing the album name to surface ordering information that is meaningful within the
 * album context.
 *
 * @author Hamza417
 */
class Song(val binding: AdapterStyleListBinding) : VerticalListViewHolder(binding.root) {

    /**
     * Binds [audio] data to the view. Calls [setAudioID] so the container registers
     * with [MediaManager] and animates highlight changes autonomously.
     *
     * @param audio         The [Audio] item to display.
     * @param showTrackInfo When true the tertiary detail shows track position as "N/total".
     * @param totalSongs    Total number of songs in the current page list, used when [showTrackInfo] is true.
     * @param showDisc      When true (album with several discs) the disc number is shown before the track.
     */
    fun bind(audio: Audio, showTrackInfo: Boolean = false, totalSongs: Int = 0, showDisc: Boolean = false) {
        binding.apply {
            title.setTextOrUnknown(audio.getProperTitle())
            title.addAudioQualityIcon(audio)
            secondaryDetail.setTextOrUnknown(audio.getProperArtists())
            if (showTrackInfo && totalSongs > 0) {
                // trackNumber may be stored as "N/total" by the tag reader, so extract
                // only the part before the slash to avoid showing "N/total/total".
                val rawPart = audio.trackNumber?.trim()?.split("/")?.firstOrNull()?.trim() ?: ""
                val trackNum = rawPart.trimStart('0').takeIf { it.isNotEmpty() } ?: rawPart.ifEmpty { "?" }
                val trackPosition = "$trackNum/$totalSongs"
                val disc = if (showDisc) AlbumShuffle.leadingNumber(audio.discNumber, 0) else 0
                tertiaryDetail.text = if (disc > 0) {
                    root.context.getString(R.string.album_disc_track, disc, trackPosition)
                } else {
                    trackPosition
                }
            } else {
                tertiaryDetail.setTextOrUnknown(audio.album)
            }
            container.setAudioID(audio.id)
            cover.loadArtCoverWithPayload(audio)
            cover.transitionName = audio.uri
        }
    }
}
