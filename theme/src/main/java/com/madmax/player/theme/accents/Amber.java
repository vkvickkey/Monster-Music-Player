package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Amber accent colour. */
public class Amber extends Accent {

    public static final String IDENTIFIER = "amber";

    public Amber() {
        super(Color.parseColor("#FFB300"), Color.parseColor("#FF8F00"), IDENTIFIER);
    }
}
