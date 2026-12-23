package com.madmax.player.engine.services

import android.content.Context
import android.content.Intent
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import com.madmax.player.core.playback.HeadsetButtonPolicy
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.preferences.PlaybackPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Headset / earbud play-pause button (Settings > Audio > Headset Buttons): counts quick presses
 * and holds and runs the chosen action on the player. Used by [MadMaxPlayerService]'s session callback.
 */
internal class HeadsetButtonHandler(private val scope: CoroutineScope, private val context: Context) {

    private var pressCounter: HeadsetButtonPolicy.PressCounter? = null
    private var pressWindowMs = -1L
    private var resolveJob: Job? = null
    private var longPressHandled = false

    /**
     * Counts presses of the headset button. A hold runs the long-press action once (and its
     * release is ignored); otherwise each release is a press, and the action for the number of
     * quick presses runs once no further press can change it.
     */
    fun handle(player: Player, event: KeyEvent) {
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if ((event.repeatCount > 0 || event.isLongPress) && !longPressHandled) {
                    val longAction = PlaybackPreferences.getHeadsetLongPressAction()
                    if (longAction != HeadsetButtonPolicy.ACTION_NOTHING) {
                        longPressHandled = true
                        resolveJob?.cancel()
                        pressCounter?.reset()
                        perform(player, longAction)
                    }
                }
            }
            KeyEvent.ACTION_UP -> {
                if (longPressHandled) {
                    longPressHandled = false
                    return
                }
                val windowMs = PlaybackPreferences.getHeadsetPressWindowMs().toLong()
                val counter = pressCounter?.takeIf { pressWindowMs == windowMs }
                    ?: HeadsetButtonPolicy.PressCounter(windowMs).also {
                        pressCounter = it
                        pressWindowMs = windowMs
                    }
                val count = counter.press(SystemClock.uptimeMillis())
                val doubleAction = PlaybackPreferences.getHeadsetDoublePressAction()
                val tripleAction = PlaybackPreferences.getHeadsetTriplePressAction()
                val action = HeadsetButtonPolicy.actionFor(count, doubleAction, tripleAction)
                resolveJob?.cancel()
                if (HeadsetButtonPolicy.shouldWaitForMore(count, doubleAction, tripleAction)) {
                    resolveJob = scope.launch(Dispatchers.Main) {
                        delay(windowMs)
                        counter.reset()
                        perform(player, action)
                    }
                } else {
                    counter.reset()
                    perform(player, action)
                }
            }
        }
    }

    private fun perform(player: Player, action: Int) {
        Log.d(TAG, "Headset button action: $action")
        if (action != HeadsetButtonPolicy.ACTION_PLAY_PAUSE && action != HeadsetButtonPolicy.ACTION_NOTHING) {
            vibrateIfWanted()
        }
        when (action) {
            HeadsetButtonPolicy.ACTION_PLAY_PAUSE -> Util.handlePlayPauseButtonAction(player)
            HeadsetButtonPolicy.ACTION_NEXT -> {
                MediaPlaybackManager.lastNavigationDirection = true
                player.seekToNext()
            }
            HeadsetButtonPolicy.ACTION_PREVIOUS -> {
                MediaPlaybackManager.lastNavigationDirection = false
                player.seekToPrevious()
            }
            HeadsetButtonPolicy.ACTION_SEEK_FORWARD -> {
                val duration = player.duration
                val target = player.currentPosition + HeadsetButtonPolicy.SEEK_STEP_MS
                player.seekTo(if (duration > 0) target.coerceAtMost(duration) else target)
            }
            HeadsetButtonPolicy.ACTION_SEEK_BACK ->
                player.seekTo((player.currentPosition - HeadsetButtonPolicy.SEEK_STEP_MS).coerceAtLeast(0L))
        }
    }

    /** Short buzz so the user knows a multi-press or hold was recognised (Headset Buttons > Vibrate). */
    private fun vibrateIfWanted() {
        if (!PlaybackPreferences.isHeadsetVibrate()) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(VIBRATE_MS)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "No vibrate permission", e)
        }
    }

    private companion object {
        const val TAG = "MadMaxPlayerService"
        const val VIBRATE_MS = 40L
    }
}

/** The key event carried by a media button intent. */
internal fun Intent.mediaKeyEvent(): KeyEvent? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(Intent.EXTRA_KEY_EVENT)
    }
