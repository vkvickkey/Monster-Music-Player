package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Lime accent colour. */
public class Lime extends Accent {

    public static final String IDENTIFIER = "lime";

    public Lime() {
        super(Color.parseColor("#9CCC65"), Color.parseColor("#7CB342"), IDENTIFIER);
    }
}
