package com.madmax.player.models

import com.madmax.player.decorations.toggles.MadMaxButtonGroup

/**
 * Holds the state needed to initialize a [MadMaxButtonGroup] preference row.
 *
 * @param buttons The ordered list of [MadMaxButtonGroup.Companion.Button] items to display.
 * @param selectedIndex The zero-based index of the initially selected button.
 *
 * @author Hamza417
 */
data class ButtonGroupState(
        val buttons: List<MadMaxButtonGroup.Companion.Button>,
        val selectedIndex: Int,
)

