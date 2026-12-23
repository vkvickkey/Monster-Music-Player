package com.madmax.player.decorations.corners;

import android.content.Context;
import android.util.AttributeSet;

import com.madmax.player.decorations.theme.ThemeMaterialCardView;
import com.madmax.player.preferences.AppearancePreferences;
import com.madmax.player.shared.utils.ViewUtils;
import com.madmax.player.theme.managers.ThemeManager;

public class DynamicCornerMaterialCardView extends ThemeMaterialCardView {
    public DynamicCornerMaterialCardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }
    
    public DynamicCornerMaterialCardView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }
    
    private void init() {
        if (isInEditMode()) {
            return;
        }
        
        setElevation(48F);
        setRadius(Math.min(AppearancePreferences.INSTANCE.getCornerRadius(), 75F));
        ViewUtils.INSTANCE.addShadow(this, ThemeManager.INSTANCE.getAccent().getPrimaryAccentColor());
    }
}