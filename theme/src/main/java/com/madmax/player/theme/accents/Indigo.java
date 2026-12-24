package com.madmax.player.theme.accents;

import android.graphics.Color;

import com.madmax.player.theme.models.Accent;

/** MadMax's own Indigo accent colour. */
public class Indigo extends Accent {

    public static final String IDENTIFIER = "indigo";

    public Indigo() {
        super(Color.parseColor("#5C6BC0"), Color.parseColor("#3949AB"), IDENTIFIER);
    }
}
