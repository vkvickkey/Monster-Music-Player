package com.madmax.player.extensions.fragments

import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import java.util.function.Supplier

/*
 * Small builders for setting rows, shared by the Settings*Rows.kt files.
 */

/** An on/off setting. */
internal fun toggleRow(title: Int, summary: Int, get: () -> Boolean, set: (Boolean) -> Unit) = Preference(
        title = title,
        summary = summary,
        icon = -1,
        type = PreferenceType.SWITCH,
        onPreferenceAction = { view, _ -> set((view as MadMaxSwitch).isChecked) },
        valueProvider = Supplier { get() }
)

/**
 * A slider from [min] to [max] (whole numbers) with [default] marked, showing its value
 * through [label].
 */
internal fun sliderRow(
        title: Int,
        summary: Int,
        min: Int,
        max: Int,
        default: Int,
        get: () -> Int,
        set: (Int) -> Unit,
        label: (Int) -> String,
) = Preference(
        title = title,
        summary = summary,
        icon = -1,
        type = PreferenceType.SLIDER,
        onPreferenceAction = { view, _ ->
            set(Math.round((view as MadMaxSeekbar).getProgress()).coerceIn(min, max))
        },
        valueProvider = Supplier {
            SeekbarState(
                    position = get().toFloat(),
                    max = max.toFloat(),
                    min = min.toFloat(),
                    default = default.toFloat(),
                    leftLabel = false,
                    rightLabel = true,
                    rightLabelProvider = { progress, _, _ -> label(Math.round(progress)) },
            )
        }
)
