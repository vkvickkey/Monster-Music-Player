package com.madmax.player.extensions.fragments

import android.os.Build
import android.widget.TextView
import com.madmax.player.R
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.preferences.BehaviourPreferences

/**
 * Rows of the Behavior settings screen, shown by [BasePreferenceFragment.createBehaviorPanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildBehaviorPanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    // List Preference
    val listHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.list)

    val fastScrollBehavior = Preference(
            title = R.string.fast_scroll_behavior,
            summary = R.string.fast_scroll_behavior_summary,
            icon = R.drawable.ic_swipe_vertical,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (BehaviourPreferences.getFastScrollBehavior()) {
                    BehaviourPreferences.HIDE_FAST_SCROLLBAR -> getString(R.string.hide)
                    BehaviourPreferences.FADE_FAST_SCROLLBAR -> getString(R.string.fade)
                    else -> getString(R.string.fade)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.hide),
                                PopupMenuItem(title = R.string.fade)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.hide -> {
                                    BehaviourPreferences.setFastScrollBehavior(BehaviourPreferences.HIDE_FAST_SCROLLBAR)
                                    (view as TextView).text = getString(R.string.hide)
                                }
                                R.string.fade -> {
                                    BehaviourPreferences.setFastScrollBehavior(BehaviourPreferences.FADE_FAST_SCROLLBAR)
                                    (view as TextView).text = getString(R.string.fade)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

    val predictiveBackToggle = Preference(
            title = R.string.predictive_back,
            summary = R.string.predictive_back_summary,
            icon = R.drawable.ic_back_gesture,
            type = PreferenceType.SWITCH,
            valueProvider = {
                BehaviourPreferences.isPredictiveBackEnabled()
            },
            onPreferenceAction = { view, callback ->
                val isChecked = (view as MadMaxSwitch).isChecked
                BehaviourPreferences.setPredictiveBack(isChecked)
            }
    )

    val hapticToggle = Preference(
            title = R.string.haptic_feedback,
            summary = R.string.haptic_feedback_summary,
            icon = R.drawable.ic_vibration,
            type = PreferenceType.SWITCH,
            valueProvider = {
                BehaviourPreferences.isHapticFeedbackEnabled()
            },
            onPreferenceAction = { view, callback ->
                val isChecked = (view as MadMaxSwitch).isChecked
                BehaviourPreferences.setHapticFeedback(isChecked)
            }
    )

    val fragmentTransition = Preference(
            title = R.string.transition,
            summary = R.string.transition_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (BehaviourPreferences.getFragmentTransition()) {
                    BehaviourPreferences.TRANSITION_Z -> getString(R.string.depth)
                    BehaviourPreferences.TRANSITION_X -> getString(R.string.drift)
                    else -> getString(R.string.fade)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.fade),
                                PopupMenuItem(title = R.string.depth),
                                PopupMenuItem(title = R.string.drift)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.fade -> {
                                    BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_FADE)
                                    (view as TextView).text = getString(R.string.fade)
                                }
                                R.string.depth -> {
                                    BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_Z)
                                    (view as TextView).text = getString(R.string.depth)
                                }
                                R.string.drift -> {
                                    BehaviourPreferences.setFragmentTransition(BehaviourPreferences.TRANSITION_X)
                                    (view as TextView).text = getString(R.string.drift)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val miniplayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

    val miniPlayerVisibilityToggle = Preference(
            title = R.string.keep_mini_player_visible,
            summary = R.string.keep_mini_player_visible_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            valueProvider = {
                BehaviourPreferences.isMiniplayerAlwaysVisible()
            },
            onPreferenceAction = { view, callback ->
                val isChecked = (view as MadMaxSwitch).isChecked
                BehaviourPreferences.setMiniplayerAlwaysVisible(isChecked)
            }
    )

    val playerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.player)

    val textChangeEffect = Preference(
            title = R.string.text_change_effect,
            summary = R.string.text_change_effect_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (BehaviourPreferences.getTextChangeEffect()) {
                    BehaviourPreferences.TEXT_EFFECT_NONE -> getString(R.string.no_effect)
                    BehaviourPreferences.TEXT_EFFECT_FADE -> getString(R.string.fade)
                    BehaviourPreferences.TEXT_EFFECT_SLIDE -> getString(R.string.slide)
                    BehaviourPreferences.TEXT_EFFECT_TYPEWRITING -> getString(R.string.typewriting)
                    else -> getString(R.string.typewriting)
                }
            },
            onPreferenceAction = { view, callback ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.no_effect),
                                PopupMenuItem(title = R.string.fade),
                                PopupMenuItem(title = R.string.slide),
                                PopupMenuItem(title = R.string.typewriting)
                        ),
                        onMenuItemClick = {
                            val effect = when (it) {
                                R.string.no_effect -> BehaviourPreferences.TEXT_EFFECT_NONE
                                R.string.fade -> BehaviourPreferences.TEXT_EFFECT_FADE
                                R.string.slide -> BehaviourPreferences.TEXT_EFFECT_SLIDE
                                else -> BehaviourPreferences.TEXT_EFFECT_TYPEWRITING
                            }
                            BehaviourPreferences.setTextChangeEffect(effect)
                            (view as TextView).text = getString(it)
                        },
                        onDismiss = {}
                ).show()
            }
    )

    preferences.add(listHeader)
    preferences.add(fastScrollBehavior)
    preferences.add(applicationHeader)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        preferences.add(predictiveBackToggle)
    }
    preferences.add(hapticToggle)
    preferences.add(fragmentTransition)
    preferences.add(miniplayerHeader)
    preferences.add(miniPlayerVisibilityToggle)
    preferences.add(playerHeader)
    preferences.add(textChangeEffect)

    return preferences
}
