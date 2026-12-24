package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Steel accent colour. */
public class Steel extends Accent {

    public static final String IDENTIFIER = "steel";

    public Steel() {
        super(Color.parseColor("#78909C"), Color.parseColor("#546E7A"), IDENTIFIER);
    }
}
