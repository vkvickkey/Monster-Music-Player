package com.madmax.player.glide.modules

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import com.madmax.player.glide.albumcover.AlbumCoverLoader
import com.madmax.player.glide.artistcover.ArtistCoverLoader
import com.madmax.player.glide.audiocover.AudioCoverLoader
import com.madmax.player.glide.filedescriptorcover.DescriptorCoverLoader
import com.madmax.player.glide.filedescriptorcover.DescriptorCoverModel
import com.madmax.player.glide.foldercover.FolderCoverLoader
import com.madmax.player.glide.genres.GenreCoverLoader
import com.madmax.player.glide.mixcover.MixCoverLoader
import com.madmax.player.glide.transformation.BlurShadow
import com.madmax.player.glide.transformation.Padding
import com.madmax.player.glide.yearcover.YearCoverLoader
import com.madmax.player.repository.models.Album
import com.madmax.player.repository.models.Artist
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.Folder
import com.madmax.player.repository.models.Genre
import com.madmax.player.repository.models.YearGroup
import com.madmax.player.viewmodels.panels.MixesViewModel.Mix
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.Registry
import com.bumptech.glide.annotation.GlideModule
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.BitmapTransitionOptions
import com.bumptech.glide.module.AppGlideModule
import com.bumptech.glide.request.RequestOptions
import java.io.InputStream

@GlideModule
class AudioCoverModule : AppGlideModule() {
    override fun isManifestParsingEnabled(): Boolean {
        return false
    }

    @SuppressLint("CheckResult")
    override fun applyOptions(context: Context, builder: GlideBuilder) {
        builder.setDefaultTransitionOptions(Bitmap::class.java, BitmapTransitionOptions.withCrossFade())

        val requestOptions = RequestOptions()

        requestOptions.format(DecodeFormat.PREFER_ARGB_8888)
        requestOptions.diskCacheStrategy(DiskCacheStrategy.ALL)

        requestOptions.transform(
                Padding(BlurShadow.MAX_BLUR_RADIUS.toInt()),
                BlurShadow(context)
                    .setElevation(25F)
                    .setBlurRadius(BlurShadow.MAX_BLUR_RADIUS))

        builder.setDefaultRequestOptions(requestOptions)
    }

    override fun registerComponents(context: Context, glide: Glide, registry: Registry) {
        registry.append(DescriptorCoverModel::class.java, InputStream::class.java, DescriptorCoverLoader.Factory())
        registry.append(Album::class.java, Bitmap::class.java, AlbumCoverLoader.Factory(context))
        registry.append(Audio::class.java, Bitmap::class.java, AudioCoverLoader.Factory(context))
        registry.append(Artist::class.java, Bitmap::class.java, ArtistCoverLoader.Factory(context))
        registry.append(Genre::class.java, Bitmap::class.java, GenreCoverLoader.Factory(context))
        registry.append(Folder::class.java, Bitmap::class.java, FolderCoverLoader.Factory(context))
        registry.append(YearGroup::class.java, Bitmap::class.java, YearCoverLoader.Factory(context))
        registry.append(Mix::class.java, Bitmap::class.java, MixCoverLoader.Factory(context))
    }
}
