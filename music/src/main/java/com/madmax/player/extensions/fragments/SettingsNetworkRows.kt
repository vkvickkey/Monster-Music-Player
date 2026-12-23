package com.madmax.player.extensions.fragments

import android.app.AlertDialog
import android.text.InputType
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import com.madmax.player.R
import com.madmax.player.core.net.NetSettings
import com.madmax.player.core.playback.NotificationButtons
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.LyricsPreferences
import com.madmax.player.preferences.PlaybackPreferences

/*
 * Network settings: where lyrics come from, when they may download, and the User-Agent
 * sent with internet radio streams.
 */

/**
 * A setting typed in as text. [check] returns the value to save, or null to refuse it
 * with [invalidMessage]. An empty value restores the default.
 */
private fun BasePreferenceFragment.textRow(
        title: Int,
        summary: Int,
        hint: String,
        invalidMessage: Int,
        get: () -> String,
        check: (String) -> String?,
        set: (String) -> Unit,
) = Preference(
        title = title,
        summary = summary,
        icon = -1,
        type = PreferenceType.POPUP,
        valueProvider = { get().ifEmpty { getString(R.string.net_default_value) } },
        onPreferenceAction = { view, _ ->
            val input = EditText(requireContext()).apply {
                setText(get())
                this.hint = hint
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                setSingleLine()
            }
            AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(input)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val typed = input.text.toString().trim()
                    val value = if (typed.isEmpty()) "" else check(typed)
                    if (value == null) {
                        Toast.makeText(requireContext(), invalidMessage, Toast.LENGTH_LONG).show()
                    } else {
                        set(value)
                        (view as? TextView)?.text = value.ifEmpty { getString(R.string.net_default_value) }
                    }
                }
                .setNeutralButton(R.string.net_reset) { _, _ ->
                    set("")
                    (view as? TextView)?.text = getString(R.string.net_default_value)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
)

/** Lyrics download options, shown with the library metadata settings. */
internal fun BasePreferenceFragment.lyricsNetworkRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.lyrics_downloads),
        toggleRow(R.string.lyrics_wifi_only, R.string.lyrics_wifi_only_summary,
                LyricsPreferences::isLyricsWifiOnly, LyricsPreferences::setLyricsWifiOnly),
        textRow(R.string.lyrics_server, R.string.lyrics_server_summary, NetSettings.DEFAULT_LYRICS_SERVER,
                R.string.lyrics_server_invalid,
                LyricsPreferences::getLyricsServer,
                { NetSettings.normalizeServer(it) },
                LyricsPreferences::setLyricsServer),
)

private fun BasePreferenceFragment.notificationButtonLabel(button: Int): String = getString(when (button) {
    NotificationButtons.REPEAT -> R.string.notification_button_repeat
    NotificationButtons.FAVORITE -> R.string.notification_button_favorite
    NotificationButtons.SHUFFLE -> R.string.notification_button_shuffle
    NotificationButtons.REWIND -> R.string.notification_button_rewind
    NotificationButtons.FORWARD -> R.string.notification_button_forward
    else -> R.string.notification_button_none
})

/** The two extra buttons of the media notification and lock-screen controls. */
internal fun BasePreferenceFragment.notificationRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.notification_buttons),
        choicePopup(R.string.notification_button_left, R.string.notification_buttons_summary,
                NotificationButtons.CHOICES, { notificationButtonLabel(it) },
                PlaybackPreferences::getNotificationButtonLeft, PlaybackPreferences::setNotificationButtonLeft),
        choicePopup(R.string.notification_button_right, R.string.notification_buttons_summary,
                NotificationButtons.CHOICES, { notificationButtonLabel(it) },
                PlaybackPreferences::getNotificationButtonRight, PlaybackPreferences::setNotificationButtonRight),
)

/** Stream options, shown with the playback buffer settings. */
internal fun BasePreferenceFragment.streamRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.streams),
        textRow(R.string.stream_user_agent, R.string.stream_user_agent_summary, NetSettings.DEFAULT_STREAM_USER_AGENT,
                R.string.stream_user_agent_invalid,
                AudioPreferences::getStreamUserAgent,
                { NetSettings.cleanUserAgent(it) },
                AudioPreferences::setStreamUserAgent),
)
