package com.madmax.player.theme.managers

import android.os.Build
import com.madmax.player.theme.accents.AlbumArt
import com.madmax.player.theme.accents.Emerald
import com.madmax.player.theme.accents.MadMax
import com.madmax.player.theme.accents.GrapeFruit
import com.madmax.player.theme.accents.Lavender
import com.madmax.player.theme.accents.MaterialYouAccent
import com.madmax.player.theme.accents.Midnight
import com.madmax.player.theme.accents.Ocean
import com.madmax.player.theme.accents.Crimson
import com.madmax.player.theme.accents.Amber
import com.madmax.player.theme.accents.Lime
import com.madmax.player.theme.accents.Indigo
import com.madmax.player.theme.accents.Steel
import com.madmax.player.theme.accents.Rose
import com.madmax.player.theme.accents.Tangerine
import com.madmax.player.theme.interfaces.ThemeChangedListener
import com.madmax.player.theme.models.Accent
import com.madmax.player.theme.models.Theme
import com.madmax.player.core.ui.GradientAccentCatalog
import com.madmax.player.theme.themes.dark.AMOLED
import com.madmax.player.theme.themes.dark.AlbumArtDark
import com.madmax.player.theme.themes.dark.DarkTheme
import com.madmax.player.theme.themes.dark.DeepOceanTheme
import com.madmax.player.theme.themes.dark.ForestDuskTheme
import com.madmax.player.theme.themes.dark.HighContrastDark
import com.madmax.player.theme.themes.dark.MaterialYouDark
import com.madmax.player.theme.themes.dark.ObsidianTheme
import com.madmax.player.theme.themes.dark.Oil
import com.madmax.player.theme.themes.dark.Slate
import com.madmax.player.theme.themes.dark.VelvetNightTheme
import com.madmax.player.theme.themes.light.AlbumArtLight
import com.madmax.player.theme.themes.light.HighContrastLight
import com.madmax.player.theme.themes.light.LightTheme
import com.madmax.player.theme.themes.light.MaterialYouLight
import com.madmax.player.theme.themes.light.SoapStone

object ThemeManager {
    private val listeners = mutableSetOf<ThemeChangedListener>()

    var theme: Theme = Theme()
        set(value) {
            val bool = field != value
            field = value
            listeners.forEach { listener -> listener.onThemeChanged(value, bool) }
        }

    var accent = Accent(0, 0, "MadMax")
        set(value) {
            field = value
            listeners.forEach { it.onAccentChanged(accent) }
        }

    fun addListener(listener: ThemeChangedListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: ThemeChangedListener) {
        listeners.remove(listener)
    }

    fun getAccentByName(name: String): Accent {
        return when (name) {
            MadMax.IDENTIFIER -> MadMax()
            MaterialYouAccent.IDENTIFIER -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MaterialYouAccent()
                } else {
                    MadMax()
                }
            }
            GrapeFruit.IDENTIFIER -> GrapeFruit()
            Emerald.IDENTIFIER -> Emerald()
            Tangerine.IDENTIFIER -> Tangerine()
            Rose.IDENTIFIER -> Rose()
            Lavender.IDENTIFIER -> Lavender()
            Midnight.IDENTIFIER -> Midnight()
            Ocean.IDENTIFIER -> Ocean()
            Crimson.IDENTIFIER -> Crimson()
            Amber.IDENTIFIER -> Amber()
            Lime.IDENTIFIER -> Lime()
            Indigo.IDENTIFIER -> Indigo()
            Steel.IDENTIFIER -> Steel()
            else -> {
                val preset = GradientAccentCatalog.findByName(name)
                if (preset != null) {
                    Accent(preset.primaryArgb, preset.secondaryArgb, preset.name)
                } else {
                    MadMax()
                }
            }
        }
    }

    fun updateAccentColor(name: String) {
        accent = getAccentByName(name)
    }

    fun getAllAccents(): List<Accent> {
        val list = mutableListOf<Accent>()

        list.add(MadMax())
        list.add(AlbumArt())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list.add(MaterialYouAccent())
        }

        list.add(GrapeFruit())
        list.add(Emerald())
        list.add(Tangerine())
        list.add(Rose())
        list.add(Lavender())
        list.add(Midnight())
        list.add(Ocean())
        list.add(Crimson())
        list.add(Amber())
        list.add(Lime())
        list.add(Indigo())
        list.add(Steel())

        GradientAccentCatalog.ALL.forEach { preset ->
            list.add(Accent(preset.primaryArgb, preset.secondaryArgb, preset.name))
        }

        return list
    }

    fun getLightThemes(): List<Theme> {
        return listOf(
                LightTheme(),
                SoapStone(),
                AlbumArtLight(),
                MaterialYouLight(),
                HighContrastLight()
        )
    }

    fun getDarkThemes(): List<Theme> {
        return listOf(
                DarkTheme(),
                AMOLED(),
                Oil(),
                Slate(),
                AlbumArtDark(),
                MaterialYouDark(),
                HighContrastDark(),
                ObsidianTheme(),
                VelvetNightTheme(),
                DeepOceanTheme(),
                ForestDuskTheme()
        )
    }
}
