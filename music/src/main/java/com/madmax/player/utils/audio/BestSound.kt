package com.madmax.player.utils.audio

import android.content.Context
import android.util.Log
import com.madmax.player.engine.output.AudioAutoConfig
import com.madmax.player.engine.output.AudioAutoConfigurator
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.BestSoundPreferences

/** Applies [BestSoundPreferences] and then the best settings for the current output. */
object BestSound {

    /** Returns the output auto-configuration result, or null when the output couldn't be read. */
    fun apply(context: Context): AudioAutoConfig.Result? {
        BestSoundPreferences.apply()
        return try {
            AudioAutoConfigurator.applyForCurrentOutput(context)
        } catch (e: Exception) {
            Log.e("BestSound", "Output auto-configuration failed", e)
            null
        }
    }

    /** Once per install, and once after an update that changes the profile. */
    fun applyIfDue(context: Context) {
        if (BestSoundPreferences.isDue()) apply(context)
        if (BestSoundPreferences.isOutputRulesDue()) {
            BestSoundPreferences.markOutputRulesApplied()
            // Unless the user turned output auto-configuration off: the current output now,
            // every other output once when it is next connected.
            if (AudioPreferences.isAutoConfigureOutputsEnabled()) {
                AudioPreferences.forgetAutoConfiguredDevices()
                try {
                    AudioAutoConfigurator.applyForCurrentOutput(context)
                } catch (e: Exception) {
                    Log.e("BestSound", "Output auto-configuration failed", e)
                }
            }
        }
    }
}
