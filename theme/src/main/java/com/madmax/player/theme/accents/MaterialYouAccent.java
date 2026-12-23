package com.madmax.player.theme.accents;

import androidx.annotation.RequiresApi;
import com.madmax.player.theme.data.MaterialYou;
import com.madmax.player.theme.models.Accent;

@RequiresApi (api = 31)
public class MaterialYouAccent extends Accent {
    
    public static final String IDENTIFIER = "material_you";
    
    public MaterialYouAccent() {
        super(MaterialYou.INSTANCE.getPrimaryAccentColor(),
                MaterialYou.INSTANCE.getSecondaryAccentColor(),
                IDENTIFIER);
    }
}
