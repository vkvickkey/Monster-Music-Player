package com.madmax.player.extensions.fragments

import com.madmax.player.R
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.preferences.AccessibilityPreferences
import java.util.function.Supplier

/**
 * Rows of the Accessibility settings screen, shown by [BasePreferenceFragment.createAccessibilityPanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildAccessibilityPanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val userInterfaceHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.user_interface)

    val divider = Preference(
            title = R.string.dividers,
            summary = R.string.dividers_summary,
            icon = R.drawable.ic_divider,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AccessibilityPreferences.setDivider((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isDividerEnabled()
            }
    )

    val highlightClickedElement = Preference(
            title = R.string.highlight_clicked_element,
            summary = R.string.highlight_clicked_element_summary,
            icon = R.drawable.ic_highlight,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AccessibilityPreferences.setHighlightMode((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isHighlightMode()
            }
    )

    val outlineClickableElements = Preference(
            title = R.string.outline_clickable_elements,
            summary = R.string.outline_clickable_elements_summary,
            icon = R.drawable.ic_border_outer,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AccessibilityPreferences.setHighlightStroke((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isHighlightStroke()
            }
    )

    val miniPlayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

    val strokeAroundMiniplayer = Preference(
            title = R.string.stroke_around_miniplayer,
            summary = R.string.stroke_around_miniplayer_summary,
            icon = R.drawable.ic_border_outer,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AccessibilityPreferences.setStrokeAroundMiniplayer((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isStrokeAroundMiniplayerOn()
            }
    )

    val darkerMiniplayerShadow = Preference(
            title = R.string.darker_miniplayer_shadow,
            summary = R.string.darker_miniplayer_shadow_summary,
            icon = R.drawable.ic_opacity,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AccessibilityPreferences.setDarkerMiniplayerShadow((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isDarkerMiniplayerShadow()
            }
    )

    val animationsHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.animations)

    val reduceAnimations = Preference(
            title = R.string.reduce_animations,
            summary = R.string.reduce_animations_summary,
            icon = R.drawable.ic_animation,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AccessibilityPreferences.setReduceAnimations((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AccessibilityPreferences.isAnimationReduced()
            }
    )

    preferences.add(userInterfaceHeader)
    preferences.add(divider)
    preferences.add(highlightClickedElement)
    preferences.add(outlineClickableElements)
    preferences.add(miniPlayerHeader)
    preferences.add(strokeAroundMiniplayer)
    preferences.add(darkerMiniplayerShadow)
    preferences.add(animationsHeader)
    preferences.add(reduceAnimations)

    return preferences
}
