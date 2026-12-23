package com.madmax.player.callbacks;

import android.view.View;
import android.widget.ImageView;

import java.util.List;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import com.madmax.player.repository.models.Album;
import com.madmax.player.repository.models.Artist;
import com.madmax.player.repository.models.Audio;
import com.madmax.player.repository.models.Folder;
import com.madmax.player.repository.models.Genre;
import com.madmax.player.repository.models.YearGroup;

public interface GeneralAdapterCallbacks {
    
    default void onPanelItemClicked(@StringRes int title, @NonNull View view) {
    
    }
    
    default void onSongClicked(@NonNull List <Audio> songs, int position, View view) {
    
    }
    
    default void onSongLongClicked(@NonNull List <Audio> songs, int position, @Nullable ImageView imageView) {
    
    }
    
    default void onPlayClicked(List <Audio> audios, int position) {
    
    }
    
    default void onShuffleClicked(List <Audio> audios, int position) {
    
    }
    
    default void onShuffleLongClicked(List <Audio> audios, int position) {
    
    }
    
    default void onArtistClicked(@NonNull List <Artist> artist, int position, @NonNull View view) {
    
    }
    
    default void onArtistLongClicked(@NonNull List <Artist> artists, int position, @Nullable ImageView imageView) {
    
    }
    
    default void onAlbumArtistClicked(@NonNull List <Artist> artists, int position, @NonNull View view) {
    
    }
    
    default void onAlbumArtistLongClicked(@NonNull List <Artist> artists, int position, @Nullable ImageView imageView) {
    
    }
    
    default void onAlbumClicked(List <Album> albums, int position, View view) {
    
    }
    
    default void onAlbumLongClicked(List <Album> albums, int position, @Nullable ImageView imageView) {
    
    }
    
    default void onMenuClicked(@NonNull View view) {
    
    }
    
    default void onFilterClicked(@NonNull View view) {
    
    }
    
    default void onSortClicked(@NonNull View view) {
    
    }
    
    default void onSearchClicked(@NonNull View view) {
    
    }
    
    default void onGenreClicked(@NonNull Genre genre, @NonNull View view) {
    
    }
    
    default void onFolderClicked(@NonNull Folder folder, @NonNull View view) {
    
    }
    
    default void onYearGroupClicked(@NonNull YearGroup yearGroup, @NonNull View view) {
    
    }
    
    default void onComposerClicked(@NonNull List <Artist> composers, int position, @NonNull View view) {
    
    }
    
    default void onComposerLongClicked(@NonNull List <Artist> composers, int position, @Nullable ImageView imageView) {
    
    }
}
