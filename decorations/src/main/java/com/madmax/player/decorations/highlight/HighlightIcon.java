package com.madmax.player.decorations.highlight;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.util.AttributeSet;

import java.util.Objects;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.madmax.player.decoration.R;
import com.madmax.player.decorations.theme.ThemeIcon;
import com.madmax.player.preferences.AppearancePreferences;
import com.madmax.player.theme.models.Theme;

import static com.madmax.player.shared.utils.UnitUtils.INSTANCE;

/**
 * A simple icon view with a pill-shaped highlight background that always uses the
 * theme's highlight color. It does not support click interactions or outline modes —
 * it is purely decorative. The background updates automatically when the theme or
 * corner radius preference changes.
 *
 * @author Hamza417
 */
public class HighlightIcon extends ThemeIcon {
    
    private HighlightViewDelegate delegate;
    
    public HighlightIcon(@NonNull Context context) {
        super(context);
        init(context, null);
    }
    
    public HighlightIcon(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }
    
    public HighlightIcon(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }
    
    private void init(@NonNull Context context, @Nullable AttributeSet attrs) {
        delegate = new HighlightViewDelegate(INSTANCE.dpToPx(context, 0.5f));
        delegate.setUseAccentColor(true); // Default to accent color unless explicitly overridden
        
        if (isInEditMode()) {
            return;
        }
        
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.HighlightIcon);
            
            try {
                delegate.setHighlightMode(a.getInt(R.styleable.HighlightIcon_highlightMode, HighlightViewDelegate.MODE_FLAT));
                delegate.setStrokeWidthPx(a.getDimension(R.styleable.HighlightIcon_highlightStrokeWidth, delegate.getStrokeWidthPx()));
                if (a.hasValue(R.styleable.HighlightIcon_highlightCustomColor)) {
                    delegate.setCustomColor(a.getColor(R.styleable.HighlightIcon_highlightCustomColor, Color.TRANSPARENT));
                    delegate.setUseCustomColor(true);
                }
                delegate.setUseAccentColor(a.getBoolean(R.styleable.HighlightIcon_useAccentColor, true));
            } finally {
                a.recycle();
            }
        }
        
        applyChipBackground();
        setClickable(false);
        setFocusable(false);
    }
    
    /** Tile corner radius in px set by a skin, or -1 to follow the app's corner setting. */
    private float cornerOverridePx = -1f;
    /** True when a skin shows the icon without its tile. */
    private boolean plain = false;
    
    /**
     * Lets a skin change the tile: a corner radius in px (-1 = app setting; a value of half the
     * view size or more gives a circle), or no tile at all.
     */
    public void setTileShape(float cornerRadiusPx, boolean plain) {
        this.cornerOverridePx = cornerRadiusPx;
        this.plain = plain;
        applyChipBackground();
    }
    
    private void applyChipBackground() {
        if (delegate == null) {
            return;
        }
        if (plain) {
            setBackground(null);
            return;
        }
        float radius = cornerOverridePx >= 0f ? cornerOverridePx : delegate.getCornerRadius();
        setBackground(delegate.buildBackground(radius));
    }
    
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        applyChipBackground();
    }
    
    @Override
    public void onThemeChanged(@NonNull Theme theme, boolean animate) {
        super.onThemeChanged(theme, animate);
        applyChipBackground();
    }
    
    @Override
    public void onAccentChanged(@NonNull com.madmax.player.theme.models.Accent accent) {
        super.onAccentChanged(accent);
        applyChipBackground();
    }
    
    @Override
    public void onSharedPreferenceChanged(@Nullable SharedPreferences sharedPreferences,
            @Nullable String key) {
        super.onSharedPreferenceChanged(sharedPreferences, key);
        if (Objects.equals(key, AppearancePreferences.ACCENT_COLOR)
                || Objects.equals(key, AppearancePreferences.APP_CORNER_RADIUS)) {
            applyChipBackground();
        }
    }
}
