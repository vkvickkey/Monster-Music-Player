package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Ocean accent colour. */
public class Ocean extends Accent {

    public static final String IDENTIFIER = "ocean";

    public Ocean() {
        super(Color.parseColor("#3498DB"), Color.parseColor("#2178B5"), IDENTIFIER);
    }
}
