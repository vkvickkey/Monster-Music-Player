package com.madmax.player.theme.interfaces;

import androidx.annotation.NonNull;
import com.madmax.player.theme.models.Accent;
import com.madmax.player.theme.models.Theme;

public interface ThemeChangedListener {
    default void onThemeChanged(@NonNull Theme theme, boolean animate) {
    
    }

    default void onAccentChanged(@NonNull Accent accent) {

    }
}
