package com.madmax.player.theme.managers

import android.content.res.Configuration
import android.content.res.Resources
import android.view.Window
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.madmax.player.preferences.AppearancePreferences
import com.madmax.player.shared.utils.CalendarUtils
import com.madmax.player.theme.constants.ThemeConstants
import com.madmax.player.theme.managers.ThemeUtils.isEffectiveAlbumArtTheme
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
import java.util.Calendar

object ThemeUtils {

    private fun lightBars(window: Window) {
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = true
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = true
    }

    private fun darkBars(window: Window) {
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = false
    }

    fun isDarkMode(resources: Resources): Boolean {
        when (AppearancePreferences.getTheme()) {
            ThemeConstants.DARK_THEME,
            ThemeConstants.AMOLED,
            ThemeConstants.HIGH_CONTRAST_DARK,
            ThemeConstants.SLATE,
            ThemeConstants.OIL,
            ThemeConstants.MATERIAL_YOU_DARK,
            ThemeConstants.ALBUM_ART_DARK,
            ThemeConstants.OBSIDIAN,
            ThemeConstants.VELVET_NIGHT,
            ThemeConstants.DEEP_OCEAN,
            ThemeConstants.FOREST_DUSK -> {
                return true
            }

            ThemeConstants.LIGHT_THEME,
            ThemeConstants.SOAPSTONE,
            ThemeConstants.MATERIAL_YOU_LIGHT,
            ThemeConstants.HIGH_CONTRAST_LIGHT,
            ThemeConstants.ALBUM_ART_LIGHT -> {
                return false
            }

            ThemeConstants.FOLLOW_SYSTEM -> {
                when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                    Configuration.UI_MODE_NIGHT_YES -> {
                        return true
                    }

                    Configuration.UI_MODE_NIGHT_NO -> {
                        return false
                    }

                    Configuration.UI_MODE_NIGHT_UNDEFINED -> {
                        return false
                    }
                }
            }

            ThemeConstants.DAY_NIGHT -> {
                val calendar = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                return calendar !in 7..18
            }

            else -> {
                return false
            }
        }

        return false
    }

    fun setLightBars(lifecycleOwner: LifecycleOwner, window: Window, resources: Resources) {
        lifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                makeBarIconsWhite(window)
            }

            override fun onPause(owner: LifecycleOwner) {
                super.onDestroy(owner)
                lifecycleOwner.lifecycle.removeObserver(this)
                setBarColors(resources, window)
            }
        })
    }

    fun setDarkBars(lifecycleOwner: LifecycleOwner, window: Window, resources: Resources) {
        lifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
                darkBars(window)
                WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
                WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = false
            }

            override fun onPause(owner: LifecycleOwner) {
                super.onDestroy(owner)
                lifecycleOwner.lifecycle.removeObserver(this)
                setBarColors(resources, window)
            }
        })
    }

    fun setAppTheme(resources: Resources) {
        when (AppearancePreferences.getTheme()) {
            ThemeConstants.LIGHT_THEME -> {
                ThemeManager.theme = LightTheme()
            }
            ThemeConstants.SOAPSTONE -> {
                ThemeManager.theme = SoapStone()
            }
            ThemeConstants.HIGH_CONTRAST_LIGHT -> {
                ThemeManager.theme = HighContrastLight()
            }
            ThemeConstants.DARK_THEME -> {
                ThemeManager.theme = DarkTheme()
            }
            ThemeConstants.AMOLED -> {
                ThemeManager.theme = AMOLED()
            }
            ThemeConstants.SLATE -> {
                ThemeManager.theme = Slate()
            }
            ThemeConstants.OIL -> {
                ThemeManager.theme = Oil()
            }
            ThemeConstants.HIGH_CONTRAST_DARK -> {
                ThemeManager.theme = HighContrastDark()
            }
            ThemeConstants.OBSIDIAN -> {
                ThemeManager.theme = ObsidianTheme()
            }
            ThemeConstants.VELVET_NIGHT -> {
                ThemeManager.theme = VelvetNightTheme()
            }
            ThemeConstants.DEEP_OCEAN -> {
                ThemeManager.theme = DeepOceanTheme()
            }
            ThemeConstants.FOREST_DUSK -> {
                ThemeManager.theme = ForestDuskTheme()
            }
            ThemeConstants.FOLLOW_SYSTEM -> {
                // AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
                when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                    Configuration.UI_MODE_NIGHT_YES -> {
                        when (AppearancePreferences.getLastDarkTheme()) {
                            ThemeConstants.DARK_THEME -> {
                                ThemeManager.theme = DarkTheme()
                            }
                            ThemeConstants.AMOLED -> {
                                ThemeManager.theme = AMOLED()
                            }
                            ThemeConstants.SLATE -> {
                                ThemeManager.theme = Slate()
                            }
                            ThemeConstants.HIGH_CONTRAST_DARK -> {
                                ThemeManager.theme = HighContrastDark()
                            }
                            ThemeConstants.OIL -> {
                                ThemeManager.theme = Oil()
                            }
                            ThemeConstants.MATERIAL_YOU_DARK -> {
                                ThemeManager.theme = MaterialYouDark()
                            }
                            ThemeConstants.ALBUM_ART_DARK -> {
                                ThemeManager.theme = AlbumArtDark()
                            }
                            ThemeConstants.OBSIDIAN -> {
                                ThemeManager.theme = ObsidianTheme()
                            }
                            ThemeConstants.VELVET_NIGHT -> {
                                ThemeManager.theme = VelvetNightTheme()
                            }
                            ThemeConstants.DEEP_OCEAN -> {
                                ThemeManager.theme = DeepOceanTheme()
                            }
                            ThemeConstants.FOREST_DUSK -> {
                                ThemeManager.theme = ForestDuskTheme()
                            }
                        }
                    }
                    Configuration.UI_MODE_NIGHT_NO -> {
                        when (AppearancePreferences.getLastLightTheme()) {
                            ThemeConstants.LIGHT_THEME -> {
                                ThemeManager.theme = LightTheme()
                            }
                            ThemeConstants.SOAPSTONE -> {
                                ThemeManager.theme = SoapStone()
                            }
                            ThemeConstants.HIGH_CONTRAST_LIGHT -> {
                                ThemeManager.theme = HighContrastLight()
                            }
                            ThemeConstants.MATERIAL_YOU_LIGHT -> {
                                ThemeManager.theme = MaterialYouLight()
                            }
                            ThemeConstants.ALBUM_ART_LIGHT -> {
                                ThemeManager.theme = AlbumArtLight()
                            }
                        }
                    }
                    Configuration.UI_MODE_NIGHT_UNDEFINED -> {
                        ThemeManager.theme = LightTheme()
                    }
                }
            }
            ThemeConstants.DAY_NIGHT -> {
                if (CalendarUtils.isDayOrNight()) {
                    when (AppearancePreferences.getLastLightTheme()) {
                        ThemeConstants.LIGHT_THEME -> {
                            ThemeManager.theme = LightTheme()
                        }
                        ThemeConstants.SOAPSTONE -> {
                            ThemeManager.theme = SoapStone()
                        }
                        ThemeConstants.HIGH_CONTRAST_LIGHT -> {
                            ThemeManager.theme = HighContrastLight()
                        }
                        ThemeConstants.MATERIAL_YOU_LIGHT -> {
                            ThemeManager.theme = MaterialYouLight()
                        }
                        ThemeConstants.ALBUM_ART_LIGHT -> {
                            ThemeManager.theme = AlbumArtLight()
                        }
                    }
                } else {
                    when (AppearancePreferences.getLastDarkTheme()) {
                        ThemeConstants.DARK_THEME -> {
                            ThemeManager.theme = DarkTheme()
                        }
                        ThemeConstants.AMOLED -> {
                            ThemeManager.theme = AMOLED()
                        }
                        ThemeConstants.SLATE -> {
                            ThemeManager.theme = Slate()
                        }
                        ThemeConstants.HIGH_CONTRAST_DARK -> {
                            ThemeManager.theme = HighContrastDark()
                        }
                        ThemeConstants.MATERIAL_YOU_DARK -> {
                            ThemeManager.theme = MaterialYouDark()
                        }
                        ThemeConstants.OIL -> {
                            ThemeManager.theme = Oil()
                        }
                        ThemeConstants.ALBUM_ART_DARK -> {
                            ThemeManager.theme = AlbumArtDark()
                        }
                        ThemeConstants.OBSIDIAN -> {
                            ThemeManager.theme = ObsidianTheme()
                        }
                        ThemeConstants.VELVET_NIGHT -> {
                            ThemeManager.theme = VelvetNightTheme()
                        }
                        ThemeConstants.DEEP_OCEAN -> {
                            ThemeManager.theme = DeepOceanTheme()
                        }
                        ThemeConstants.FOREST_DUSK -> {
                            ThemeManager.theme = ForestDuskTheme()
                        }
                    }
                }
            }
            ThemeConstants.MATERIAL_YOU_LIGHT -> {
                ThemeManager.theme = MaterialYouLight()
            }
            ThemeConstants.MATERIAL_YOU_DARK -> {
                ThemeManager.theme = MaterialYouDark()
            }
            ThemeConstants.ALBUM_ART_LIGHT -> {
                ThemeManager.theme = AlbumArtLight()
            }
            ThemeConstants.ALBUM_ART_DARK -> {
                ThemeManager.theme = AlbumArtDark()
            }
        }
    }

    fun isNightMode(resources: Resources): Boolean {
        when (AppearancePreferences.getTheme()) {
            ThemeConstants.LIGHT_THEME,
            ThemeConstants.SOAPSTONE,
            ThemeConstants.MATERIAL_YOU_LIGHT,
            ThemeConstants.HIGH_CONTRAST_LIGHT,
            ThemeConstants.ALBUM_ART_LIGHT -> {
                return false
            }

            ThemeConstants.DARK_THEME,
            ThemeConstants.AMOLED,
            ThemeConstants.HIGH_CONTRAST_DARK,
            ThemeConstants.SLATE,
            ThemeConstants.OIL,
            ThemeConstants.MATERIAL_YOU_DARK,
            ThemeConstants.ALBUM_ART_DARK,
            ThemeConstants.OBSIDIAN,
            ThemeConstants.VELVET_NIGHT,
            ThemeConstants.DEEP_OCEAN,
            ThemeConstants.FOREST_DUSK -> {
                return true
            }

            ThemeConstants.FOLLOW_SYSTEM -> {
                when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                    Configuration.UI_MODE_NIGHT_YES -> {
                        return true
                    }

                    Configuration.UI_MODE_NIGHT_NO -> {
                        return false
                    }

                    Configuration.UI_MODE_NIGHT_UNDEFINED -> {
                        return false
                    }
                }
            }

            ThemeConstants.DAY_NIGHT -> {
                val calendar = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                return calendar < 7 || calendar > 18
            }
        }

        return false
    }

    fun isFollowSystem(): Boolean {
        return AppearancePreferences.getTheme() == ThemeConstants.FOLLOW_SYSTEM
    }

    /**
     * Returns true if the album-art theme is the currently effective active theme.
     *
     * Handles direct [ThemeConstants.ALBUM_ART_LIGHT] or [ThemeConstants.ALBUM_ART_DARK]
     * selection, as well as [ThemeConstants.FOLLOW_SYSTEM] and [ThemeConstants.DAY_NIGHT]
     * modes where the user's chosen light or dark sub-theme may be an album-art variant.
     *
     * @param resources The current [Resources] instance used to resolve the system night-mode
     *                  flag when the theme is [ThemeConstants.FOLLOW_SYSTEM].
     * @return true if album-art colors should be applied.
     * @author Hamza417
     */
    fun isEffectiveAlbumArtTheme(resources: Resources): Boolean {
        return when (AppearancePreferences.getTheme()) {
            ThemeConstants.ALBUM_ART_LIGHT,
            ThemeConstants.ALBUM_ART_DARK -> true

            ThemeConstants.FOLLOW_SYSTEM -> {
                when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                    Configuration.UI_MODE_NIGHT_YES ->
                        AppearancePreferences.getLastDarkTheme() == ThemeConstants.ALBUM_ART_DARK
                    Configuration.UI_MODE_NIGHT_NO ->
                        AppearancePreferences.getLastLightTheme() == ThemeConstants.ALBUM_ART_LIGHT
                    else -> false
                }
            }

            ThemeConstants.DAY_NIGHT -> {
                if (CalendarUtils.isDayOrNight()) {
                    AppearancePreferences.getLastLightTheme() == ThemeConstants.ALBUM_ART_LIGHT
                } else {
                    AppearancePreferences.getLastDarkTheme() == ThemeConstants.ALBUM_ART_DARK
                }
            }

            else -> false
        }
    }

    /**
     * Returns true if the currently active album-art theme variant is the dark one.
     *
     * This is only meaningful when [isEffectiveAlbumArtTheme] returns true. The result
     * determines whether [com.madmax.player.theme.themes.dark.AlbumArtDark] or
     * [com.madmax.player.theme.themes.light.AlbumArtLight] is pushed into [ThemeManager].
     *
     * @param resources The current [Resources] instance.
     * @return true for the dark variant, false for the light variant.
     * @author Hamza417
     */
    fun isEffectiveAlbumArtDark(resources: Resources): Boolean {
        return when (AppearancePreferences.getTheme()) {
            ThemeConstants.ALBUM_ART_DARK -> true

            ThemeConstants.FOLLOW_SYSTEM -> {
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                        Configuration.UI_MODE_NIGHT_YES &&
                        AppearancePreferences.getLastDarkTheme() == ThemeConstants.ALBUM_ART_DARK
            }

            ThemeConstants.DAY_NIGHT -> {
                !CalendarUtils.isDayOrNight() &&
                        AppearancePreferences.getLastDarkTheme() == ThemeConstants.ALBUM_ART_DARK
            }

            else -> false
        }
    }

    fun updateNavAndStatusColors(resources: Resources, window: Window) {
        if (isNightMode(resources)) {
            darkBars(window)
        } else {
            lightBars(window)
        }
    }

    fun setBarColors(resources: Resources, window: Window) {
        when (AppearancePreferences.getTheme()) {
            ThemeConstants.LIGHT_THEME,
            ThemeConstants.SOAPSTONE,
            ThemeConstants.MATERIAL_YOU_LIGHT,
            ThemeConstants.HIGH_CONTRAST_LIGHT,
            ThemeConstants.ALBUM_ART_LIGHT -> {
                lightBars(window)
            }
            ThemeConstants.DARK_THEME,
            ThemeConstants.AMOLED,
            ThemeConstants.HIGH_CONTRAST_DARK,
            ThemeConstants.SLATE,
            ThemeConstants.OIL,
            ThemeConstants.MATERIAL_YOU_DARK,
            ThemeConstants.ALBUM_ART_DARK -> {
                darkBars(window)
            }
            ThemeConstants.FOLLOW_SYSTEM -> {
                when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                    Configuration.UI_MODE_NIGHT_YES -> {
                        darkBars(window)
                    }
                    Configuration.UI_MODE_NIGHT_NO -> {
                        lightBars(window)
                    }
                    Configuration.UI_MODE_NIGHT_UNDEFINED -> {
                        lightBars(window)
                    }
                }
            }
            ThemeConstants.DAY_NIGHT -> {
                if (CalendarUtils.isDayOrNight()) {
                    lightBars(window)
                } else {
                    darkBars(window)
                }
            }
        }
    }

    fun makeBarIconsWhite(window: Window) {
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = false
    }

    fun makeBarIconsBlack(window: Window) {
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = true
        WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightNavigationBars = true
    }
}
