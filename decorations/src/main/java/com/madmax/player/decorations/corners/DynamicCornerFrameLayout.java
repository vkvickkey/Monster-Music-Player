package com.madmax.player.decorations.corners;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.madmax.player.decorations.theme.ThemeFrameLayout;
import com.madmax.player.shared.utils.ViewUtils;
import com.madmax.player.theme.managers.ThemeManager;

public class DynamicCornerFrameLayout extends ThemeFrameLayout {
    public DynamicCornerFrameLayout(@NonNull Context context) {
        super(context);
        init(null);
    }
    
    public DynamicCornerFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(attrs);
    }
    
    public DynamicCornerFrameLayout(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(attrs);
    }
    
    private void init(AttributeSet attributeSet) {
        if (isInEditMode()) {
            return;
        }
        LayoutBackground.setBackground(getContext(), this, attributeSet);
        ViewUtils.INSTANCE.addShadow(this, ThemeManager.INSTANCE.getAccent().getPrimaryAccentColor());
    }
}
