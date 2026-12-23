package com.madmax.player.hilt

import android.content.Context
import com.madmax.player.repository.loader.AudioDatabaseLoader
import com.madmax.player.repository.loader.PlaylistDatabaseLoader
import com.madmax.player.repository.repositories.AlbumRepository
import com.madmax.player.repository.repositories.ArtistRepository
import com.madmax.player.repository.repositories.AudioRepository
import com.madmax.player.repository.repositories.BookmarkRepository
import com.madmax.player.repository.repositories.LrcRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideAlbumRepository(@ApplicationContext context: Context): AlbumRepository {
        return AlbumRepository(context)
    }

    @Provides
    @Singleton
    fun provideArtistRepository(@ApplicationContext context: Context): ArtistRepository {
        return ArtistRepository(context)
    }

    @Provides
    @Singleton
    fun provideAudioDatabaseLoader(@ApplicationContext context: Context): AudioDatabaseLoader {
        return AudioDatabaseLoader(context)
    }

    /**
     * Provides the singleton [PlaylistDatabaseLoader] so Hilt can inject it into the
     * [com.madmax.player.repository.services.AudioDatabaseService]. It lives next
     * to the audio loader because the two always run together — audio first, then
     * playlists on top of whatever tracks were just scanned.
     */
    @Provides
    @Singleton
    fun providePlaylistDatabaseLoader(@ApplicationContext context: Context): PlaylistDatabaseLoader {
        return PlaylistDatabaseLoader(context)
    }

    @Provides
    @Singleton
    fun provideAudioRepository(@ApplicationContext context: Context): AudioRepository {
        return AudioRepository(context)
    }

    @Provides
    @Singleton
    fun providesLrcRepository(@ApplicationContext context: Context): LrcRepository {
        return LrcRepository(context)
    }

    @Provides
    @Singleton
    fun providesBookmarkRepository(@ApplicationContext context: Context): BookmarkRepository {
        return BookmarkRepository(context)
    }
}