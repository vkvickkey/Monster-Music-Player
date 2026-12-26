package com.madmax.player.theme.themes.dark

import android.graphics.Color
import com.madmax.player.theme.models.IconTheme
import com.madmax.player.theme.models.SwitchTheme
import com.madmax.player.theme.models.TextViewTheme
import com.madmax.player.theme.models.Theme
import com.madmax.player.theme.models.ViewGroupTheme

/** Deep graphite surface with subtle cool-steel dividers (theme #15). */
class ObsidianTheme : Theme() {
    init {
        switchTheme = SwitchTheme(Color.parseColor("#2B303A"))
        textViewTheme = TextViewTheme(
                Color.parseColor("#F5F7FA"),
                Color.parseColor("#E4E8EF"),
                Color.parseColor("#A7B0C0"),
                Color.parseColor("#7E8798"),
                Color.parseColor("#5C6473")
        )
        viewGroupTheme = ViewGroupTheme(
                Color.parseColor("#0E0F12"),
                Color.parseColor("#1D2028"),
                Color.parseColor("#171A21"),
                Color.parseColor("#252933"),
                Color.parseColor("#0A0B0E")
        )
        iconTheme = IconTheme(
                Color.parseColor("#E4E8EF"),
                Color.parseColor("#A7B0C0"),
                Color.parseColor("#555D6B")
        )
    }
}

/** Warm plum-charcoal background with soft rose-gray hairlines (theme #16). */
class VelvetNightTheme : Theme() {
    init {
        switchTheme = SwitchTheme(Color.parseColor("#3B2B3D"))
        textViewTheme = TextViewTheme(
                Color.parseColor("#FAF5F8"),
                Color.parseColor("#EFE4EB"),
                Color.parseColor("#C2AEBA"),
                Color.parseColor("#94808D"),
                Color.parseColor("#6E5B68")
        )
        viewGroupTheme = ViewGroupTheme(
                Color.parseColor("#161018"),
                Color.parseColor("#2B202E"),
                Color.parseColor("#221925"),
                Color.parseColor("#342738"),
                Color.parseColor("#100B12")
        )
        iconTheme = IconTheme(
                Color.parseColor("#EFE4EB"),
                Color.parseColor("#C2AEBA"),
                Color.parseColor("#685662")
        )
    }
}

/** Abyssal teal-navy background with crisp cool-gray typography (theme #17). */
class DeepOceanTheme : Theme() {
    init {
        switchTheme = SwitchTheme(Color.parseColor("#1F3845"))
        textViewTheme = TextViewTheme(
                Color.parseColor("#F1F9FC"),
                Color.parseColor("#DDEEF4"),
                Color.parseColor("#9BB8C4"),
                Color.parseColor("#73909C"),
                Color.parseColor("#526B75")
        )
        viewGroupTheme = ViewGroupTheme(
                Color.parseColor("#0D151A"),
                Color.parseColor("#1B2A33"),
                Color.parseColor("#142129"),
                Color.parseColor("#223440"),
                Color.parseColor("#091014")
        )
        iconTheme = IconTheme(
                Color.parseColor("#DDEEF4"),
                Color.parseColor("#9BB8C4"),
                Color.parseColor("#4D656F")
        )
    }
}

/** Muted moss-charcoal background with calm neutral typography (theme #18). */
class ForestDuskTheme : Theme() {
    init {
        switchTheme = SwitchTheme(Color.parseColor("#25382E"))
        textViewTheme = TextViewTheme(
                Color.parseColor("#F2F8F4"),
                Color.parseColor("#DFEBE4"),
                Color.parseColor("#9FB8AA"),
                Color.parseColor("#769081"),
                Color.parseColor("#556B5F")
        )
        viewGroupTheme = ViewGroupTheme(
                Color.parseColor("#101613"),
                Color.parseColor("#1E2B24"),
                Color.parseColor("#18221D"),
                Color.parseColor("#27362E"),
                Color.parseColor("#0B100D")
        )
        iconTheme = IconTheme(
                Color.parseColor("#DFEBE4"),
                Color.parseColor("#9FB8AA"),
                Color.parseColor("#4F6559")
        )
    }
}
