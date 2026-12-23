package com.madmax.player.theme.themes.dark;

import android.graphics.Color;

import com.madmax.player.theme.models.IconTheme;
import com.madmax.player.theme.models.SwitchTheme;
import com.madmax.player.theme.models.TextViewTheme;
import com.madmax.player.theme.models.Theme;
import com.madmax.player.theme.models.ViewGroupTheme;

public class HighContrastDark extends Theme {
    
    public HighContrastDark() {
        setTextViewTheme(new TextViewTheme(
                Color.parseColor("#ffffff"), // Heading Text Color
                Color.parseColor("#ffffff"), // Primary Text Color
                Color.parseColor("#ffffff"), // Secondary Text Color
                Color.parseColor("#ffffff"), // Tertiary Text Color
                Color.parseColor("#ffffff")  // Quaternary Text Color
        ));
        
        setViewGroupTheme(new ViewGroupTheme(
                Color.parseColor("#000000"), // Background
                Color.parseColor("#141414"), // Highlight Background
                Color.parseColor("#242424"), // Selected Background
                Color.parseColor("#ffffff"),  // Divider Background
                Color.parseColor("#FFFFFF")   // Spot Background
        ));
        
        setSwitchTheme(new SwitchTheme(
                Color.parseColor("#252525") // Switch Off Color
        ));
        
        setIconTheme(new IconTheme(
                Color.parseColor("#ffffff"), // Regular Icon Color
                Color.parseColor("#E8E8E8"), // Secondary Icon Color
                Color.parseColor("#404040")  // Disabled Icon Color (fallback)
        ));
    }
}