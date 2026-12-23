package com.madmax.player.decorations.corners;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import com.madmax.player.decorations.theme.ThemeHorizontalScrollView;
import com.madmax.player.shared.utils.ViewUtils;
import com.madmax.player.theme.managers.ThemeManager;

public class DynamicCornerHorizontalScrollViewWithFactor extends ThemeHorizontalScrollView {
    public DynamicCornerHorizontalScrollViewWithFactor(Context context) {
        super(context);
        init(null);
    }
    
    public DynamicCornerHorizontalScrollViewWithFactor(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(attrs);
    }
    
    public DynamicCornerHorizontalScrollViewWithFactor(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(attrs);
    }
    
    private void init(AttributeSet attributeSet) {
        LayoutBackground.setBackground(getContext(), this, attributeSet, 2F);
        ViewUtils.INSTANCE.addShadow(this, ThemeManager.INSTANCE.getAccent().getPrimaryAccentColor());
    }
}
