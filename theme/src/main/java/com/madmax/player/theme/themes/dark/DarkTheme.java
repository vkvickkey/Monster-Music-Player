package com.madmax.player.theme.themes.dark;

import android.graphics.Color;

import com.madmax.player.theme.models.IconTheme;
import com.madmax.player.theme.models.SwitchTheme;
import com.madmax.player.theme.models.TextViewTheme;
import com.madmax.player.theme.models.Theme;
import com.madmax.player.theme.models.ViewGroupTheme;

public class DarkTheme extends Theme {

    public DarkTheme() {
        setSwitchTheme(new SwitchTheme(
                Color.parseColor("#383838")  // Regular Switch Color (Poweramp charcoal)
        ));

        setTextViewTheme(new TextViewTheme(
                Color.parseColor("#FFFFFF"), // Header Text Color
                Color.parseColor("#EEEEEE"), // Primary Text Color
                Color.parseColor("#BDBDBD"), // Secondary Text Color
                Color.parseColor("#9E9E9E"), // Tertiary Text Color
                Color.parseColor("#7A7A7A")  // Quaternary Text Color
        ));

        setViewGroupTheme(new ViewGroupTheme(
                Color.parseColor("#1B1B1B"), // Background Color (Poweramp matte charcoal)
                Color.parseColor("#2A2A2A"), // Highlight Color
                Color.parseColor("#242424"), // Selected Color
                Color.parseColor("#303030"), // Divider Color (subtle hairline)
                Color.parseColor("#141414")  // Spot Color
        ));

        setIconTheme(new IconTheme(
                Color.parseColor("#EEEEEE"), // Regular Icon Color
                Color.parseColor("#BDBDBD"), // Secondary Icon Color
                Color.parseColor("#6E6E6E")  // Disabled Icon Color
        ));
    }
}
