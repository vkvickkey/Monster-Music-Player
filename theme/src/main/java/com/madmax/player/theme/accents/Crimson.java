package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Crimson accent colour. */
public class Crimson extends Accent {

    public static final String IDENTIFIER = "crimson";

    public Crimson() {
        super(Color.parseColor("#E53935"), Color.parseColor("#B71C1C"), IDENTIFIER);
    }
}
