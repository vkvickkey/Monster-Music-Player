package com.madmax.player.engine.services

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.madmax.player.core.output.OutputPcmFormat
import com.madmax.player.core.output.OutputDither
import com.madmax.player.engine.output.OutputDitherSetting
import com.madmax.player.core.playback.PlayCountPolicy
import com.madmax.player.core.playback.BufferPolicy
import com.madmax.player.core.playback.DecoderPolicy
import com.madmax.player.core.playback.MediaButtonLog
import com.madmax.player.core.playback.NotificationButtons
import android.os.SystemClock
import com.madmax.player.engine.R
import com.madmax.player.engine.audio.MadMaxAudioSink
import com.madmax.player.engine.audio.ReplayGainCalculator
import com.madmax.player.engine.audio.SharedAudioMixer
import com.madmax.player.engine.audio.TrackGain
import com.madmax.player.engine.dsd.DopRoute
import com.madmax.player.engine.extractors.DsdExtractor
import com.madmax.player.engine.managers.AudioPipelineManager
import com.madmax.player.engine.managers.setAudioSource
import com.madmax.player.engine.managers.AudioProcessorManager
import com.madmax.player.engine.model.FidelityScore
import com.madmax.player.engine.output.AudioAutoConfigurator
import com.madmax.player.engine.output.OutputPolicy
import com.madmax.player.engine.managers.CrossfadePlayerManager
import com.madmax.player.engine.managers.EqualizerManager
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.engine.managers.OutputProfileManager
import com.madmax.player.engine.managers.PlaybackStateManager
import com.madmax.player.engine.managers.PlaybackVolumeManager
import com.madmax.player.engine.managers.VisualizerManager
import com.madmax.player.engine.model.AudioPipelineSnapshot
import com.madmax.player.engine.notifications.PlaybackErrorNotifier
import com.madmax.player.engine.usb.UsbDacDriver
import com.madmax.player.engine.utils.BluetoothCodecReader
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.manager.SharedPreferences.initRegisterSharedPreferenceChangeListener
import com.madmax.player.manager.SharedPreferences.unregisterSharedPreferenceChangeListener
import com.madmax.player.preferences.AppearancePreferences
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.AudioSettingsReset
import com.madmax.player.preferences.EffectsPreferences
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.core.audioinfo.AudioInfoLabels
import com.madmax.player.core.audioinfo.DspScore
import com.madmax.player.core.audioinfo.OutputFlags
import com.madmax.player.core.audioinfo.RequestedActual
import com.madmax.player.core.audioinfo.StageStatus
import com.madmax.player.shared.models.GraphicEqLayout
import kotlin.math.abs
import com.madmax.player.engine.audio.NativeResampler
import com.madmax.player.engine.effects.SessionAnnouncer
import com.madmax.player.engine.effects.SystemEffectsBridge
import com.madmax.player.preferences.OutputProfilePreferences
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.preferences.PlayerPreferences
import com.madmax.player.preferences.ShufflePreferences
import com.madmax.player.preferences.UserInterfacePreferences
import com.madmax.player.preferences.VisualizerPreferences
import com.madmax.player.repository.constants.MediaConstants
import com.madmax.player.repository.database.instances.AudioDatabase
import com.madmax.player.repository.models.Audio
import android.media.MediaMetadataRetriever
import androidx.core.net.toUri
import com.madmax.player.repository.metadata.LyricsMetaHelper
import com.madmax.player.repository.repositories.LrcRepository
import com.madmax.player.repository.repositories.AudioRepository
import com.madmax.player.repository.repositories.SongStatRepository
import com.madmax.player.repository.utils.AudioUtils.getProperAlbum
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import com.madmax.player.engine.managers.EffectsManager
import com.madmax.player.repository.services.LibraryChangeWatcher

/**
 * Service responsible for managing audio playback using ExoPlayer with dynamic decoder switching support.
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class MadMaxPlayerService : MediaLibraryService(), SharedPreferences.OnSharedPreferenceChangeListener {

    @Inject
    lateinit var audioRepository: AudioRepository

    @Inject
    lateinit var songStatRepository: SongStatRepository

    private var mediaSession: MediaLibrarySession? = null

    private lateinit var playerManager: CrossfadePlayerManager
    private val isPlayerInitialized: Boolean
        get() = ::playerManager.isInitialized && playerManager.activePlayer != null

    // Helper property to access the active ExoPlayer to minimize diffs
    private val player: ExoPlayer
        get() = playerManager.activePlayer ?: throw IllegalStateException("Player not initialized")

    private var renderersFactory: DefaultRenderersFactory? = null

    /** Play-state broadcasts for scrobbler apps (Settings > Scrobbling). */
    private val scrobbleBroadcaster by lazy { ScrobbleBroadcaster(applicationContext) }

    private val systemEventReceiver by lazy {
        SystemEventReceiver(applicationContext) { playerManager.activePlayer }
    }

    /**
     * The mediaId of the media item that was playing before the most recent item transition.
     * Used in conjunction with [previousItemEndPositionMs] and [previousItemDurationMs] to
     * decide whether the previous song was skipped.
     */
    private var previousItemMediaId: String? = null

    /**
     * The playback position (ms) captured just before the most recent item transition.
     * Populated in {@link Player.Listener#onPositionDiscontinuity}.
     */
    private var previousItemEndPositionMs: Long = 0L

    /**
     * The total duration (ms) of the previous media item captured just before the transition.
     * Populated in {@link Player.Listener#onPositionDiscontinuity}.
     */
    private var previousItemDurationMs: Long = 0L

    /**
     * Whether the player was actively playing audio just before the most recent item transition.
     * This acts as a gatekeeper so stats are only recorded for songs the user actually heard,
     * not ones they skipped past while the player was paused or idle.
     */
    private var wasPlayingBeforeTransition: Boolean = false

    /**
     * Holds the media ID of a song that needs its play recorded once the player actually
     * starts playing. This happens when a new queue is set — ExoPlayer fires the item
     * transition callback before [Player.play] is called, so [Player.playWhenReady] is
     * still false at that moment and the play would be silently missed. We park the ID here
     * and flush it as soon as playback begins.
     */
    private var pendingPlayRecordMediaId: String? = null

    /** Waits for the current track to reach the "count as played" point; see [recordPlayWhenCounted]. */
    private var playRecordJob: Job? = null

    /** Per-track resume (Settings > Playback > Remember Track Position); see [TrackResumeController]. */
    private val trackResumeController by lazy {
        TrackResumeController(
                context = applicationContext,
                scope = serviceScope,
                loadAudio = { audioRepository.getAudioById(it) },
                playerOrNull = { if (isPlayerInitialized) player else null })
    }

    /** Headset button actions (Settings > Audio > Headset Buttons); see [HeadsetButtonHandler]. */
    private val headsetButtonHandler by lazy { HeadsetButtonHandler(serviceScope, applicationContext) }

    /** When a Bluetooth output last connected (elapsedRealtime), for the media-button grace period. */
    @Volatile
    private var bluetoothConnectedAtMs = 0L

    /**
     * The duration of the song that is CURRENTLY loaded and ready to play, kept fresh by
     * reading [player.duration] once the player reaches STATE_READY (the only state where
     * the duration is guaranteed to be accurate).
     *
     * Why do we need this? When the user skips a track, ExoPlayer fires
     * onPositionDiscontinuity AFTER it has already transitioned its internal state to the
     * new item. At that point, player.duration already reflects the INCOMING song (or
     * C.TIME_UNSET if it is still buffering) — not the outgoing one we actually want.
     * By caching the duration here we always have the correct value ready when we need it.
     */
    private var currentItemDurationMs: Long = 0L

    /**
     * Manages the balance and downmix [androidx.media3.common.audio.ChannelMixingAudioProcessor]
     * instances. Extracted to keep audio processing logic out of the service.
     */
    private val audioProcessorManager = AudioProcessorManager()

    /**
     * Posts silent error notifications when a track cannot be played.
     * Initialized in [onCreate] once a valid [Context] is available.
     */
    private lateinit var playbackErrorNotifier: PlaybackErrorNotifier

    private val serviceScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val mainHandler = Handler(Looper.getMainLooper())

    /** ReplayGain per media id for the current mode; cleared whenever the RG preferences change. */
    private val replayGainCache = ConcurrentHashMap<String, ReplayGainCalculator.Result>()
    private val replayGainLookups: MutableSet<String> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var replayGainGeneration = 0
    private var periodicStateSaveJob: Job? = null

    /**
     * An in-memory copy of the full audio library, kept fresh by collecting the Room
     * Flow in [onCreate]. Using a Flow means we never need to hit the database on every
     * [onGetChildren] call — the list is always ready and up to date.
     *
     * Populated asynchronously on first launch; empty list is the safe default while
     * the first DB emission is still on its way.
     */
    private var cachedSongList: List<Audio> = emptyList()

    /**
     * Tracks whether we are currently in a silent fallback retry (either FFmpeg or Android
     * platform decoder) for a failed track. When true the next decoding error on the same item
     * is treated as a final failure, the original decoder is restored and the track is skipped.
     */
    private var decoderFallbackActive = false

    /** True only when the active fallback retry is specifically using FFmpeg (for Audio Info). */
    private var ffmpegFallbackActive = false

    /** The [MediaItem] that triggered the decoding error we are retrying via fallback. */
    private var ffmpegFallbackItem: MediaItem? = null

    /** The decoder the user had configured before a fallback attempt was started. */
    private var preFallbackDecoder: Int = AudioPreferences.LOCAL_DECODER

    /**
     * The name of the most recently initialized audio decoder, captured via [analyticsListener].
     * Defaults to "Unknown" until [AnalyticsListener.onAudioDecoderInitialized] fires.
     */
    private var currentDecoderName: String = "Unknown"

    /**
     * The compressed source [Format] most recently delivered to the audio renderer.
     * Updated via [AnalyticsListener.onAudioInputFormatChanged]; `null` before the
     * first track is decoded.
     */
    private var currentAudioInputFormat: Format? = null

    /**
     * The currently active audio output device, or `null` if detection has not yet
     * run. Updated whenever [audioDeviceCallback] fires or [detectActiveOutputDevice]
     * is called explicitly.
     */
    private var currentOutputDevice: AudioDeviceInfo? = null

    /** Coroutine job that pushes a fresh [AudioPipelineSnapshot] every 3 seconds while playing. */
    private var snapshotPulseJob: Job? = null

    /**
     * Debounce job that coalesces rapid-fire [buildAndPushSnapshot] calls into a single
     * trailing push. During a song transition, up to 6 callbacks can fire within ~200ms
     * (decoder init, format change, item transition, state ready, playing changed, pulse).
     * Rather than pushing 6 duplicate snapshots, we cancel any pending push and schedule
     * one new push after a short cooldown — only the last call in the burst wins.
     */
    private var snapshotDebounceJob: Job? = null

    /**
     * Debounce job for saving playback state after manual seeking.
     */
    private var seekStateSaveJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        LibraryChangeWatcher.attach(applicationContext)
        AudioPreferences.migrateDecoderToAutomaticOnce()
        initRegisterSharedPreferenceChangeListener(applicationContext)
        playbackErrorNotifier = PlaybackErrorNotifier(applicationContext)

        // Register the USB DAC driver so it starts listening for permission results.
        // This must happen before any USB device could be plugged in during the service lifetime.
        UsbDacDriver.getInstance(applicationContext).attach()

        // Listen for USB DAC attach/detach so the audio pipeline snapshot stays current
        // and we can log routing changes for diagnostics.
        UsbDacManager.addListener(usbDacManagerListener)

        // Pause On Screen Off and Wait For Storage.
        systemEventReceiver.register()

        // DVC, play/pause/seek fades and ducking (the gain stage sits in the post-mix chain).
        PlaybackVolumeManager.attach(applicationContext)

        // Expose the processor via VisualizerManager so the player fragment can call
        // setDirectOutput() and wire the lock-free twin-buffer path without a service bind.
        VisualizerManager.processor = audioProcessorManager.visualizerProcessor

        // Wire the native DSP processor into EqualizerManager so gain, preamp, and enable
        // changes driven by the UI are forwarded to the live audio pipeline immediately.
        EqualizerManager.attachProcessor(audioProcessorManager.nativeDspProcessor)
        // Spatial Audio, Bass Enhance, Clarity, Loudness and Volume Leveler settings.
        EffectsManager.attach(audioProcessorManager.nativeDspProcessor)

        // Initialize the RenderersFactory once.
        renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableOffload: Boolean): AudioSink {
                val hiresEnabled = AudioPreferences.isHiresOutputEnabled()

                // Check if the user WANTS to preserve surround sound for their USB DAC
                // You'd add this boolean to your AudioPreferences
                val forceStereoDownmix = AudioPreferences.isStereoDownmixForced()

                audioProcessorManager.applyBalance(EqualizerPreferences.getBalance())
                audioProcessorManager.applyStereoWidth(EqualizerPreferences.getStereoWidth())
                audioProcessorManager.applyTapeSaturationDrive(EqualizerPreferences.getTapeSaturationDrive())
                audioProcessorManager.applyKaraokeMode(EqualizerPreferences.isKaraokeModeEnabled())
                audioProcessorManager.applyNightMode(EqualizerPreferences.isNightModeEnabled())
                // applyEqualizerState covers 10-band EQ, bass, treble, preamp, and enabled flag.
                audioProcessorManager.applyEqualizerState()
                // Reverb is applied after all tone-shaping so it adds only spatial depth.
                audioProcessorManager.applyReverb(
                        ambienceMix(),
                        EqualizerPreferences.getReverbDecay(),
                        EqualizerPreferences.getReverbDamp(),
                        EqualizerPreferences.getReverbSize()
                )
                // Mono, limiter and dither run at the end of the native DSP chain.
                audioProcessorManager.applyOutputStages()

                // Build the processor array dynamically
                val processors = mutableListOf<AudioProcessor>()

                if (AudioPreferences.isSkipSilenceEnabled()) {
                    // Trim digital silence first while the stream is uncolored.
                    processors.add(audioProcessorManager.silenceTrimmingProcessor)
                }

                if (forceStereoDownmix) {
                    processors.add(audioProcessorManager.downmixProcessor)
                }

                // Vocal removal runs before the EQ/effects chain so center-channel
                // subtraction is not colored by subsequent tonal processing.
                processors.add(audioProcessorManager.karaokeProcessor)

                // Unified native DSP: EQ → bass/treble shelves → M/S widening → balance → saturation.
                // Also feeds the processed mono downmix to the shared FFTContext.
                processors.add(audioProcessorManager.nativeDspProcessor)

                // Dynamic range compression runs after all tonal/spatial effects so it
                // can respond to the final loudness of the mix.
                processors.add(audioProcessorManager.nightModeProcessor)

                // Visualizer always goes last so the spectrum display reflects every
                // active effect in the chain.
                processors.add(audioProcessorManager.visualizerProcessor)

                val audioSink = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(hiresEnabled)
                    .setAudioProcessors(processors.toTypedArray())
                    .build()

                // If the user has a home theater / USB DAC, we MIGHT want offload for Atmos/Dolby
                val offloadMode = if (!forceStereoDownmix) {
                    if (AudioPreferences.isGaplessPlaybackEnabled()) {
                        DefaultAudioSink.OFFLOAD_MODE_ENABLED_GAPLESS_REQUIRED
                    } else {
                        DefaultAudioSink.OFFLOAD_MODE_ENABLED_GAPLESS_NOT_REQUIRED
                    }
                } else {
                    DefaultAudioSink.OFFLOAD_MODE_DISABLED
                }

                audioSink.setOffloadMode(offloadMode)

                /**
                 * Wrap the [DefaultAudioSink] with [MadMaxAudioSink] as an exclusive router.
                 * The wrapper selects exactly one output path — USB DAC, AAudio, Oboe, or the
                 * standard AudioTrack — and routes all audio there. The [DefaultAudioSink] is
                 * only used when the AudioTrack path is active; for native paths it is kept
                 * idle (via the factory) so no AudioTrack is ever created unnecessarily.
                 */
                return MadMaxAudioSink(
                        defaultSinkProvider = { audioSink },
                        context = context,
                        nativeDsp = audioProcessorManager.nativeDspProcessor,
                        visualizer = audioProcessorManager.visualizerProcessor,
                        compressor = audioProcessorManager.nightModeProcessor)
            }

            override fun buildAudioRenderers(
                    context: Context,
                    extensionRendererMode: Int,
                    mediaCodecSelector: MediaCodecSelector,
                    enableDecoderFallback: Boolean,
                    audioSink: AudioSink,
                    eventHandler: Handler,
                    eventListener: AudioRendererEventListener,
                    out: ArrayList<Renderer>
            ) {
                super.buildAudioRenderers(
                        context,
                        extensionRendererMode,
                        mediaCodecSelector,
                        enableDecoderFallback,
                        audioSink,
                        eventHandler,
                        eventListener,
                        out
                )
            }
        }

        // Build the initial player instance
        buildPlayer()

        // Initialize MediaSession
        val sessionActivityIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }

        mediaSession = MediaLibrarySession.Builder(this, playerManager.getSessionPlayer()!!, LibraryCallback())
            .setSessionActivity(sessionActivityIntent!!)
            .setId("ExoPlayerServiceSession")
            .build()

        // Set initial repeat button in the notification
        refreshNotificationButtons()

        // Keep the notification's favorite button in sync with the currently playing song's
        // favorite state no matter where the toggle happened (notification button, in-app song
        // menu, mini/full player heart icon, etc.). Every one of those call sites eventually
        // calls MediaPlaybackManager.notifyCurrentSongUpdated() (or otherwise emits
        // songPositionFlow), so collecting it here guarantees both surfaces stay consistent.
        serviceScope.launch(Dispatchers.Main.immediate) {
            MediaPlaybackManager.songPositionFlow.collect {
                refreshNotificationButtons()
            }
        }

        // Detect the current output device and subscribe to future device changes so the
        // snapshot is refreshed whenever headphones or a BT device is connected / disconnected.
        currentOutputDevice = detectActiveOutputDevice()
        OutputProfileManager.onOutputDeviceChanged(currentOutputDevice)
        AudioAutoConfigurator.onOutputChanged(this)
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        // Best-effort Bluetooth codec readout for the pipeline dialog; refresh once the proxy binds.
        BluetoothCodecReader.start(this) { buildAndPushSnapshot() }

        // Respond to on-demand snapshot requests emitted by the UI (e.g., AudioPipelineDialog
        // opening). The collect runs on the main dispatcher so player APIs are safe to call.
        serviceScope.launch(Dispatchers.Main.immediate) {
            AudioPipelineManager.refreshRequestFlow.collect {
                buildAndPushSnapshot()
            }
        }

        // Keep an up-to-date song list in memory. Room emits a fresh list every time the
        // library changes (scan, delete, etc.) so onGetChildren always returns current data
        // without a blocking database call.
        serviceScope.launch {
            audioRepository.getAllAudio().collect { list ->
                cachedSongList = list
            }
        }
    }

    /**
     * configures the RenderersFactory based on user preferences and builds a new ExoPlayer instance.
     * If a player already exists, it is released before creating the new one.
     */
    private fun buildPlayer() {
        updateSystemEffects()
        // Configure extension mode based on preferences
        // Automatic → ON (platform first, FFmpeg for the rest); FFmpeg → PREFER; Android → OFF.
        val extensionMode = DecoderPolicy.extensionMode(AudioPreferences.getAudioDecoder())

        // Configure LoadControl with optimized buffer settings based on hi-res mode
        val hiresEnabled = AudioPreferences.isHiresOutputEnabled()

        val loadControl = run {
            // Automatic: 5/15 s for Hi-Res float, 2.5/10 s otherwise; or the Decode Buffer setting.
            val d = BufferPolicy.durations(AudioPreferences.getDecodeBufferSeconds(), hiresEnabled)
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(d[0], d[1], d[2], d[3])
                .setPrioritizeTimeOverSizeThresholds(!hiresEnabled)
                .build()
        }

        Log.i(TAG, "LoadControl configured for ${if (hiresEnabled) "Hi-Res" else "Standard"} mode")

        // Build new player manager instance
        // The AudioTrack gets float and no processors: MadMaxAudioSink runs the whole post-mix
        // chain (DVC, DSP, effects, speed) itself, the same as on every other output.
        val defaultAudioSink = DefaultAudioSink.Builder(this)
            .setEnableFloatOutput(true)
            .setAudioProcessors(emptyArray())
            .build()
        // One fixed session for the real AudioTrack, so system effects can find MadMax's audio.
        defaultAudioSink.setAudioSessionId(effectsSessionId)

        val sharedMixer = SharedAudioMixer(MadMaxAudioSink(
                defaultSinkProvider = { defaultAudioSink },
                context = this,
                nativeDsp = audioProcessorManager.nativeDspProcessor,
                visualizer = audioProcessorManager.visualizerProcessor,
                compressor = audioProcessorManager.nightModeProcessor,
                karaoke = audioProcessorManager.karaokeProcessor
        ), outputPolicy = createOutputPolicy())

        playerManager = CrossfadePlayerManager(this, sharedMixer, audioProcessorManager, extensionMode, loadControl)
        applyCrossfadeDuration()
        playerManager.eventListener = playerListener
        playerManager.analyticsListener = analyticsListener
        playerManager.onActivePlayerChanged = { newPlayer ->
            mediaSession?.player = newPlayer
        }
        playerManager.replayGainResolver = ::resolveTrackGain

        // Set initial silence state based on preferences
        setSilenceState()

        // Configure gapless playback
        configureGaplessPlayback()

        // Apply saved repeat mode
        applyRepeatMode(PlayerPreferences.getRepeatMode())

        // Restore the saved playback speed and pitch so the user's settings are honored
        // from the very first song — no need to touch a knob to get it going.
        applyPlaybackParameters(
                EqualizerPreferences.getPlaybackSpeed(),
                EqualizerPreferences.getPitch()
        )
    }

    /**
     * Handles the dynamic switching of the audio decoder.
     * Captures current playback state (full queue + position), rebuilds the player with new
     * decoder settings, restores the entire queue and resumes from the same track/position.
     */
    private fun switchDecoder() {
        val mediaItems = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val currentIndex = player.currentMediaItemIndex
        val currentPos = player.currentPosition
        val playWhenReady = player.playWhenReady || MediaPlaybackManager.isPlaybackActive()

        // Release the old player to free up codecs/resources
        playerManager.release()

        // Build the new player with updated Factory settings
        buildPlayer()

        // Restore the full queue and position
        if (mediaItems.isNotEmpty()) {
            player.setMediaItems(mediaItems, currentIndex, currentPos)
            player.playWhenReady = playWhenReady
            player.prepare()
        }

        // Update the session to point to the new player instance
        mediaSession?.player = playerManager.getSessionPlayer()!!
    }

    /**
     * Handles the dynamic switching between hi-res and standard audio modes.
     * Captures current playback state, rebuilds the player with new audio output settings,
     * restores the state seamlessly for real-time mode switching.
     */
    private fun switchAudioMode() {
        val mediaItems = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val currentIndex = player.currentMediaItemIndex
        val currentPos = player.currentPosition
        val playWhenReady = player.playWhenReady || MediaPlaybackManager.isPlaybackActive()
        val hiresEnabled = AudioPreferences.isHiresOutputEnabled()

        Log.i(TAG, "Switching audio mode to: ${if (hiresEnabled) "Hi-Res (32-bit Float)" else "Standard (16-bit PCM)"}")

        // Release the old player to free up audio resources
        playerManager.release()

        // Build the new player with updated audio sink and buffer settings
        buildPlayer()

        // Restore the full queue and position seamlessly
        if (mediaItems.isNotEmpty()) {
            player.setMediaItems(mediaItems, currentIndex, currentPos)
            player.playWhenReady = playWhenReady
            player.prepare()
        }

        // Update the session to point to the new player instance
        mediaSession?.player = playerManager.getSessionPlayer()!!

        Log.i(TAG, "Audio mode switch completed successfully")
    }

    /**
     * Configures gapless playback based on user preferences.
     * When enabled, the player will seamlessly transition between tracks without silence.
     */
    private fun configureGaplessPlayback() {
        val gaplessEnabled = AudioPreferences.isGaplessPlaybackEnabled()
        player.pauseAtEndOfMediaItems = !gaplessEnabled
    }

    private fun applyRepeatMode(repeatMode: Int) {
        when (repeatMode) {
            MediaConstants.REPEAT_ONE -> {
                player.repeatMode = Player.REPEAT_MODE_ONE
            }
            MediaConstants.REPEAT_QUEUE -> {
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            else -> { // REPEAT_OFF
                player.repeatMode = Player.REPEAT_MODE_OFF
            }
        }
        MediaPlaybackManager.notifyRepeatMode(repeatMode)
        // Push the updated repeat button to the media notification alongside the favorite button
        refreshNotificationButtons()
        Log.d(TAG, "Repeat mode applied: $repeatMode")
    }

    /**
     * Puts the two buttons chosen in Settings > Audio > Notification into the media
     * notification and lock-screen controls. [isFavorite] overrides the current song's state
     * right after a toggle, before the database catches up.
     */
    private fun refreshNotificationButtons(isFavorite: Boolean? = null) {
        val favorite = isFavorite ?: (MediaPlaybackManager.getCurrentSong()?.isFavorite ?: false)
        val buttons = NotificationButtons.slots(
                PlaybackPreferences.getNotificationButtonLeft(),
                PlaybackPreferences.getNotificationButtonRight()
        ).map { button ->
            when (button) {
                NotificationButtons.FAVORITE -> buildFavoriteCommandButton(favorite)
                NotificationButtons.SHUFFLE -> buildShuffleCommandButton(ShufflePreferences.isShuffleEnabled())
                NotificationButtons.REWIND -> buildSeekCommandButton(forward = false)
                NotificationButtons.FORWARD -> buildSeekCommandButton(forward = true)
                else -> buildRepeatCommandButton(PlayerPreferences.getRepeatMode())
            }
        }
        mediaSession?.setCustomLayout(buttons)
    }

    @Suppress("DEPRECATION")
    private fun buildShuffleCommandButton(enabled: Boolean): CommandButton {
        return CommandButton.Builder(if (enabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(if (enabled) "Shuffle On" else "Shuffle Off")
            .setSessionCommand(SessionCommand(COMMAND_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()
    }

    @Suppress("DEPRECATION")
    private fun buildSeekCommandButton(forward: Boolean): CommandButton {
        return CommandButton.Builder(if (forward) CommandButton.ICON_SKIP_FORWARD_10 else CommandButton.ICON_SKIP_BACK_10)
            .setDisplayName(if (forward) "Forward 10 seconds" else "Back 10 seconds")
            .setSessionCommand(SessionCommand(if (forward) COMMAND_SEEK_FORWARD else COMMAND_SEEK_BACK, Bundle.EMPTY))
            .build()
    }

    /** Builds a CommandButton representing the current repeat state for the notification. */
    @Suppress("DEPRECATION")
    private fun buildRepeatCommandButton(repeatMode: Int): CommandButton {
        val (iconRes, displayName) = when (repeatMode) {
            MediaConstants.REPEAT_ONE -> Pair(R.drawable.ic_repeat_one, "Repeat One")
            MediaConstants.REPEAT_QUEUE -> Pair(R.drawable.ic_repeat, "Repeat Queue")
            else -> Pair(R.drawable.ic_repeat_off, "Repeat Off")
        }

        return CommandButton.Builder(
                CommandButton.ICON_REPEAT_OFF)
            .setDisplayName(displayName)
            .setIconResId(iconRes)
            .setSessionCommand(SessionCommand(COMMAND_TOGGLE_REPEAT, Bundle.EMPTY))
            .build()
    }

    /**
     * Builds a CommandButton for the notification that lets the user toggle the current song
     * as a favorite. The icon respects the user's preference for a heart vs. thumbs-up style.
     *
     * @param isFavorite Whether the current song is already marked as a favorite.
     */
    @Suppress("DEPRECATION")
    private fun buildFavoriteCommandButton(isFavorite: Boolean): CommandButton {
        val useLikeIcon = UserInterfacePreferences.isLikeIconInsteadOfThumb()
        val (iconRes, displayName) = if (isFavorite) {
            if (useLikeIcon) Pair(R.drawable.ic_thumb_up, "Remove from Favorites")
            else Pair(R.drawable.ic_favorite_filled, "Remove from Favorites")
        } else {
            if (useLikeIcon) Pair(R.drawable.ic_thumb_up_off, "Add to Favorites")
            else Pair(R.drawable.ic_favorite_border, "Add to Favorites")
        }

        return CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(displayName)
            .setIconResId(iconRes)
            .setSessionCommand(SessionCommand(COMMAND_TOGGLE_FAVORITE, Bundle.EMPTY))
            .build()
    }

    private fun setSilenceState() {
        // Media3's own silence skipping is for speech: it shortens every pause, also inside a
        // song. MadMax's SilenceTrimmingProcessor does skip silence for music (start, end and
        // long gaps only), so Media3's stays off whatever the setting.
        player.skipSilenceEnabled = false
    }

    /**
     * Silently retries [failedItem] using [fallbackDecoder] (FFmpeg when primary was
     * Android/Automatic, or Android platform decoder when primary was FFmpeg).
     *
     * The full queue and playback position are preserved; only the renderer mode is changed.
     * The preference store is NOT modified so the user's chosen decoder is kept intact.
     * If [failedItem] is null the call is a no-op (track already gone).
     */
    private fun retryWithDecoderFallback(failedItem: MediaItem?, fallbackDecoder: Int) {
        if (failedItem == null) {
            Log.w(TAG, "retryWithDecoderFallback: no failed item, aborting.")
            decoderFallbackActive = false
            ffmpegFallbackActive = false
            return
        }

        val fallbackExtensionMode = DecoderPolicy.extensionMode(fallbackDecoder)
        val fallbackName = if (fallbackDecoder == AudioPreferences.FFMPEG) "FFmpeg" else "Android platform"

        val mediaItems = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val currentIndex = player.currentMediaItemIndex
        val resumePosition = player.currentPosition.coerceAtLeast(0L)

        /*
         * Never read the play/pause state from the failing player alone.
         *
         * A decoding error is reported after CrossfadePlayerManager has aborted its fade,
         * and by that point the active player may be the prerolled incoming slot, whose
         * playWhenReady is false because it was never started. Trusting that value rebuilds
         * the engine into a paused state, which is exactly the "the current song stops and
         * the one I tapped never starts" report. The manager's last reported state survives
         * the abort and reflects what the user actually asked for.
         */
        val wasPlayWhenReady = player.playWhenReady || MediaPlaybackManager.isPlaybackActive()

        // Temporarily switch renderer mode without touching user preferences.
        renderersFactory?.setExtensionRendererMode(fallbackExtensionMode)

        playerManager.release()

        buildPlayerWithExtensionMode(fallbackExtensionMode)

        // Re-attach the session before touching the new player: between release() and this
        // line the session still references the player that was just torn down, and any
        // command arriving in that window (notification, widget, MediaController) is lost.
        val rebuiltPlayer = playerManager.getSessionPlayer() ?: run {
            Log.w(TAG, "Decoder fallback ($fallbackName): rebuilt player unavailable, aborting.")
            return
        }
        mediaSession?.player = rebuiltPlayer

        if (mediaItems.isEmpty()) {
            Log.w(TAG, "Decoder fallback ($fallbackName): no media items to restore.")
            return
        }

        // Keep the position the user was at. The buffer belonged to the discarded player,
        // but the file itself is decoded from scratch by the fallback decoder, so seeking is
        // safe and avoids the jump back to 0:00 that made the fallback look like a restart.
        player.setMediaItems(mediaItems, currentIndex, resumePosition)
        player.playWhenReady = wasPlayWhenReady
        player.prepare()

        Log.i(
                TAG, "Decoder fallback: re-trying '${failedItem.mediaId}' at ${resumePosition}ms " +
                "with $fallbackName (playWhenReady=$wasPlayWhenReady)."
        )
    }

    /**
     * Restores the engine to [decoderMode] without writing to shared preferences.
     * Called after a failed FFmpeg fallback so the user sees no change in settings.
     */
    private fun restoreDecoderMode(decoderMode: Int) {
        val extensionMode = DecoderPolicy.extensionMode(decoderMode)

        val mediaItems = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
        val currentIndex = player.currentMediaItemIndex
        val currentPos = player.currentPosition
        val playWhenReady = player.playWhenReady || MediaPlaybackManager.isPlaybackActive()

        playerManager.release()

        buildPlayerWithExtensionMode(extensionMode)

        if (mediaItems.isNotEmpty()) {
            player.setMediaItems(mediaItems, currentIndex, currentPos)
            player.playWhenReady = playWhenReady
            player.prepare()
        }

        mediaSession?.player = playerManager.getSessionPlayer()!!
        Log.d(TAG, "Decoder restored to mode $decoderMode (extensionMode=$extensionMode) without preference change.")
    }

    /**
     * Skips to the next track if available; otherwise restarts the current item.
     * Shared helper used by the fallback logic.
     */
    private fun skipOrRestartTrack() {
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            Log.i(TAG, "Skipped to next track after decoder failure.")
        } else {
            player.seekToDefaultPosition()
            Log.i(TAG, "Restarted current track (no next track available).")
        }
        player.prepare()
        player.playWhenReady = true
    }

    /**
     * Variant of [buildPlayer] that uses a specific [extensionMode] directly, bypassing the
     * shared-preference read. Used for transient fallback / restore operations.
     */
    private fun buildPlayerWithExtensionMode(extensionMode: Int) {
        updateSystemEffects()
        val hiresEnabled = AudioPreferences.isHiresOutputEnabled()
        val loadControl = run {
            val d = BufferPolicy.durations(AudioPreferences.getDecodeBufferSeconds(), hiresEnabled)
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(d[0], d[1], d[2], d[3])
                .setPrioritizeTimeOverSizeThresholds(!hiresEnabled)
                .build()
        }

        // The AudioTrack gets float and no processors: MadMaxAudioSink runs the whole post-mix
        // chain (DVC, DSP, effects, speed) itself, the same as on every other output.
        val defaultAudioSink = DefaultAudioSink.Builder(this)
            .setEnableFloatOutput(true)
            .setAudioProcessors(emptyArray())
            .build()
        // One fixed session for the real AudioTrack, so system effects can find MadMax's audio.
        defaultAudioSink.setAudioSessionId(effectsSessionId)

        val sharedMixer = SharedAudioMixer(MadMaxAudioSink(
                defaultSinkProvider = { defaultAudioSink },
                context = this,
                nativeDsp = audioProcessorManager.nativeDspProcessor,
                visualizer = audioProcessorManager.visualizerProcessor,
                compressor = audioProcessorManager.nightModeProcessor,
                karaoke = audioProcessorManager.karaokeProcessor
        ), outputPolicy = createOutputPolicy())

        playerManager = CrossfadePlayerManager(this, sharedMixer, audioProcessorManager, extensionMode, loadControl)
        applyCrossfadeDuration()
        playerManager.eventListener = playerListener
        playerManager.analyticsListener = analyticsListener
        playerManager.onActivePlayerChanged = { newPlayer ->
            mediaSession?.player = newPlayer
        }
        playerManager.replayGainResolver = ::resolveTrackGain

        setSilenceState()
        configureGaplessPlayback()
        applyRepeatMode(PlayerPreferences.getRepeatMode())
        applyPlaybackParameters(
                EqualizerPreferences.getPlaybackSpeed(),
                EqualizerPreferences.getPitch()
        )
    }

    /**
     * Delegates balance panning to [audioProcessorManager].
     *
     * @param pan Stereo pan value in the range [-1.0, 1.0].
     */
    private fun applyBalanceToProcessor(pan: Float) {
        audioProcessorManager.applyBalance(pan)
    }

    /**
     * Delegates stereo width to [audioProcessorManager].
     *
     * @param width Stereo width in the range [0.0, 2.0]. 1.0 = natural stereo (no change).
     */
    private fun applyStereoWidthToProcessor(width: Float) {
        audioProcessorManager.applyStereoWidth(width)
    }

    /**
     * Delegates tape saturation drive to [audioProcessorManager].
     *
     * @param drive Saturation drive in [0.0, 4.0]. 0.0 = off (clean bypass).
     */
    private fun applyTapeSaturationDriveToProcessor(drive: Float) {
        audioProcessorManager.applyTapeSaturationDrive(drive)
    }

    /**
     * Delegates karaoke mode toggle to [audioProcessorManager].
     *
     * @param enabled True to activate center-channel removal, false to bypass.
     */
    private fun applyKaraokeModeToProcessor(enabled: Boolean) {
        audioProcessorManager.applyKaraokeMode(enabled)
    }

    /**
     * Delegates night mode toggle to [audioProcessorManager].
     *
     * @param enabled True to activate the dynamic compressor, false to bypass.
     */
    private fun applyNightModeToProcessor(enabled: Boolean) {
        audioProcessorManager.applyNightMode(enabled)
    }

    /**
     * The ReplayGain in dB for [audio] under the current settings: the tag chosen by [mode]
     * (falling back to the other one), plus the RG preamp, or the untagged default when no tag
     * can be parsed, then limited by peak protection. See [ReplayGainCalculator].
     */
    private fun computeReplayGain(audio: Audio?, mode: String): ReplayGainCalculator.Result {
        val tags = if (audio == null) {
            ReplayGainCalculator.Tags()
        } else {
            ReplayGainCalculator.Tags(
                    trackGain = audio.replayGainTrackGain,
                    trackPeak = audio.replayGainTrackPeak,
                    albumGain = audio.replayGainAlbumGain,
                    albumPeak = audio.replayGainAlbumPeak)
        }
        val settings = ReplayGainCalculator.Settings(
                mode = ReplayGainCalculator.modeOf(mode),
                preampDb = EqualizerPreferences.getReplayGainPreamp(),
                untaggedDb = EqualizerPreferences.getReplayGainUntagged(),
                peakProtection = EqualizerPreferences.isReplayGainPeakProtectionEnabled())
        val result = ReplayGainCalculator.compute(tags, settings)
        if (result.peakLimited) Log.d(TAG, "Auto-RG limited by peak protection to ${result.gainDb}dB")
        return result
    }

    /** What the mixer applies for [result]: its gain, and the clip guard when a boost has no peak tag to cap it. */
    private fun trackGainOf(result: ReplayGainCalculator.Result): TrackGain = TrackGain(
            linear = replayGainDbToLinear(result.gainDb),
            clipGuard = result.gainDb > 0f && !result.peakKnown &&
                    EqualizerPreferences.isReplayGainPeakProtectionEnabled())

    /**
     * ReplayGain for [item], called on the main thread by the player manager. Unity when auto-RG
     * is off or the item isn't in the library. Null when the gain isn't known yet: the tag is then
     * looked up in the background and the manager re-applies the gains once it is cached; until
     * then the track's first sample waits (see [VirtualAudioSink.MAX_GAIN_WAIT_MS]).
     */
    private fun resolveTrackGain(item: MediaItem): TrackGain? {
        val mediaId = item.mediaId
        if (!EqualizerPreferences.isAutoReplayGainEnabled()) return TrackGain.UNITY

        replayGainCache[mediaId]?.let { return trackGainOf(it) }

        val audioId = mediaId.toLongOrNull() ?: return TrackGain.UNITY
        if (!replayGainLookups.add(mediaId)) return null

        val generation = replayGainGeneration
        val mode = EqualizerPreferences.getReplayGainMode()
        serviceScope.launch(Dispatchers.IO) {
            try {
                val audio = audioRepository.getAudioById(audioId)
                val result = computeReplayGain(audio, mode)
                if (generation != replayGainGeneration) return@launch
                if (replayGainCache.size >= REPLAY_GAIN_CACHE_LIMIT) replayGainCache.clear()
                replayGainCache[mediaId] = result
                if (result.gainDb != 0f) Log.d(TAG, "Auto-RG resolved: ${result.gainDb}dB for track: ${audio?.title}")
                mainHandler.post {
                    if (generation == replayGainGeneration && ::playerManager.isInitialized) {
                        playerManager.refreshReplayGain()
                    }
                }
            } catch (e: Exception) {
                // A failed lookup plays at unity rather than leaving the track waiting.
                Log.w(TAG, "ReplayGain lookup failed for $mediaId", e)
                if (generation == replayGainGeneration) {
                    replayGainCache[mediaId] = ReplayGainCalculator.Result(0f, "untagged", false)
                    mainHandler.post {
                        if (generation == replayGainGeneration && ::playerManager.isInitialized) {
                            playerManager.refreshReplayGain()
                        }
                    }
                }
            } finally {
                replayGainLookups.remove(mediaId)
            }
        }
        return null
    }

    private fun replayGainDbToLinear(db: Float): Float = 10f.pow(db.coerceIn(-30f, 30f) / 20f)

    /** Drops cached gains and re-applies ReplayGain to what is playing, after a mode change. */
    private fun onReplayGainPreferenceChanged() {
        replayGainGeneration++
        replayGainCache.clear()
        replayGainLookups.clear()
        if (::playerManager.isInitialized) playerManager.refreshReplayGain()
    }

    /** Applies a new pan value immediately to the processor and persists it. */
    fun setBalance(pan: Float) {
        EqualizerPreferences.setBalance(pan)
        audioProcessorManager.applyBalance(pan)
    }

    /**
     * Applies playback speed and pitch to the ExoPlayer instance.
     *
     * Speed is a direct multiplier in [0.5 .. 2.0] (1.0 = normal). Pitch is supplied
     * as a semitone offset in [-12 .. +12] and is converted here using the standard
     * equal-temperament formula (multiplier = 2^(n/12)) before being handed off to
     * ExoPlayer, keeping the math in one place and the stored preferences human-readable.
     *
     * @param speed          Playback speed multiplier in [0.5 .. 3.0] ([SpeedScale]). 1.0 = normal.
     * @param pitchSemitones Pitch offset in semitones. 0 = concert pitch, ±12 = ±1 octave.
     */
    private fun applyPlaybackParameters(speed: Float, pitchSemitones: Float) {
        val pitchMultiplier = 2f.pow(pitchSemitones / 12f).coerceIn(0.5f, 2.0f)
        player.playbackParameters = PlaybackParameters(speed, pitchMultiplier)
    }

    private val playerListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            super.onAudioSessionIdChanged(audioSessionId)
            Log.d(TAG, "Audio session ID changed: $audioSessionId")
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            scrobbleBroadcaster.update(MediaPlaybackManager.getCurrentSong(), isPlaying)
            val format = player.audioFormat
            if (format != null && format.pcmEncoding != C.ENCODING_INVALID) {
                val encodingName = when (format.pcmEncoding) {
                    C.ENCODING_PCM_16BIT -> "16-bit"
                    C.ENCODING_PCM_FLOAT -> "32-bit Float"
                    C.ENCODING_PCM_24BIT -> "24-bit"
                    C.ENCODING_PCM_32BIT -> "32-bit"
                    else -> "Other (${format.pcmEncoding})"
                }
                Log.i(TAG, "Audio Engine: ${format.sampleRate}Hz | Output: $encodingName")
                Log.i(TAG, "Song Info: Channels: ${format.channelCount}, Encoding: ${format.pcmEncoding}, Sample Rate: ${format.sampleRate}")
            }

            if (isPlaying) {
                MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_PLAYING)
                startPeriodicStateSaving()
                startSnapshotPulse() // internally calls buildAndPushSnapshot() immediately, no need to call it again here
                broadcastWidgetUpdate()
            } else if (player.playbackState == Player.STATE_READY) {
                MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_PAUSED)
                stopPeriodicStateSaving()
                stopSnapshotPulse()
                savePlaybackStateToDatabase() // Save immediately when paused
                broadcastWidgetUpdate()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Remembers whether the last pause came from the output disappearing (headphones
            // unplugged, Bluetooth gone), so reconnecting can resume only that kind of pause.
            pausedByOutputLoss = !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY

            if (!playWhenReady) {
                // Silence the active native route (AAudio/Oboe) right now, on this thread,
                // instead of waiting for the internal playback thread to get around to its
                // own queued pause(). That thread may still be working through a backlog of
                // already-decoded buffers, which is what used to make pause() take seconds
                // to actually go quiet. See MadMaxAudioSink.requestImmediatePause for why
                // this is safe to call from here.
                MadMaxAudioSink.requestImmediatePause()
            }

            if (playWhenReady) {
                // If there's a song that was waiting for playback to start, record its play now.
                // This covers the case where a new queue is created and play() is called after
                // the item transition callback already fired (with playWhenReady still false).
                val deferredMediaId = pendingPlayRecordMediaId
                if (deferredMediaId != null) {
                    pendingPlayRecordMediaId = null
                    recordPlayWhenCounted(deferredMediaId, "Deferred play recorded")
                }
            }

            if (AudioPreferences.isGaplessPlaybackEnabled().not()) {
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    // The track ended and the player paused itself automatically.
                    // Now we introduce our artificial gap.
                    serviceScope.launch(Dispatchers.Main) {
                        delay(GAP_DURATION_MS.milliseconds) // time of silence
                        player.play() // Move on to the next track
                    }
                }
            } else {
                // If gapless is enabled, we don't need to do anything special here.
                // The player will handle seamless transitions automatically.
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_BUFFERING)
                Player.STATE_READY -> {
                    // Emit the dedicated ready event first so observers (e.g. waveform loading)
                    // can react the moment the decoder is ready, regardless of whether the player
                    // will immediately start playing or remain paused.
                    MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_READY)
                    if (player.playWhenReady) MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_PLAYING)
                    else MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_PAUSED)
                    // STATE_READY is the only moment when player.duration is guaranteed to be
                    // valid for the current track. We cache it here so that when the user skips
                    // the song, onPositionDiscontinuity can grab the outgoing track's duration
                    // from this field instead of asking player.duration (which by then already
                    // reflects the incoming track and is often C.TIME_UNSET while buffering).
                    if (player.duration > 0) {
                        currentItemDurationMs = player.duration
                    }
                    buildAndPushSnapshot()
                }
                Player.STATE_ENDED -> {
                    // Only treat as a true "ended" event in REPEAT_OFF mode.
                    // For REPEAT_ONE / REPEAT_QUEUE, ExoPlayer loops automatically and
                    // STATE_ENDED is never actually reached.
                    if (PlayerPreferences.getRepeatMode() == MediaConstants.REPEAT_OFF) {
                        MediaPlaybackManager.handleQueueEnded()
                    }
                    stopPeriodicStateSaving()
                    stopSnapshotPulse()
                    savePlaybackStateToDatabase()
                }
                Player.STATE_IDLE -> {
                    MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_STOPPED)
                    stopPeriodicStateSaving()
                    stopSnapshotPulse()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // A file that cannot be read yet (card still mounting): Wait For Storage retries it.
            if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
                    || error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
                    || error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED) {
                systemEventReceiver.waitingForStorage = playerManager.activePlayer?.playWhenReady == true
            }
            // If the file is really gone, the next scan removes the song.
            if (error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE) {
                LibraryChangeWatcher.onPlaybackReadError(applicationContext,
                        playerManager.activePlayer?.currentMediaItem?.localConfiguration?.uri)
            }
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
                PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> {
                    Log.e(TAG, "Decoding error for current track: ${error.message} (code: ${error.errorCode})")

                    val failedItem = player.currentMediaItem

                    if (decoderFallbackActive) {
                        // Fallback decoder also failed – give up, restore original decoder and skip.
                        Log.w(TAG, "Fallback decoder also failed for '${failedItem?.mediaId}', skipping track and restoring decoder.")
                        decoderFallbackActive = false
                        ffmpegFallbackActive = false
                        ffmpegFallbackItem = null
                        // Notify user that the track could not be played by any available decoder.
                        playbackErrorNotifier.notifyPlaybackError(
                                failedItem?.mediaId,
                                error
                        )
                        // Restore user's original decoder choice silently (no pref write – just engine mode).
                        restoreDecoderMode(preFallbackDecoder)
                        skipOrRestartTrack()
                    } else if (AudioPreferences.isFallbackToSoftwareDecoderEnabled()) {
                        // Primary decoder failed and fallback is enabled – try the alternate decoder silently.
                        val currentDecoder = AudioPreferences.getAudioDecoder()
                        val fallbackDecoder = DecoderPolicy.fallbackDecoder(currentDecoder)
                        Log.i(TAG, "Primary decoder ($currentDecoder) failed; silently retrying '${failedItem?.mediaId}' with fallback decoder ($fallbackDecoder).")
                        preFallbackDecoder = currentDecoder
                        decoderFallbackActive = true
                        ffmpegFallbackActive = (fallbackDecoder == AudioPreferences.FFMPEG)
                        ffmpegFallbackItem = failedItem
                        retryWithDecoderFallback(failedItem, fallbackDecoder)
                    } else {
                        // Fallback disabled – just skip.
                        Log.w(TAG, "Skipping track (decoder fallback disabled).")
                        decoderFallbackActive = false
                        ffmpegFallbackActive = false
                        ffmpegFallbackItem = null
                        // Notify user why the track was skipped.
                        playbackErrorNotifier.notifyPlaybackError(
                                failedItem?.mediaId,
                                error
                        )
                        skipOrRestartTrack()
                    }
                }
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> {
                    Log.e(TAG, "File not found: ${error.message} (code: ${error.errorCode})")
                    playbackErrorNotifier.notifyPlaybackError(
                            player.currentMediaItem?.mediaId,
                            error
                    )
                    skipOrRestartTrack()
                }
                else -> {
                    Log.e(TAG, "Playback error: ${error.message} (code: ${error.errorCode})")
                    Log.e(TAG, "Player error: ${error.errorCodeName}", error)
                    playbackErrorNotifier.notifyPlaybackError(
                            player.currentMediaItem?.mediaId,
                            error
                    )
                    MediaPlaybackManager.notifyPlaybackState(MediaConstants.PLAYBACK_ERROR)
                    stopPeriodicStateSaving()
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            playerManager.activePlayer?.let { scrobbleBroadcaster.update(MediaPlaybackManager.getCurrentSong(), it.isPlaying) }
            // If a track transition happened naturally (not via fallback retry), clear any stale fallback state.
            if (decoderFallbackActive && mediaItem != ffmpegFallbackItem) {
                Log.d(TAG, "Track transitioned away from fallback item; restoring original decoder and clearing fallback state.")
                decoderFallbackActive = false
                ffmpegFallbackActive = false
                ffmpegFallbackItem = null
                restoreDecoderMode(preFallbackDecoder)
            }

            // Only bother recording anything if the player was actually running before the
            // transition — there's no point counting stats for songs the user skipped while
            // the player was sitting paused in the background.
            val prevMediaId = previousItemMediaId
            if (wasPlayingBeforeTransition && prevMediaId != null) {
                // A skip is when the user actively moves FORWARD away from a song before hearing
                // at least 30% of it. Two things can trigger this in a forward direction:
                //   1. The user taps next / seeks to a later track (REASON_SEEK, going forward).
                //   2. The user swipes the current song out of the queue (REASON_PLAYLIST_CHANGED).
                // A natural song ending (REASON_AUTO) is never a skip — the song finished!
                // Going backward is also never a skip — that's a replay, handled separately below.
                val isForwardNavigation = MediaPlaybackManager.lastNavigationDirection
                val isManuallySwitched = reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                        || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                if (isManuallySwitched
                        && isForwardNavigation
                        && previousItemDurationMs > 0
                        && previousItemEndPositionMs < previousItemDurationMs * SKIP_THRESHOLD) {
                    serviceScope.launch(Dispatchers.IO) {
                        val audioId = prevMediaId.toLongOrNull() ?: return@launch
                        val audio = audioRepository.getAudioById(audioId) ?: return@launch
                        songStatRepository.recordSkip(audio.hash)
                        Log.d(TAG, "Skip recorded for: ${audio.title} (pos=${previousItemEndPositionMs}ms / dur=${previousItemDurationMs}ms, reason=$reason)")
                    }
                }
            }

            // Record a play event for the newly active song, but only when the player is
            // actually going to play it — skip this if the queue is being browsed while paused.
            // Also check whether this was a backward navigation and count it as a replay if so.
            mediaItem?.let { item ->
                previousItemMediaId = item.mediaId
                // A long track that was left part-way continues there (not when it repeats itself).
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    trackResumeController.scheduleResume(item.mediaId)
                }
                // While a queue replacement is in flight, ExoPlayer fires intermediate transitions
                // (e.g. the first item of the new list lands before seekTo moves to the real target).
                // We must not record those as plays — instead park the ID so it can be flushed once
                // the replacement is complete and the intended song actually starts playing.
                val replacingQueue = MediaPlaybackManager.isQueueBeingReplaced
                if (player.playWhenReady && !replacingQueue) {
                    pendingPlayRecordMediaId = null
                    val audioId = item.mediaId.toLongOrNull() ?: return@let
                    val isBackwardNavigation = !MediaPlaybackManager.lastNavigationDirection
                    recordPlayWhenCounted(item.mediaId, "Play recorded")
                    // When the user goes back to a song on purpose, that counts as a replay —
                    // it's their way of saying "that one was worth hearing again!" This is about
                    // the navigation itself, so it is recorded at once, not at the play threshold.
                    if (isBackwardNavigation && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK) {
                        serviceScope.launch(Dispatchers.IO) {
                            val audio = audioRepository.getAudioById(audioId) ?: return@launch
                            songStatRepository.recordReplay(audio.hash)
                            Log.d(TAG, "Replay recorded for: ${audio.title}")
                        }
                    }
                } else {
                    // Either the player isn't set to play yet, or the queue is still being
                    // replaced — park the ID and wait for playback to actually begin.
                    pendingPlayRecordMediaId = item.mediaId
                    Log.d(TAG, "Deferring play stat for: ${item.mediaId} (playWhenReady=${player.playWhenReady}, replacingQueue=$replacingQueue)")
                }
            } ?: run {
                previousItemMediaId = null
                pendingPlayRecordMediaId = null
            }

            MediaPlaybackManager.notifyCurrentPosition(player.currentMediaItemIndex)

            // After notifyCurrentPosition runs, the queue-replacement guard may have just been
            // lifted (it clears itself once ExoPlayer confirms the intended seek position).
            // If the player is already set to play, and we still have a parked ID, this is our
            // window to flush it — onPlayWhenReadyChanged won't fire because playWhenReady
            // never went false during an already-playing queue swap.
            val deferredId = pendingPlayRecordMediaId
            if (deferredId != null && player.playWhenReady && !MediaPlaybackManager.isQueueBeingReplaced) {
                pendingPlayRecordMediaId = null
                recordPlayWhenCounted(deferredId, "Deferred play flushed (post-replace)")
            }

            savePlaybackStateToDatabase() // Save when track changes
            buildAndPushSnapshot()
            broadcastWidgetUpdate()

            // ReplayGain is applied per source inside the mixer (see CrossfadePlayerManager), so the
            // post-mix DSP stays at unity and an outgoing track keeps its own gain while fading.

            // Refresh the notification custom layout so the favorite button reflects
            // the new song's favorite state straight away, without any extra user interaction.
            refreshNotificationButtons()
            applyPerTrackEqIfAssigned(mediaItem?.mediaId)
        }

        private var savedEqBeforeTrackOverride: EqualizerManager.EqSnapshot? = null
        private var lastAppliedTrackEqPresetId: Long = -1L
        private var pendingTrackEqMediaId: String? = null

        private fun applyPerTrackEqIfAssigned(mediaId: String?) {
            pendingTrackEqMediaId = mediaId
            val bindings = EqualizerPreferences.getAllTrackEqBindings()
            if (bindings.isEmpty() && savedEqBeforeTrackOverride == null) return
            val audioId = mediaId?.toLongOrNull()
            if (audioId == null) {
                restoreTrackEqIfNeeded()
                return
            }
            serviceScope.launch(Dispatchers.IO) {
                val audio = audioRepository.getAudioById(audioId)
                val targetPresetId = audio?.hash?.toString()?.let { bindings[it] } ?: -1L
                if (targetPresetId <= 0L) {
                    withContext(Dispatchers.Main) {
                        if (pendingTrackEqMediaId == mediaId) restoreTrackEqIfNeeded()
                    }
                    return@launch
                }
                val db = com.madmax.player.repository.database.instances.EqualizerDatabase.getInstance(this@MadMaxPlayerService)
                val preset = db.equalizerPresetDao().getPresetById(targetPresetId)
                withContext(Dispatchers.Main) {
                    if (pendingTrackEqMediaId != mediaId) return@withContext
                    if (preset == null) {
                        restoreTrackEqIfNeeded()
                        return@withContext
                    }
                    if (preset.id == lastAppliedTrackEqPresetId) return@withContext
                    if (savedEqBeforeTrackOverride == null) {
                        savedEqBeforeTrackOverride = EqualizerManager.captureSnapshot()
                    }
                    lastAppliedTrackEqPresetId = preset.id
                    if (preset.isPEQ()) {
                        EqualizerManager.applyTransientPeq(preset.getPeqBands(), preset.preampDb)
                    } else {
                        EqualizerManager.applyTransientGraphic(preset.getBandGains(), preset.preampDb)
                    }
                }
            }
        }

        private fun restoreTrackEqIfNeeded() {
            val saved = savedEqBeforeTrackOverride ?: return
            savedEqBeforeTrackOverride = null
            lastAppliedTrackEqPresetId = -1L
            EqualizerManager.restoreSnapshot(saved)
        }

        override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
        ) {
            super.onPositionDiscontinuity(oldPosition, newPosition, reason)
            // We want to capture the outgoing song's position and duration before ExoPlayer
            // hands control to the next item. This fires BEFORE onMediaItemTransition, so
            // player.duration still reflects the old track — perfect timing for us.
            //
            // We also handle DISCONTINUITY_REASON_REMOVE here because when the currently
            // playing song is swiped away from the queue, the new current item can land at
            // the same index slot (e.g., song 0 removed → song 1 becomes the new index 0),
            // so checking mediaItemIndex alone would miss that removal entirely.
            val isItemRemoved = reason == Player.DISCONTINUITY_REASON_REMOVE
            val isItemSwitch = oldPosition.mediaItemIndex != newPosition.mediaItemIndex

            if (reason == Player.DISCONTINUITY_REASON_SEEK && !isItemSwitch) {
                debouncedSavePlaybackState()
            }

            if (isItemRemoved || isItemSwitch) {
                trackResumeController.remember(oldPosition.mediaItem?.mediaId, oldPosition.positionMs)
                previousItemEndPositionMs = oldPosition.positionMs
                // Use our cached duration rather than player.duration — by this point
                // ExoPlayer has already pointed its internal state at the next item, so
                // player.duration would give us the INCOMING song's length (or C.TIME_UNSET
                // if it is still buffering), not the outgoing song we actually want to measure.
                previousItemDurationMs = currentItemDurationMs
                // Snapshot the playing intent NOW — by the time onMediaItemTransition fires the
                // player is often already buffering the next track, which makes isPlaying return
                // false even though the user is absolutely in "play" mode. Using playWhenReady
                // instead captures what the user actually wants, not a fleeting buffer state.
                wasPlayingBeforeTransition = player.playWhenReady || MediaPlaybackManager.isPlaybackActive()
                // Reset the cached duration so it does not bleed into the next track's skip
                // check in the unlikely event that STATE_READY is delayed for the new item.
                currentItemDurationMs = 0L
            }
        }
    }

    /**
     * Captures decoder initialization and compressed-source format changes so the
     * [AudioPipelineSnapshot] always reflects the active decoder name and track format.
     *
     * Both callbacks fire on the main thread, so accessing [player] and calling
     * [buildAndPushSnapshot] is safe without any additional dispatching.
     */
    private val analyticsListener = object : AnalyticsListener {

        override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long
        ) {
            currentDecoderName = decoderName
            Log.d(TAG, "Audio decoder initialized: $decoderName")
            buildAndPushSnapshot()
        }

        override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: DecoderReuseEvaluation?
        ) {
            currentAudioInputFormat = format

            if (format.sampleMimeType == MimeTypes.AUDIO_RAW) {
                currentDecoderName = "PCM Bypass (Direct)"
            } else if (currentDecoderName == "PCM Bypass (Direct)") {
                currentDecoderName = "Unknown"
            }

            Log.d(TAG, "Audio input format changed: ${format.sampleMimeType} @ ${format.sampleRate}Hz")
            buildAndPushSnapshot()
        }
    }

    /**
     * Listens for audio output device additions and removals (e.g., plugging in wired
     * headphones or connecting a Bluetooth device). On each change the active output device
     * is re-detected and a fresh snapshot is pushed.
     */
    private val audioDeviceCallback = object : AudioDeviceCallback() {

        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            if (addedDevices.any { it.isSink && (it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                                || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER) }) {
                bluetoothConnectedAtMs = SystemClock.elapsedRealtime()
            }
            currentOutputDevice = detectActiveOutputDevice()
            OutputProfileManager.onOutputDeviceChanged(currentOutputDevice)
            PlaybackVolumeManager.onOutputDeviceChanged(currentOutputDevice)
            AudioAutoConfigurator.onOutputChanged(this@MadMaxPlayerService)
            Log.d(TAG, "Audio device added: ${addedDevices.firstOrNull()?.productName}")
            applyConnectionRules(addedDevices)
            buildAndPushSnapshot()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            currentOutputDevice = detectActiveOutputDevice()
            OutputProfileManager.onOutputDeviceChanged(currentOutputDevice)
            PlaybackVolumeManager.onOutputDeviceChanged(currentOutputDevice)
            AudioAutoConfigurator.onOutputChanged(this@MadMaxPlayerService)
            Log.d(TAG, "Audio device removed: ${removedDevices.firstOrNull()?.productName}")
            buildAndPushSnapshot()
        }
    }

    /** Set when playback was paused because the output went away (ExoPlayer's "becoming noisy"). */
    private var pausedByOutputLoss = false

    /**
     * Connection behaviour for newly added outputs:
     * - a USB DAC pauses playback ([PlaybackPreferences.isPauseOnUsbConnectionEnabled]), so the
     *   DAC's start-up does not meet full-volume audio;
     * - wired headphones or Bluetooth resume playback, but only when the pause was caused by the
     *   output disappearing ([PlaybackPreferences.isResumeOnHeadsetEnabled],
     *   [PlaybackPreferences.isResumeOnBluetoothEnabled]).
     */
    private fun applyConnectionRules(added: Array<AudioDeviceInfo>) {
        val outputs = added.filter { it.isSink }
        if (outputs.isEmpty()) return

        val usb = outputs.any {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (usb && PlaybackPreferences.isPauseOnUsbConnectionEnabled() && player.playWhenReady) {
            Log.i(TAG, "USB DAC connected: pausing (Pause On USB DAC Connection)")
            player.pause()
            return
        }

        if (!pausedByOutputLoss || player.playWhenReady) return
        val wired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }
        val bluetooth = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if ((wired && PlaybackPreferences.isResumeOnHeadsetEnabled()) ||
                (bluetooth && PlaybackPreferences.isResumeOnBluetoothEnabled())) {
            Log.i(TAG, "Output reconnected after a disconnect pause: resuming")
            pausedByOutputLoss = false
            player.play()
        }
    }

    /**
     * Tracks USB DAC connect/disconnect events so the pipeline snapshot is refreshed
     * any time the direct USB output path is activated or deactivated.
     *
     * When the DAC attaches, the snapshot will reflect the new direct USB output. When it
     * detaches, the snapshot reverts to showing whichever path (AAudio or AudioTrack) takes
     * over. The actual audio rerouting is handled inside [MadMaxAudioSink], not here.
     */
    private val usbDacManagerListener = object : UsbDacManager.Listener {
        override fun onUsbDacAttached(sampleRate: Int, channelCount: Int) {
            currentOutputDevice = detectActiveOutputDevice()
            OutputProfileManager.onOutputDeviceChanged(currentOutputDevice)
            AudioAutoConfigurator.onOutputChanged(this@MadMaxPlayerService)
            Log.i(TAG, "USB DAC stream active — rebuilding pipeline snapshot " +
                    "(DAC negotiated at $sampleRate Hz / $channelCount ch)")
            buildAndPushSnapshot()
        }

        override fun onUsbDacDetached() {
            currentOutputDevice = detectActiveOutputDevice()
            OutputProfileManager.onOutputDeviceChanged(currentOutputDevice)
            Log.i(TAG, "USB DAC stream stopped — reverting pipeline snapshot")
            buildAndPushSnapshot()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    /**
     * The AudioTrack output's audio session. Generated once so Android's system effects
     * (MusicFX, Dolby…) can attach to it; the players themselves write to a virtual sink,
     * so their own session ids are not the one Android hears.
     */
    private val effectsSessionId: Int by lazy {
        (getSystemService(Context.AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
            .also { SystemEffectsBridge.sessionId = it }
    }

    private val effectsAnnouncer by lazy {
        SessionAnnouncer { open, id -> SystemEffectsBridge.announce(this, open, id) }
    }

    private fun updateSystemEffects() {
        effectsAnnouncer.update(AudioPreferences.isSystemEffectsAllowed(), effectsSessionId)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key == AudioPreferences.ALLOW_SYSTEM_EFFECTS) updateSystemEffects()
        // DVC, fades and ducking; and the switch between Media3's and the app's own focus handling.
        PlaybackVolumeManager.onPreferenceChanged(key)
        if (PlaybackPreferences.isAudioFocusKey(key) && this::playerManager.isInitialized) {
            playerManager.onAudioFocusPrefsChanged()
        }
        when (key) {
            EqualizerPreferences.AUTO_REPLAY_GAIN_ENABLED,
            EqualizerPreferences.REPLAY_GAIN_MODE,
            EqualizerPreferences.REPLAY_GAIN_PREAMP,
            EqualizerPreferences.REPLAY_GAIN_UNTAGGED,
            EqualizerPreferences.REPLAY_GAIN_PEAK_PROTECTION -> onReplayGainPreferenceChanged()
            AudioPreferences.AUDIO_DECODER -> {
                Log.d(TAG, "Audio decoder preference changed, switching decoder...")
                switchDecoder()
            }
            AudioPreferences.FFT_RESOLUTION -> {
                val newFftSize = AudioPreferences.getFftResolution()
                Log.d(TAG, "FFT resolution changed to: $newFftSize")
                audioProcessorManager.visualizerProcessor.updateFftResolution(newFftSize)
            }
            VisualizerPreferences.LATENCY_OFFSET_MS -> {
                Log.d(TAG, "Visualizer latency offset changed to: ${VisualizerPreferences.getLatencyOffsetMs()} ms")
                audioProcessorManager.applyVisualizerLatencyOffset()
            }
            AudioPreferences.HIRES_OUTPUT -> {
                val hiresEnabled = AudioPreferences.isHiresOutputEnabled()
                Log.d(TAG, "Hi-Res output preference changed to: $hiresEnabled")
                switchAudioMode()
            }
            AudioPreferences.GAPLESS_PLAYBACK -> {
                // Reconfigure gapless playback when preference changes
                configureGaplessPlayback()
                Log.d(TAG, "Gapless playback preference changed to: ${AudioPreferences.isGaplessPlaybackEnabled()}")
            }
            AudioPreferences.SKIP_SILENCE -> {
                setSilenceState()
                Log.d(TAG, "Skip silence preference changed to: ${AudioPreferences.isSkipSilenceEnabled()} (applies from the next track)")
            }
            OutputProfilePreferences.PER_OUTPUT_PROFILES,
            OutputProfilePreferences.PER_DEVICE_PROFILES -> {
                Log.d(TAG, "Per-output profiles changed to: ${OutputProfilePreferences.isPerOutputProfilesEnabled()}")
                OutputProfileManager.onFeatureToggled(currentOutputDevice ?: detectActiveOutputDevice())
            }
            AudioPreferences.USB_VOLUME_MODE -> {
                // Moves the volume between the DAC's own control and MadMax's samples.
                UsbDacDriver.getInstance(this).syncSystemVolumeToDac()
            }
            AudioPreferences.MONO_OUTPUT,
            AudioPreferences.CROSSFEED,
            AudioPreferences.OUTPUT_LIMITER,
            AudioPreferences.DSP_BYPASS,
            AudioPreferences.DSP_FLOAT64,
            AudioPreferences.DITHER,
            AudioPreferences.CHANNEL_SWAP,
            AudioPreferences.LIMITER_CEILING,
            AudioPreferences.LIMITER_RELEASE,
            AudioPreferences.DITHER_TYPE -> {
                Log.d(TAG, "Output stage preference changed: $key")
                audioProcessorManager.applyOutputStages()
            }
            AudioPreferences.IS_STEREO_DOWNMIX_FORCED -> {
                val enabled = AudioPreferences.isStereoDownmixForced()
                Log.d(TAG, "Stereo downmix preference changed to: $enabled — rebuilding audio pipeline...")
                // Rebuilding the player re-invokes buildAudioSink which re-reads the preference
                // and re-assembles the processor chain with or without the downmix processor.
                switchAudioMode()
            }
            AudioPreferences.OUTPUT_BUFFER,
            AudioPreferences.OUTPUT_PCM_FORMAT -> {
                // Only the AAudio/Oboe/OpenSL ES streams use these: elsewhere a rebuild would
                // just interrupt the music. The next sink built reads the new value anyway.
                if (audioProcessorManager.usesNativeStream()) {
                    switchAudioMode()
                } else {
                    Log.d(TAG, "$key changed; not used by the current output, no restart")
                }
            }
            AudioPreferences.OUTPUT_SINK -> {
                val sink = AudioPreferences.getOutputSink()
                Log.d(TAG, "Output sink preference changed to: $sink — rebuilding audio pipeline...")
                // Rebuilding the player creates a fresh MadMaxAudioSink, which will open the
                // correct stream immediately. Without this, the change only takes effect the
                // next time a song starts — the existing sink never learns about the preference flip.
                switchAudioMode()
            }
            AudioPreferences.CROSSFADE_DURATION,
            AudioPreferences.CROSSFADE_ENABLED -> {
                applyCrossfadeDuration()
                Log.d(TAG, "Crossfade duration changed to: ${playerManager.crossfadeDurationMs} ms")
            }
            PlayerPreferences.REPEAT_MODE -> {
                val repeatMode = PlayerPreferences.getRepeatMode()
                Log.d(TAG, "Repeat mode preference changed to: $repeatMode")
                applyRepeatMode(repeatMode)
            }
            ShufflePreferences.SHUFFLE -> {
                val shuffleEnabled = ShufflePreferences.isShuffleEnabled()
                Log.d(TAG, "Shuffle preference changed to: $shuffleEnabled")
                MediaPlaybackManager.setShuffleEnabled(shuffleEnabled)
                refreshNotificationButtons()
            }
            PlaybackPreferences.NOTIFICATION_BUTTON_LEFT,
            PlaybackPreferences.NOTIFICATION_BUTTON_RIGHT -> refreshNotificationButtons()
            ShufflePreferences.SHUFFLE_MODE -> {
                // Songs vs albums: rebuild the shuffled order right away if shuffle is on.
                if (ShufflePreferences.isShuffleEnabled()) {
                    MediaPlaybackManager.setShuffleEnabled(true)
                }
            }
            AppearancePreferences.THEME,
            AppearancePreferences.ACCENT_COLOR -> {
                // Theme or accent color changed — nudge the widget so it redraws
                // with the fresh colors without waiting for the next song event.
                broadcastWidgetUpdate()
            }
            EqualizerPreferences.BALANCE -> {
                val pan = EqualizerPreferences.getBalance()
                Log.d(TAG, "Balance preference changed to: $pan")
                applyBalanceToProcessor(pan)
            }
            EqualizerPreferences.STEREO_WIDTH -> {
                val width = EqualizerPreferences.getStereoWidth()
                Log.d(TAG, "Stereo width preference changed to: $width")
                applyStereoWidthToProcessor(width)
            }
            EqualizerPreferences.TAPE_SATURATION_DRIVE -> {
                val drive = EqualizerPreferences.getTapeSaturationDrive()
                Log.d(TAG, "Tape saturation drive preference changed to: $drive")
                applyTapeSaturationDriveToProcessor(drive)
            }
            EqualizerPreferences.KARAOKE_MODE_ENABLED -> {
                val enabled = EqualizerPreferences.isKaraokeModeEnabled()
                Log.d(TAG, "Karaoke mode preference changed to: $enabled")
                applyKaraokeModeToProcessor(enabled)
                // Karaoke counts for the limiter's auto mode.
                audioProcessorManager.applyOutputStages()
            }
            AudioPreferences.COMP_THRESHOLD,
            AudioPreferences.COMP_RATIO,
            AudioPreferences.COMP_ATTACK,
            AudioPreferences.COMP_RELEASE,
            AudioPreferences.COMP_MAKEUP -> audioProcessorManager.applyCompressorSettings()
            EqualizerPreferences.NIGHT_MODE_ENABLED -> {
                val enabled = EqualizerPreferences.isNightModeEnabled()
                Log.d(TAG, "Night mode preference changed to: $enabled")
                applyNightModeToProcessor(enabled)
                // Dither depends on night mode being off.
                audioProcessorManager.applyOutputStages()
            }
            EqualizerPreferences.EQ_ENABLED -> {
                val enabled = EqualizerPreferences.isEqEnabled()
                Log.d(TAG, "Equalizer enabled preference changed to: $enabled")
                EqualizerManager.setEnabled(enabled)
            }
            EqualizerPreferences.EQ_MODE -> {
                // When the user flips between graphic and parametric mode, reload the
                // appropriate EQ state so the transition is seamless with no dead silence.
                val mode = EqualizerPreferences.getEqMode()
                Log.d(TAG, "EQ mode changed to: $mode")
                if (EqualizerPreferences.isParametricEqMode()) {
                    EqualizerManager.applyPeqBandsFromPreference()
                } else {
                    audioProcessorManager.applyEqualizerState()
                }
            }
            EqualizerPreferences.PEQ_BANDS_RAW -> {
                Log.d(TAG, "Parametric EQ bands preference changed")
                EqualizerManager.applyPeqBandsFromPreference()
            }
            EqualizerPreferences.PREAMP_DB -> {
                Log.d(TAG, "EQ preamp preference changed")
                EqualizerManager.applyPreampFromPreference()
            }
            EqualizerPreferences.BASS_DB -> {
                val db = EqualizerPreferences.getBassDb()
                Log.d(TAG, "Bass gain preference changed to: ${db}dB")
                audioProcessorManager.applyBass(db)
            }
            EqualizerPreferences.TREBLE_DB -> {
                val db = EqualizerPreferences.getTrebleDb()
                Log.d(TAG, "Treble gain preference changed to: ${db}dB")
                audioProcessorManager.applyTreble(db)
            }
            EqualizerPreferences.BASS_FREQ_HZ,
            EqualizerPreferences.TREBLE_FREQ_HZ -> {
                audioProcessorManager.applyToneFrequencies(
                        EqualizerPreferences.getBassFreqHz(), EqualizerPreferences.getTrebleFreqHz())
            }
            EqualizerPreferences.BASS_Q_X100,
            EqualizerPreferences.TREBLE_Q_X100 -> {
                audioProcessorManager.applyToneQ(EqualizerPreferences.getBassQ(), EqualizerPreferences.getTrebleQ())
            }
            EqualizerPreferences.REVERB_MIX,
            EqualizerPreferences.REVERB_DECAY,
            EqualizerPreferences.REVERB_DAMP,
            EqualizerPreferences.REVERB_SIZE -> {
                val mix = ambienceMix()
                val decay = EqualizerPreferences.getReverbDecay()
                val damp = EqualizerPreferences.getReverbDamp()
                val size = EqualizerPreferences.getReverbSize()
                Log.d(TAG, "Reverb preference changed — mix=$mix, decay=$decay, damp=$damp, size=$size")
                audioProcessorManager.applyReverb(mix, decay, damp, size)
            }
            EqualizerPreferences.PITCH,
            EqualizerPreferences.PLAYBACK_SPEED -> {
                val pitch = EqualizerPreferences.getPitch()
                val speed = EqualizerPreferences.getPlaybackSpeed()
                Log.d(TAG, "Playback parameters changed — speed=${speed}x, pitch=${pitch}x")
                applyPlaybackParameters(speed, pitch)
            }
            else -> {
                // Handle each individual EQ band preference change
                if (key != null && key.startsWith(EqualizerPreferences.EQ_BAND_KEY_PREFIX)) {
                    val bandIndex = key.removePrefix(EqualizerPreferences.EQ_BAND_KEY_PREFIX).toIntOrNull()
                    if (bandIndex != null) {
                        Log.d(TAG, "EQ band $bandIndex preference changed")
                        EqualizerManager.applyBandFromPreference(bandIndex)
                    }
                }
            }
        }
        // Audio Info follows a setting at once, then again once the output has reopened with it.
        if (AudioSettingsReset.isAudioKey(key)) refreshAudioInfoAfterSettingChange()
    }

    private var settingRefreshJob: Job? = null

    private fun refreshAudioInfoAfterSettingChange() {
        if (!isPlayerInitialized) return
        buildAndPushSnapshot()
        settingRefreshJob?.cancel()
        settingRefreshJob = serviceScope.launch(Dispatchers.Main) {
            delay(SETTING_REOPEN_REFRESH_MS.milliseconds)
            buildAndPushSnapshot()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        savePlaybackStateToDatabase()
        if (!(player.playWhenReady || player.mediaItemCount == 0 || MediaPlaybackManager.isPlaybackActive())) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        LibraryChangeWatcher.detach(applicationContext)
        effectsAnnouncer.release()
        savePlaybackStateToDatabase()
        unregisterSharedPreferenceChangeListener()

        // Remove the service-level USB DAC listener first so it no longer receives
        // attach/detach events during the rest of teardown.
        UsbDacManager.removeListener(usbDacManagerListener)
        systemEventReceiver.unregister()
        PlaybackVolumeManager.detach()

        // Stop the periodic snapshot pulse before releasing resources.
        stopSnapshotPulse()

        // Unregister the audio-device-change callback so no stale reference is held after teardown.
        val audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        BluetoothCodecReader.stop()

        // Clear the snapshot so observers know the pipeline is no longer active.
        AudioPipelineManager.updateSnapshot(null)

        // Detach the equalizer processor reference before releasing the player so the
        // manager does not hold a stale reference after teardown.
        EqualizerManager.detachProcessor()
        EffectsManager.detach()

        // Clear the visualizer processor reference so no stale direct-output connection
        // remains after the service has been destroyed.
        VisualizerManager.processor = null

        // Release the player and media session first. ExoPlayer.release() blocks until its
        // internal playback thread finishes, which includes MadMaxAudioSink.release().
        // That call removes the sink's USB DAC listener from UsbDacManager on the correct
        // playback thread. Only after this is safe to call UsbDacDriver.detach(), because
        // notifyDetached() will find no sink listener left and won't try to release
        // DefaultAudioSink from the wrong thread (which is what was crashing before).
        mediaSession?.run {
            playerManager.release()
            release()
            mediaSession = null
        }

        // Now it is safe to tear down the USB driver. The sink listener is already gone,
        // so notifyDetached() won't cascade into DefaultAudioSink.release().
        UsbDacDriver.getInstance(applicationContext).detach()

        super.onDestroy()
    }

    private fun savePlaybackStateToDatabase() {
        serviceScope.launch(Dispatchers.Main.immediate) {
            val seek = player.currentPosition
            trackResumeController.remember(player.currentMediaItem?.mediaId, seek)

            PlaybackStateManager.saveCurrentPlaybackState(
                    applicationContext,
                    TAG,
                    seekOverride = seek
            )
        }
    }

    private fun debouncedSavePlaybackState() {
        seekStateSaveJob?.cancel()
        seekStateSaveJob = serviceScope.launch(Dispatchers.Main.immediate) {
            delay(1000.milliseconds) // Wait 1 second after last seek
            savePlaybackStateToDatabase()
        }
    }

    /**
     * Sends a broadcast to the home screen widget so it can redraw itself with the
     * latest song info and play/pause icon — no polling required.
     *
     * The broadcast is targeted at the app's package so it reaches all widgets
     * dynamically. The song metadata is attached as Intent extras; the
     * widget saves them to WidgetStatePreferences on receipt so the next cold draw
     * (days later) still shows the correct song title.
     *
     * Called from the player listener whenever the song or isPlaying state changes.
     */
    private fun broadcastWidgetUpdate() {
        val mediaItem = player.currentMediaItem ?: return
        val currentSong = MediaPlaybackManager.getCurrentSong()
        val title = currentSong?.getProperTitle()
        val artist = currentSong?.getProperArtists()
        val isPlaying = player.isPlaying
        val songId = mediaItem.mediaId.toLongOrNull() ?: -1L

        val intent = Intent("com.madmax.player.ACTION_WIDGET_UPDATE").apply {
            setPackage(applicationContext.packageName)
            putExtra("extra_title", title)
            putExtra("extra_artist", artist)
            putExtra("extra_is_playing", isPlaying)
            putExtra("extra_song_id", songId)
        }

        sendBroadcast(intent)
    }

    /**
     * Starts a coroutine that pushes a refreshed [AudioPipelineSnapshot] to
     * [AudioPipelineManager] every 3 seconds while playback is active.
     *
     * The coroutine runs on the main dispatcher so [player] state can be read safely.
     * If a pulse job is already active this is a no-op.
     */
    private fun startSnapshotPulse() {
        if (snapshotPulseJob?.isActive == true) return

        snapshotPulseJob = serviceScope.launch(Dispatchers.Main.immediate) {
            buildAndPushSnapshot() // fire once immediately so the UI never waits
            while (isActive) {
                delay(3_000L.milliseconds)
                buildAndPushSnapshot()
            }
        }

        Log.d(TAG, "Started snapshot pulse")
    }

    /**
     * Cancels the running snapshot pulse and any pending debounced push.
     */
    private fun stopSnapshotPulse() {
        snapshotPulseJob?.cancel()
        snapshotPulseJob = null
        snapshotDebounceJob?.cancel()
        snapshotDebounceJob = null
        Log.d(TAG, "Stopped snapshot pulse")
    }

    /**
     * Assembles a fully-populated [AudioPipelineSnapshot] from live system sources and
     * pushes it to [AudioPipelineManager].
     *
     * Every field here is read directly from the player, the system's AudioManager, or the
     * DSP processor's own state — never from user preferences — so the snapshot always
     * reflects what is actually happening in the audio pipeline rather than what the user
     * asked for.
     *
     * Must be called from the main thread because several [ExoPlayer] API calls
     * (e.g., [ExoPlayer.audioFormat]) are not thread-safe. All call sites guarantee
     * this by using [Dispatchers.Main] or being inside main-thread callbacks.
     *
     * This method is debounced: rapid successive calls (e.g. during a song transition when
     * the analytics listener, player listener, and snapshot pulse all fire within ~200ms)
     * are coalesced into a single trailing push. Only the last call in a burst wins.
     */
    private fun buildAndPushSnapshot() {
        if (!isPlayerInitialized) return
        snapshotDebounceJob?.cancel()
        snapshotDebounceJob = serviceScope.launch(Dispatchers.Main) {
            delay(SNAPSHOT_DEBOUNCE_MS.milliseconds)
            buildAndPushSnapshotNow()
        }
    }

    /**
     * Performs the actual snapshot assembly and push without any debounce guard.
     * All callers must route through [buildAndPushSnapshot] for debounce protection;
     * this function exists only as the target of the debounced coroutine.
     */
    private fun buildAndPushSnapshotNow() {
        if (!isPlayerInitialized) return

        val inputFormat = currentAudioInputFormat
        val dspInputFormat = audioProcessorManager.nativeDspProcessor.currentInputFormat

        // The device the audio really goes to: the USB driver's DAC, the device the open stream
        // reports, Android's media route, and only then a guess (said so in Audio Info).
        val (routedDevice, routeSource) = routedOutputDevice(
                playerManager.sharedMixer.hardwareSink.latestStats?.deviceId ?: 0, UsbDacManager.isActive)
        val outputDevice = routedDevice ?: currentOutputDevice ?: detectActiveOutputDevice().also {
            currentOutputDevice = it
        }

        val mediaId = player.currentMediaItem?.mediaId
        val audioId = mediaId?.toLongOrNull()
        val audio = audioId?.let { id -> cachedSongList.find { it.id == id } }
            ?: MediaPlaybackManager.getCurrentSong()

        // Track metadata from the compressed source format, falling back to library metadata
        // when Media3 reports NO_VALUE for compressed streams (e.g. FLAC, ALAC, APE, DSF, MP3).
        val trackFormat = mimeTypeToFormatString(inputFormat?.containerMimeType ?: inputFormat?.sampleMimeType)
        val bitDepth: Int = when {
            inputFormat?.pcmEncoding != null && inputFormat.pcmEncoding != Format.NO_VALUE -> {
                pcmEncodingToBitDepth(inputFormat.pcmEncoding)
            }
            audio != null && audio.bitPerSample > 0 -> audio.bitPerSample.toInt()
            else -> 16
        }
        val sampleRateHz: Int = inputFormat?.sampleRate?.takeIf { it > 0 }
            ?: audio?.sampleRate?.takeIf { it > 0 }?.toInt()
            ?: 0
        val bitrateKbps: Int = (inputFormat?.bitrate?.takeIf { it != Format.NO_VALUE && it > 0 }?.div(1000))
            ?: audio?.bitrate?.takeIf { it > 0 }?.toInt()
            ?: audio?.let { a ->
                val estBps = com.madmax.player.core.ffmpeg.FfmpegFormats.estimateAverageBitrateBps(
                        a.size, a.duration * 1000L)
                if (estBps > 0) estBps / 1000 else 0
            }
            ?: 0
        val channels = inputFormat?.channelCount?.takeIf { it > 0 } ?: 0

        // Decoder info
        val decoderLabel = when {
            // DSF/DFF read by MadMax itself (no codec runs: the extractor already made PCM).
            inputFormat?.codecs == DsdExtractor.CODECS_DSD_PCM ->
                "MadMax DSD converter (1-bit DSD to PCM, ${com.madmax.player.engine.dsd.DsdFilterDesign.STOPBAND_DB.toInt()} dB filters)"
            inputFormat?.codecs == DsdExtractor.CODECS_DOP -> "MadMax DoP packer (DSD bits untouched)"
            currentDecoderName.contains("ffmpeg", ignoreCase = true) -> "MadMax Native FFmpeg Decoder ($currentDecoderName)"
            currentDecoderName.contains("c2.", ignoreCase = true) -> currentDecoderName
            currentDecoderName != "Unknown" -> currentDecoderName
            AudioPreferences.getAudioDecoder() == AudioPreferences.FFMPEG -> "MadMax Native FFmpeg Decoder (pending)"
            else -> "Android Built-in (pending)"
        }

        // Resampler state: keep source and DSP rates for later characterization
        val inputSampleRate = sampleRateHz

        // The DSP processor runs at the same sample rate the decoder hands it, which in normal
        // operation equals the source track's rate. However, `dspInputFormat` can briefly hold
        // a stale value from the previous track because ExoPlayer fires `onAudioInputFormatChanged`
        // (which updates `sampleRateHz`) before it reconfigures the audio processor chain for
        // the new track. Trusting `dspInputFormat.sampleRate` unconditionally during that window
        // would produce phantom "SW + HW resampling" entries on every track transition.
        //
        // The safe rule: use `dspInputFormat.sampleRate` only when it agrees with the source
        // rate, meaning the processor chain has been freshly configured for this track. If they
        // disagree, the source rate IS the ground truth (ExoPlayer does not resample between
        // its decoder and our processor chain under standard conditions).
        val dspSampleRateHz = when {
            sampleRateHz > 0 && dspInputFormat.sampleRate == sampleRateHz -> dspInputFormat.sampleRate
            sampleRateHz > 0 -> sampleRateHz
            dspInputFormat.sampleRate > 0 -> dspInputFormat.sampleRate
            else -> 0
        }

        // Output configuration from SharedAudioMixer (native resampler checks)
        val targetSampleRate = playerManager.sharedMixer.targetSampleRate
        val hardwareSampleRate = playerManager.sharedMixer.hardwareSampleRate
        val outputSampleRate = when {
            hardwareSampleRate > 0 -> hardwareSampleRate
            targetSampleRate > 0 -> targetSampleRate
            else -> dspSampleRateHz
        }

        // DSP state
        val dspFormatStr = pcmEncodingToFormatString(dspInputFormat.encoding)
        val activeEqName = when {
            !EqualizerPreferences.isEqEnabled() -> null
            EqualizerPreferences.getAllBandGains().all { it == 0f }
                    && EqualizerPreferences.getBassDb() == 0f
                    && EqualizerPreferences.getTrebleDb() == 0f -> "Flat"
            else -> "Custom"
        }
        val stereoExpandPercent = (EqualizerPreferences.getStereoWidth() * 100).roundToInt()

        // Buffer and latency estimation from actual AudioTrack minimum buffer size
        val (buffersStr, latencyEstimateMs) = computeBufferInfo(dspInputFormat)

        // Forward the current pipeline latency to the native DSP engine so the FFT
        // visualizer pre-delays its input by exactly this amount. This call covers all
        // trigger paths — playback start, track transition, format change, and device
        // change — because every one of them routes through buildAndPushSnapshot().
        audioProcessorManager.applyOutputLatency(latencyEstimateMs)

        // The PCM encoding that reaches the AudioSink is whatever the DSP processor is
        // configured to receive — it is the last processor in the chain before the sink.
        // We deliberately do NOT use `player.audioFormat?.pcmEncoding` here because that
        // returns the encoding from the compressed container metadata (e.g., 24-bit FLAC),
        // not the decoded PCM encoding. ExoPlayer's decoders truncate 24-bit PCM to 16-bit
        // unless the hi-res float output path is active, so `dspInputFormat.encoding` is the
        // only source that reflects the actual bit depth flowing through the pipeline right now.
        val deviceBitDepthIn = pcmEncodingToBitDepth(
                dspInputFormat.encoding.takeIf { it != Format.NO_VALUE } ?: C.ENCODING_PCM_16BIT
        )

        // The hardware HAL mixer rate is what AudioFlinger actually runs at, which may differ
        // from the source or DSP rate. Reading it directly from AudioManager avoids the guess
        // work of picking from a device's supported-rates list.
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val halNativeSampleRate = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0

        // Hardware output device info
        val deviceName = outputDevice?.productName?.toString()?.takeIf { it.isNotBlank() }
                ?: if (UsbDacManager.isActive) "USB DAC" else "Unknown"
        val deviceBitDepthOut = getDeviceBitDepth(outputDevice, deviceBitDepthIn)

        // Determine the true physical output sample rate of the device.
        // 1. If we are actively bypassing the Android audio stack via direct USB DAC interface,
        //    the device sample rate is strictly what we are writing out to it (since we negotiate it natively).
        // 2. Otherwise, if the Android HAL reports a forced output mixer rate, the hardware runs at that rate.
        // 3. Otherwise, fall back to probing the audio device's supported rates list.
        val isDirectUsbPath = UsbDacManager.isActive
        val deviceSampleRate = if (isDirectUsbPath) {
            outputSampleRate
        } else if (halNativeSampleRate > 0) {
            halNativeSampleRate
        } else {
            getDeviceSampleRate(outputDevice, outputSampleRate)
        }

        // Full resampler characterisation — requires deviceSampleRate to detect HAL-level resampling.
        // SW resampling: the native Kaiser Sinc resampler in SharedAudioMixer changes rate before AudioTrack.
        // HW resampling: the AudioTrack/HAL resamples because its native rate ≠ what we write.
        val swResampling = inputSampleRate > 0 && inputSampleRate != outputSampleRate
        val hwResampling = outputSampleRate > 0 && outputSampleRate != deviceSampleRate
        val resamplerType = when {
            swResampling && hwResampling -> "SW + HW"
            swResampling -> "Software (Native)"
            hwResampling -> "Hardware (HAL)"
            else -> "None"
        }
        // The engine that really converts (read from the running resampler); the setting only
        // when nothing is converting at the moment.
        val chosenResampler = AudioPreferences.getResamplerType()
        val resamplerEngine = playerManager.sharedMixer.resamplerEngineInUse.takeIf { it >= 0 }
                ?: NativeResampler.effectiveType(chosenResampler)
        val swName = when (resamplerEngine) {
            AudioInfoLabels.RESAMPLER_SOX -> "SoX (libsoxr)"
            AudioInfoLabels.RESAMPLER_SWR -> "FFmpeg SWR"
            else -> "MadMax Native Sinc"
        }
        val resamplerQuality = when {
            swResampling && hwResampling -> "$swName + HAL"
            swResampling -> swName
            hwResampling -> "HAL Native"
            else -> "Passthrough"
        }
        // Nyquist anti-aliasing cutoff = min rate in the chain ÷ 2
        val resamplerCutoffHz = if (swResampling || hwResampling) {
            listOf(inputSampleRate, outputSampleRate, deviceSampleRate)
                .filter { it > 0 }
                .minOrNull()
                ?.div(2) ?: 0
        } else {
            0
        }

        // Determine the true boundaries of the resampling chain for the UI
        // We only want to show the App's Native resampler boundaries here. Hardware resampling is
        // considered an external system detail and is reflected in the Output Device section.
        val effectiveInRate = inputSampleRate
        val effectiveOutRate = outputSampleRate

        val audioOutputMode = MadMaxAudioSink.activeApiName

        val bitPerfectNow = playerManager.sharedMixer.outputPolicy?.isBitPerfect == true
        // Bit-perfect output skips ReplayGain, so none is applied then.
        val appliedRgDb = if (bitPerfectNow) 0f else mediaId?.let { replayGainCache[it]?.gainDb } ?: 0f
        val fidelity = FidelityScore.evaluate(FidelityScore.Input(
                sourceFormat = trackFormat,
                sourceLossless = trackFormat.uppercase() in LOSSLESS_FORMATS,
                sourceBitDepth = bitDepth,
                sourceRate = sampleRateHz,
                decoderName = decoderLabel,
                decodedFormat = dspFormatStr,
                appOutputRate = outputSampleRate,
                deviceRate = deviceSampleRate,
                outputBitDepth = deviceBitDepthOut,
                dspEffects = audioProcessorManager.nativeDspProcessor.activeEffectNames(),
                gainApplied = appliedRgDb != 0f,
                outputName = deviceName,
                bluetoothLossy = outputDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || outputDevice?.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        || outputDevice?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER,
                bitPerfect = bitPerfectNow,
                outputLatencyMs = latencyEstimateMs))

        // ---- Poweramp-style Audio Info rows ----
        // Real buffer numbers come from the output that is playing (cached on the mixer
        // thread); the AudioTrack-minimum guess is only a fallback.
        val sinkStats = playerManager.sharedMixer.hardwareSink.latestStats
        // Radio streams are not files: no File stage, and never opened for artwork/lyrics.
        val song = MediaPlaybackManager.getCurrentSong()?.takeIf { AudioInfoLabels.isLocalFile(it.uri.orEmpty()) }
        val extras = song?.uri?.let { fileExtrasFor(it) }
        val ffmpegReader = AudioInfoLabels.isFfmpegReader(inputFormat?.sampleMimeType, inputFormat?.containerMimeType)
        val measuredBuffers = sinkStats?.buffersLabel()?.takeIf { it != "—" }
        val measuredOutputLatency = sinkStats?.outputLatencyMs?.takeIf { it > 0 } ?: -1
        val bluetoothOut = outputDevice?.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || outputDevice?.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                || outputDevice?.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
        val eqOn = EqualizerPreferences.isEqEnabled() && !bitPerfectNow
        val parametric = EqualizerPreferences.isParametricEqMode()
        val graphicCount = EqualizerPreferences.getGraphicBandCount()
        val graphicFreqs = GraphicEqLayout.frequenciesFor(graphicCount)
        val eqMaxDb = EqualizerPreferences.getActiveGraphicBandGains().maxOfOrNull { abs(it) } ?: 0f
        val bassDb = EqualizerPreferences.getBassDb()
        val trebleDb = EqualizerPreferences.getTrebleDb()
        val preampDb = EqualizerPreferences.getPreampDb()
        val limiterOn = audioProcessorManager.nativeDspProcessor.isLimiterEngaged() && !bitPerfectNow
        // Only the AudioTrack output carries MadMax's effects session; AAudio, Oboe and the USB
        // driver bypass it, so system effects can't reach them.
        val audioTrackRoute = !isDirectUsbPath && !MadMaxAudioSink.isAAudioStreamActive
                && !MadMaxAudioSink.isOboeStreamActive
        // A bit-perfect integer stream on AudioTrack passes the post-mix chain untouched, so no
        // DVC gain reaches it; every other route (the USB driver included) runs DVC.
        val untouchedOutput = bitPerfectNow && audioTrackRoute && !playerManager.sharedMixer.floatOutput
        val dvcActive = PlaybackVolumeManager.isDvcActive && !untouchedOutput
        val systemFx = AudioPreferences.isSystemEffectsAllowed() && audioTrackRoute && !bitPerfectNow
        // Android's reported mixer rate only describes AudioTrack on the speaker or wired output.
        val mixerRateUnknown = !audioTrackRoute || bitPerfectNow || bluetoothOut
        val presetLabel = if (OutputProfilePreferences.isPerOutputProfilesEnabled()) {
            OutputProfilePreferences.getLastCategory()?.let { id ->
                val cat = OutputProfilePreferences.categoryOf(id)
                val name = cat.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                    .replace("Usb dac", "USB DAC")
                when {
                    // Its own profile for this one device.
                    OutputProfilePreferences.isDeviceProfile(id) ->
                        "${OutputProfilePreferences.getDeviceName(id) ?: deviceName} (own profile)"
                    cat == OutputProfilePreferences.CATEGORY_SPEAKER -> name
                    else -> "$name · $deviceName"
                }
            }.orEmpty()
        } else ""
        val queueTotal = player.mediaItemCount
        val queuePos = if (queueTotal > 0) player.currentMediaItemIndex + 1 else 0
        val dspScoreValue = DspScore.evaluate(DspScore.Input(
                eqActive = eqOn,
                eqMaxAbsDb = eqMaxDb,
                toneMaxAbsDb = if (bitPerfectNow) 0f else maxOf(abs(bassDb), abs(trebleDb)),
                preampDb = if (bitPerfectNow) 0f else preampDb,
                stereoWidthPercent = if (bitPerfectNow) 100 else stereoExpandPercent,
                balance = if (bitPerfectNow) 0f else EqualizerPreferences.getBalance(),
                limiter = limiterOn,
                resampling = swResampling,
                replayGainDb = appliedRgDb,
                dvcActive = dvcActive,
                systemEffects = systemFx,
                effects = audioProcessorManager.nativeDspProcessor.activeEffectNames()))

        // ---- Requested vs actual, and what each stage really does ----
        val usbFormat = if (isDirectUsbPath) {
            try {
                UsbDacDriver.getInstance(this).activeFormat()
            } catch (e: Throwable) {
                null
            }
        } else null
        val nativeRoute = !isDirectUsbPath && !audioTrackRoute
        val hwSink = playerManager.sharedMixer.hardwareSink
        val isDopNow = inputFormat?.codecs == DsdExtractor.CODECS_DOP
        val engineName: (Int) -> String = { type ->
            when (type) {
                AudioInfoLabels.RESAMPLER_SOX -> "SoX (libsoxr)"
                AudioInfoLabels.RESAMPLER_SWR -> "FFmpeg SWR"
                else -> "MadMax Native Sinc"
            }
        }
        val requestedOutput = when (AudioPreferences.getOutputSink()) {
            AudioPreferences.SINK_AAUDIO -> "AAudio"
            AudioPreferences.SINK_OBOE -> "Oboe"
            AudioPreferences.SINK_AUDIO_TRACK -> "AudioTrack"
            else -> "OpenSL ES Output"
        }
        val requestedVsActual = RequestedActual.rows(
                RequestedActual.Row("Output", if (isDirectUsbPath) "USB DAC (Direct)" else requestedOutput,
                        audioOutputMode),
                RequestedActual.Row("Sample rate", RequestedActual.rate(outputSampleRate), RequestedActual.rate(when {
                    isDirectUsbPath -> usbFormat?.pipelineRate ?: 0
                    nativeRoute -> sinkStats?.sampleRate ?: 0
                    else -> hwSink.audioTrackRate
                })),
                when {
                    isDirectUsbPath -> RequestedActual.Row("Sample format",
                            AudioPreferences.getUsbBitDepth().takeIf { it > 0 }?.let { RequestedActual.bits(it) }.orEmpty(),
                            usbFormat?.let { if (it.nativeDsd) "native DSD (32-bit words)" else RequestedActual.bits(it.bitResolution) }.orEmpty())
                    nativeRoute -> RequestedActual.Row("Sample format",
                            RequestedActual.bits(AudioPreferences.getOutputPcmFormat()),
                            RequestedActual.bits(sinkStats?.streamBits ?: -1))
                    else -> RequestedActual.Row("Sample format",
                            if (untouchedOutput) "" else RequestedActual.bits(0), RequestedActual.bits(hwSink.audioTrackBits))
                },
                if (nativeRoute) RequestedActual.Row("Buffer", RequestedActual.ms(AudioPreferences.getOutputBufferMs()),
                        RequestedActual.ms(sinkStats?.totalBufferMs ?: 0)) else null,
                if (swResampling) RequestedActual.Row("Resampler", engineName(NativeResampler.effectiveType(chosenResampler)),
                        engineName(resamplerEngine)) else null,
                if (AudioPreferences.isBitPerfectEnabled()) RequestedActual.Row("Bit-perfect", "on",
                        if (bitPerfectNow) "on" else "off") else null,
                if (inputFormat?.codecs == DsdExtractor.CODECS_DOP || inputFormat?.codecs == DsdExtractor.CODECS_DSD_PCM) {
                    RequestedActual.Row("DSD", when (AudioPreferences.getDsdOutputMode()) {
                        AudioPreferences.DSD_OUTPUT_DOP -> "DoP"
                        AudioPreferences.DSD_OUTPUT_NATIVE -> "native DSD"
                        else -> "PCM"
                    }, when {
                        inputFormat.codecs == DsdExtractor.CODECS_DSD_PCM -> "PCM"
                        usbFormat?.nativeDsd == true -> "native DSD"
                        else -> "DoP"
                    })
                } else null)
        val dspNames = audioProcessorManager.nativeDspProcessor.activeEffectNames()
        val stageStatus = StageStatus.items(StageStatus.Input(
                dop = isDopNow,
                bitPerfect = bitPerfectNow,
                dspBypass = AudioPreferences.isDspBypassed(),
                replayGainMode = if (EqualizerPreferences.isAutoReplayGainEnabled()) EqualizerPreferences.getReplayGainMode() else "",
                replayGainDb = appliedRgDb,
                preampDb = preampDb,
                eqEnabled = EqualizerPreferences.isEqEnabled(),
                eqDetail = when {
                    parametric && "EQ" in dspNames -> "parametric"
                    !parametric && eqMaxDb >= 0.05f -> "$graphicCount bands, up to ${String.format(java.util.Locale.US, "%.1f", eqMaxDb)} dB"
                    else -> ""
                },
                toneMaxAbsDb = maxOf(abs(bassDb), abs(trebleDb)),
                effects = dspNames.filterNot { it in setOf("Preamp", "EQ", "Tone", "Float64 EQ", "Limiter") },
                resampleFrom = inputSampleRate,
                resampleTo = outputSampleRate,
                resamplerName = if (swResampling) swName else "",
                dvcEnabled = PlaybackPreferences.isDvcEnabled(),
                dvcActive = dvcActive,
                limiterEnabled = AudioPreferences.isOutputLimiterEnabled(),
                limiterEngaged = audioProcessorManager.nativeDspProcessor.isLimiterEngaged(),
                ditherEnabled = AudioPreferences.isDitherEnabled(),
                outputBits = when {
                    isDirectUsbPath -> usbFormat?.let { OutputDither.usbDepth(it.subslotBytes, it.bitResolution) } ?: -1
                    nativeRoute -> sinkStats?.streamBits ?: -1
                    else -> hwSink.audioTrackBits
                },
                ditherName = OutputDither.typeName(AudioPreferences.getDitherType())))

        val snapshot = AudioPipelineSnapshot(
                trackFormat = trackFormat,
                bitDepth = bitDepth,
                sampleRateHz = sampleRateHz,
                bitrateKbps = bitrateKbps,
                channels = channels,
                decoderName = AudioInfoLabels.decoder(
                        if (ffmpegReader) "MadMax Native FFmpeg Decoder" else decoderLabel),
                inputSampleRate = inputSampleRate,
                outputSampleRate = outputSampleRate,
                resamplerType = resamplerType,
                resamplerQuality = resamplerQuality,
                resamplerCutoffHz = resamplerCutoffHz,
                effectiveInputSampleRate = effectiveInRate,
                effectiveOutputSampleRate = effectiveOutRate,
                dspFormat = dspFormatStr,
                dspSampleRate = dspSampleRateHz,
                activeEqName = activeEqName,
                stereoExpandPercent = stereoExpandPercent,
                buffers = measuredBuffers ?: buffersStr,
                // Measured stream latency first (includes the device part), then the buffered
                // time, then the old estimate.
                latencyMs = measuredOutputLatency.takeIf { it > 0 }
                        ?: sinkStats?.totalBufferMs?.takeIf { it > 0 } ?: latencyEstimateMs,
                visualizerLatencyMs = latencyEstimateMs,
                replayGainTrackGain = audio?.replayGainTrackGain,
                replayGainTrackPeak = audio?.replayGainTrackPeak,
                replayGainAlbumGain = audio?.replayGainAlbumGain,
                replayGainAlbumPeak = audio?.replayGainAlbumPeak,
                appliedReplayGainDb = appliedRgDb,
                audioOutputMode = audioOutputMode,
                deviceName = deviceName,
                deviceBitDepthIn = deviceBitDepthIn,
                deviceBitDepthOut = deviceBitDepthOut,
                deviceSampleRate = deviceSampleRate,
                outputConnection = listOfNotNull(
                        describeOutputConnection(outputDevice, outputSampleRate),
                        describeUsbNegotiatedFormat()
                ).joinToString("\n"),
                signalMeters = describeSignalMeters(),
                outputRateDecision = playerManager.sharedMixer.outputPolicy?.lastDecision.orEmpty(),
                bitPerfect = bitPerfectNow,
                // The DoP decision for the last DSD file sits with the bit-perfect state it needs.
                bitPerfectStatus = listOf(
                        playerManager.sharedMixer.outputPolicy?.bitPerfectStatus.orEmpty(),
                        // Only while a DSD file plays: the decision is about the last one opened.
                        if (inputFormat?.codecs == DsdExtractor.CODECS_DOP ||
                                inputFormat?.codecs == DsdExtractor.CODECS_DSD_PCM) DopRoute.status else "",
                        DopRoute.remasterStatus,
                        DopRoute.nativeStatus
                ).filter { it.isNotBlank() }.joinToString("\n"),
                chainSummary = fidelity.chain,
                fidelityScore = fidelity.score,
                fidelityGrade = fidelity.grade,
                fidelityReasons = (listOf("Processing kept ${fidelity.dspScore}% · Output kept ${fidelity.outputScore}%") +
                        listOf(fidelity.latency).filter { it.isNotBlank() } +
                        fidelity.reasons).joinToString("\n"),
                buffersMeasured = measuredBuffers != null,
                outputLatencyMs = measuredOutputLatency,
                vizDelayMs = VisualizerPreferences.getLatencyOffsetMs(),
                libraryLabel = AudioInfoLabels.library("Queue", queuePos, queueTotal),
                gapless = AudioPreferences.isGaplessPlaybackEnabled(),
                eqMode = if (parametric) "parametric" else "graphic",
                eqBandsLabel = if (parametric) "" else AudioInfoLabels.eqBands(
                        graphicCount, graphicFreqs.first(), graphicFreqs.last(), GraphicEqLayout.qFor(graphicCount)),
                eqStateLabel = AudioInfoLabels.eqState(eqOn, activeEqName),
                effectsLabel = AudioInfoLabels.effects(limiterOn, stereoExpandPercent, EqualizerPreferences.getBalance(),
                        soundEffectLabels()),
                toneLabel = AudioInfoLabels.tone(
                        bassDb, EqualizerPreferences.getBassFreqHz(), EqualizerPreferences.getBassQ(),
                        trebleDb, EqualizerPreferences.getTrebleFreqHz(), EqualizerPreferences.getTrebleQ()),
                preampLabel = AudioInfoLabels.db(preampDb),
                rgPreampLabel = AudioInfoLabels.db(EqualizerPreferences.getReplayGainPreamp()),
                volumeControlLabel = AudioInfoLabels.volumeControl(
                        dvc = PlaybackPreferences.isDvcEnabled(), bluetooth = bluetoothOut,
                        dvcOnBluetooth = PlaybackPreferences.isDvcBluetoothEnabled(), usbDirect = isDirectUsbPath,
                        untouched = untouchedOutput,
                        // The phone's media volume steps (what the volume keys move through).
                        levels = runCatching {
                            (getSystemService(AUDIO_SERVICE) as AudioManager).getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        }.getOrDefault(0)),
                // Off while bit-perfect is engaged: the player plays gapless then.
                crossfadeLabel = AudioInfoLabels.crossfade(
                        AudioPreferences.isCrossfadeEnabled() && !bitPerfectNow, AudioPreferences.getCrossfadeDuration(),
                        AudioPreferences.isCrossfadeManualSkipEnabled()),
                presetLabel = presetLabel,
                outputFlags = OutputFlags.label(OutputFlags.State(
                        bitPerfect = bitPerfectNow,
                        floatOutput = playerManager.sharedMixer.floatOutput || isDirectUsbPath,
                        eqActive = eqOn,
                        dvcActive = dvcActive,
                        // The gain the volume stage really uses (fixed or automatic, per output).
                        headroomGain = !PlaybackVolumeManager.isDvcActive && !untouchedOutput &&
                                PlaybackVolumeManager.noDvcHeadroomLinear() < 1.0,
                        exclusive = isDirectUsbPath,
                        dop = isDirectUsbPath && DopRoute.isWanted(),
                        dsdRemaster = DopRoute.remasterStatus.isNotBlank(),
                        systemEffects = systemFx)),
                noDvcReductionDb = if (!PlaybackVolumeManager.isDvcActive && !untouchedOutput) {
                    val lin = PlaybackVolumeManager.noDvcHeadroomLinear()
                    if (lin < 0.9999) (20.0 * kotlin.math.log10(lin)).toFloat() else 0f
                } else 0f,
                // Android's reported mixer rate is the main (speaker/wired) output's, so it is only
                // shown as a step for AudioTrack on those outputs.
                rateChain = AudioInfoLabels.rateChain(outputSampleRate, halNativeSampleRate, deviceSampleRate,
                        bypassMixer = mixerRateUnknown),
                androidResampling = bluetoothLinkRate(bluetoothOut, bitPerfectNow).let { linkRate ->
                    when {
                        !mixerRateUnknown && halNativeSampleRate > 0 && halNativeSampleRate != outputSampleRate ->
                            "${AudioInfoLabels.khz(outputSampleRate)} → ${AudioInfoLabels.khz(halNativeSampleRate)}"
                        // Bluetooth: Android converts to the codec's rate after MadMax. Known only
                        // when the phone lets apps read the codec; otherwise nothing is claimed.
                        linkRate > 0 && outputSampleRate > 0 && linkRate != outputSampleRate ->
                            "${AudioInfoLabels.khz(outputSampleRate)} → ${AudioInfoLabels.khz(linkRate)} (Bluetooth link)"
                        else -> ""
                    }
                },
                bitsChain = AudioInfoLabels.bits(deviceBitDepthIn, deviceBitDepthOut),
                dspScore = dspScoreValue,
                deviceKind = when {
                    isDirectUsbPath -> "usb"
                    bluetoothOut -> "bluetooth"
                    outputDevice?.type == AudioDeviceInfo.TYPE_USB_DEVICE
                            || outputDevice?.type == AudioDeviceInfo.TYPE_USB_HEADSET
                            || outputDevice?.type == AudioDeviceInfo.TYPE_USB_ACCESSORY -> "usb"
                    outputDevice?.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                            || outputDevice?.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                            || outputDevice?.type == AudioDeviceInfo.TYPE_AUX_LINE -> "wired"
                    else -> "speaker"
                },
                resamplerSetting = AudioInfoLabels.resampler(AudioPreferences.getResamplerQuality(), resamplerEngine,
                        AudioPreferences.getResamplerPhase()),
                resamplerNote = AudioInfoLabels.resamplerFallback(chosenResampler,
                        playerManager.sharedMixer.resamplerEngineInUse),
                streamSampleRate = sinkStats?.sampleRate ?: 0,
                resamplerCutoffPercent = (AudioPreferences.getResamplerCutoff() * 100).roundToInt(),
                fileName = song?.name.orEmpty(),
                filePath = song?.path.orEmpty(),
                fileSizeLabel = AudioInfoLabels.fileSize(song?.size ?: 0L).orEmpty(),
                durationLabel = AudioInfoLabels.duration(song?.duration ?: 0L).orEmpty(),
                // From the codec, not the container (ALAC sits in an .m4a like AAC does), except
                // for files FFmpeg decodes while reading, where only the container names it.
                compression = AudioInfoLabels.compression(mimeTypeToFormatString(
                        AudioInfoLabels.sourceCodecMime(inputFormat?.sampleMimeType, inputFormat?.containerMimeType))).orEmpty(),
                replayGainTagsLabel = if (song == null) "" else
                    AudioInfoLabels.replayGainTags(song.replayGainTrackGain, song.replayGainAlbumGain),
                artworkLabel = extras?.artwork.orEmpty(),
                lyricsLabel = extras?.lyrics.orEmpty(),
                decoderReason = AudioInfoLabels.decoderReason(
                        AudioPreferences.getAudioDecoder(), decoderLabel, ffmpegFallbackActive, ffmpegReader,
                        AudioInfoLabels.isTrackerModule(inputFormat?.sampleMimeType, inputFormat?.containerMimeType)),
                underruns = sinkStats?.underruns ?: -1,
                bestSound = com.madmax.player.core.audioinfo.BestSoundCheck.State(
                        decoder = AudioPreferences.getAudioDecoder(),
                        resamplerType = AudioPreferences.getResamplerType(),
                        resamplerQuality = AudioPreferences.getResamplerQuality(),
                        dither = AudioPreferences.isDitherEnabled(),
                        limiter = AudioPreferences.isOutputLimiterEnabled()),
                deviceSource = routeSource.label,
                stageStatus = stageStatus,
                requestedVsActual = requestedVsActual,
                streamFormatLabel = sinkStats?.let {
                    val format = OutputPcmFormat.streamLabel(it.streamBits, AudioPreferences.getOutputPcmFormat())
                    if (format.isEmpty()) "" else {
                        // What the AAudio / Oboe / OpenSL ES converter really does with dither.
                        val type = OutputDitherSetting.typeFor(dop = false, bitPerfect = bitPerfectNow)
                        val reason = if (OutputDitherSetting.enabled && bitPerfectNow) "bit-perfect" else null
                        format + " · " + OutputDither.label(it.streamBits, type, it.sampleRate, reason)
                    }
                }.orEmpty()
        )

        AudioPipelineManager.updateSnapshot(snapshot)
        Log.v(TAG, "Pipeline snapshot updated: $trackFormat @ ${sampleRateHz}Hz via $decoderLabel → $deviceName")
    }

    /** Artwork and lyrics presence for one file, read once off the main thread. */
    private data class FileExtras(val uri: String, val artwork: String, val lyrics: String)

    @Volatile
    private var fileExtras: FileExtras? = null
    private var fileExtrasJob: Job? = null
    private var fileExtrasPendingUri: String? = null
    private val lrcRepository by lazy { LrcRepository(applicationContext) }

    /**
     * The artwork/lyrics check for [uri], or null while it runs in the background (it reads the
     * file, so it never runs on the main thread). When it finishes, Audio Info is refreshed.
     */
    private fun fileExtrasFor(uri: String): FileExtras? {
        fileExtras?.let { if (it.uri == uri) return it }
        if (fileExtrasPendingUri == uri && fileExtrasJob?.isActive == true) return null
        fileExtrasPendingUri = uri
        fileExtrasJob?.cancel()
        fileExtrasJob = serviceScope.launch(Dispatchers.IO) {
            val artwork = try {
                val parsedUri = uri.toUri()
                val tagLibArt = try {
                    val pfd = when (parsedUri.scheme) {
                        android.content.ContentResolver.SCHEME_CONTENT ->
                            applicationContext.contentResolver.openFileDescriptor(parsedUri, "r")
                        android.content.ContentResolver.SCHEME_FILE, null ->
                            parsedUri.path?.let {
                                android.os.ParcelFileDescriptor.open(
                                        java.io.File(it), android.os.ParcelFileDescriptor.MODE_READ_ONLY)
                            }
                        else -> null
                    }
                    pfd?.use {
                        com.madmax.player.repository.metadata.TagLibBridge.nativeExtractArtworkFromFd(it.fd)
                            ?.isNotEmpty() == true
                    }
                } catch (_: Throwable) {
                    null
                }
                if (tagLibArt == true) {
                    "Embedded"
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(applicationContext, parsedUri)
                        if (retriever.embeddedPicture != null) "Embedded" else "None embedded"
                    } finally {
                        retriever.release()
                    }
                }
            } catch (e: Exception) {
                ""
            }
            val lyrics = try {
                when {
                    lrcRepository.lrcFileExists(uri) -> "Lyrics file next to the song"
                    LyricsMetaHelper.extractEmbeddedLyrics(applicationContext, uri) != null -> "Embedded in the tags"
                    else -> "Not found"
                }
            } catch (e: Exception) {
                ""
            }
            // A newer song may have started meanwhile; don't overwrite its result.
            ensureActive()
            fileExtras = FileExtras(uri, artwork, lyrics)
            withContext(Dispatchers.Main) { buildAndPushSnapshot() }
        }
        return null
    }

    /**
     * Records a play for [mediaId] once it counts as played (Settings > Library > Count as
     * played, like Poweramp). At 0 % it is recorded at once, as MadMax always did. Otherwise the
     * position is checked every [PLAY_COUNT_POLL_MS] while the same item is current; moving to
     * another item, or the same item starting again, cancels the wait.
     */
    private fun recordPlayWhenCounted(mediaId: String, logLabel: String) {
        val audioId = mediaId.toLongOrNull() ?: return
        val percent = PlaybackPreferences.getCountAsPlayedPercent()
        playRecordJob?.cancel()
        playRecordJob = serviceScope.launch(Dispatchers.Main) {
            if (percent > 0) {
                while (true) {
                    delay(PLAY_COUNT_POLL_MS)
                    if (!isPlayerInitialized || player.currentMediaItem?.mediaId != mediaId) return@launch
                    if (PlayCountPolicy.isCounted(player.currentPosition, player.duration, percent)) break
                }
            }
            // Once the threshold is reached the play is written even if the track changes now.
            withContext(NonCancellable + Dispatchers.IO) {
                val audio = audioRepository.getAudioById(audioId) ?: return@withContext
                songStatRepository.recordPlay(audio.hash)
                Log.d(TAG, "$logLabel for: ${audio.title} (count as played: $percent%)")
            }
        }
    }

    /**
     * Reads the native DSP signal meters (they reset on every read) and formats them for the
     * Audio Info screen. Returns an empty string before any audio has been processed.
     */
    private fun describeSignalMeters(): String {
        val m = audioProcessorManager.nativeDspProcessor.readMeters() ?: return ""
        if (m[0] <= 0f && m[2] <= 0f) return ""
        fun db(linear: Float): String =
            if (linear <= 0f) "-inf" else String.format(Locale.US, "%.1f", 20f * log10(linear))
        val headroom = if (m[1] > 0f) String.format(Locale.US, "%.1f", -20f * log10(m[1])) else "-"
        val parts = mutableListOf(
                "Peak in ${db(m[0])} dBFS",
                "Peak out ${db(m[2])} dBFS",
                "Headroom $headroom dB",
                "Clipped ${m[3].toLong()}"
        )
        if (audioProcessorManager.nativeDspProcessor.isLimiterEngaged()) {
            parts.add("Limiter ${db(m[4])} dB")
        }
        return parts.joinToString(" · ")
    }

    /**
     * The format MadMax's USB driver really opened the DAC with (after any fallback in the
     * negotiator), for Audio Info; null when the driver is not in use.
     */
    private fun describeUsbNegotiatedFormat(): String? {
        if (!UsbDacManager.isActive) return null
        val f = try {
            UsbDacDriver.getInstance(this).activeFormat()
        } catch (e: Throwable) {
            null
        } ?: return "USB DAC: no format negotiated"
        if (f.nativeDsd) {
            val dsdRate = f.sampleRate * 32
            val family = if (dsdRate % 44_100 == 0) 44_100 else 48_000
            return "USB DAC negotiated: native DSD${dsdRate / family} (raw data, ${f.sampleRate} Hz × 32-bit words, " +
                    "${f.channels} ch), repacked from DoP · no dither"
        }
        val slot = if (f.subslotBytes * 8 != f.bitResolution) " in ${f.subslotBytes * 8}-bit slots" else ""
        val info = try {
            UsbDacDriver.getInstance(this).streamInfo()
        } catch (e: Throwable) {
            null
        }
        val clock = info?.let {
            " · " + AudioInfoLabels.usbClock(it.feedback, it.measuredRateHz, it.confirmedRate, f.sampleRate)
        } ?: ""
        val driver = UsbDacDriver.getInstance(this)
        val depth = driver.outputDepth().takeIf { it > 0 } ?: OutputDither.usbDepth(f.subslotBytes, f.bitResolution)
        val applied = driver.appliedDitherType
        val reason = when {
            !OutputDitherSetting.enabled || applied != OutputDither.OFF -> null
            playerManager.sharedMixer.outputPolicy?.isBitPerfect == true -> "bit-perfect"
            else -> "DoP / DSD"
        }
        val dither = " · " + OutputDither.label(depth, applied, f.sampleRate, reason)
        return "USB DAC negotiated: ${f.sampleRate} Hz, ${f.bitResolution}-bit$slot, ${f.channels} ch$clock$dither"
    }

    /**
     * Builds the policy that picks the hardware sample rate and handles bit-perfect mode.
     * While a bit-perfect stream is open the native DSP is bypassed on every output path.
     */
    /** The Bluetooth codec's sample rate when the phone lets apps read it, otherwise 0. */
    private fun bluetoothLinkRate(bluetoothOut: Boolean, bitPerfect: Boolean): Int =
        if (!bluetoothOut || bitPerfect) 0 else BluetoothCodecReader.readCodec(this)?.sampleRateHz ?: 0

    private fun createOutputPolicy(): OutputPolicy {
        return OutputPolicy(this, isDvcActive = { PlaybackVolumeManager.isDvcActive }) { bitPerfect ->
            audioProcessorManager.nativeDspProcessor.isBypassedForBitPerfect = bitPerfect
            Log.i(TAG, "Bit-perfect output ${if (bitPerfect) "engaged" else "released"}")
            // Crossfade sums two tracks, which no bit-perfect stream may carry: tracks play
            // gapless while it is engaged.
            mainHandler.post { applyCrossfadeDuration() }
        }
    }

    /** Crossfade length for the player: the setting, or 0 while bit-perfect output is engaged. */
    private fun applyCrossfadeDuration() {
        if (!::playerManager.isInitialized) return
        val bitPerfect = audioProcessorManager.nativeDspProcessor.isBypassedForBitPerfect
        val duration = if (AudioPreferences.isCrossfadeEnabled() && !bitPerfect) AudioPreferences.getCrossfadeDuration() else 0L
        playerManager.crossfadeDurationMs = duration
    }

    private fun startPeriodicStateSaving() {
        if (periodicStateSaveJob?.isActive == true) return

        periodicStateSaveJob = serviceScope.launch {
            while (isActive) {
                delay(10000.milliseconds) // Save every 10 seconds
                savePlaybackStateToDatabase()
            }
        }

        Log.d(TAG, "Started periodic state saving")
    }

    private fun stopPeriodicStateSaving() {
        periodicStateSaveJob?.cancel()
        periodicStateSaveJob = null
        Log.d(TAG, "Stopped periodic state saving")
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {

        private val toggleRepeatCommand = SessionCommand(COMMAND_TOGGLE_REPEAT, Bundle.EMPTY)
        private val toggleFavoriteCommand = SessionCommand(COMMAND_TOGGLE_FAVORITE, Bundle.EMPTY)

        /**
         * Advertise the custom repeat and favorite commands so the system notification controller can use them.
         */
        override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(toggleRepeatCommand)
                .add(toggleFavoriteCommand)
                .add(SessionCommand(COMMAND_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_SEEK_BACK, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_SEEK_FORWARD, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        /**
         * Headset / earbud play-pause button (Settings > Audio > Headset Buttons): counts quick
         * presses and holds and runs the chosen action. Other keys, and presses while nothing
         * is loaded (the system restarting playback), keep Media3's own handling.
         */
        override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent
        ): Boolean {
            val event = intent.mediaKeyEvent()
            if (event != null) {
                val now = SystemClock.elapsedRealtime()
                val key = KeyEvent.keyCodeToString(event.keyCode).removePrefix("KEYCODE_")
                if (event.action == KeyEvent.ACTION_DOWN && MediaButtonLog.inBluetoothGrace(
                                now, bluetoothConnectedAtMs, PlaybackPreferences.getHeadsetBtGraceMs())) {
                    MediaButtonLog.add(System.currentTimeMillis(), key, "ignored (Bluetooth just connected)")
                    return true
                }
                if (event.repeatCount > 0 && PlaybackPreferences.isHeadsetIgnoreRepeats()
                        && (event.keyCode == KeyEvent.KEYCODE_MEDIA_NEXT || event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS)) {
                    MediaButtonLog.add(System.currentTimeMillis(), key, "ignored (key repeat)")
                    return true
                }
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    MediaButtonLog.add(System.currentTimeMillis(), key, "handled")
                }
            }
            if (event == null
                    || !PlaybackPreferences.isHeadsetButtonActionsEnabled()
                    || (event.keyCode != KeyEvent.KEYCODE_HEADSETHOOK && event.keyCode != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    || session.player.mediaItemCount == 0) {
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }
            headsetButtonHandler.handle(session.player, event)
            return true
        }

        /**
         * Handle the repeat toggle and favorite toggle commands sent from the notification buttons.
         */
        override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == COMMAND_TOGGLE_REPEAT) {
                val current = PlayerPreferences.getRepeatMode()
                val next = when (current) {
                    MediaConstants.REPEAT_OFF -> MediaConstants.REPEAT_QUEUE
                    MediaConstants.REPEAT_QUEUE -> MediaConstants.REPEAT_ONE
                    else -> MediaConstants.REPEAT_OFF
                }
                PlayerPreferences.setRepeatMode(next)
                applyRepeatMode(next)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            if (customCommand.customAction == COMMAND_TOGGLE_SHUFFLE) {
                // The SHUFFLE preference listener reshuffles the queue and refreshes the buttons.
                ShufflePreferences.setShuffleEnabled(!ShufflePreferences.isShuffleEnabled())
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            if (customCommand.customAction == COMMAND_SEEK_BACK || customCommand.customAction == COMMAND_SEEK_FORWARD) {
                val p = session.player
                p.seekTo(NotificationButtons.seekTarget(p.currentPosition, p.duration.coerceAtLeast(0L),
                        forward = customCommand.customAction == COMMAND_SEEK_FORWARD))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            if (customCommand.customAction == COMMAND_TOGGLE_FAVORITE) {
                val currentSong = MediaPlaybackManager.getCurrentSong()
                if (currentSong != null) {
                    val newFavoriteState = !currentSong.isFavorite
                    serviceScope.launch(Dispatchers.IO) {
                        audioRepository.setFavorite(currentSong.id, newFavoriteState)
                        // Update the in-memory Audio object so the button reflects the new state
                        // without waiting for the next database read to come through.
                        currentSong.isFavorite = newFavoriteState
                        serviceScope.launch(Dispatchers.Main) {
                            // Notify the active player fragment so its favorite button updates too.
                            MediaPlaybackManager.notifyCurrentSongUpdated()
                            refreshNotificationButtons(newFavoriteState)
                        }
                    }
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            return super.onCustomCommand(session, controller, customCommand, args)
        }

        override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            Log.d(TAG, "onGetLibraryRoot called by: ${browser.packageName}")

            val rootItem = MediaItem.Builder()
                .setMediaId("root")
                .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setIsBrowsable(true)
                            .setIsPlayable(false)
                            .setTitle("MadMax Music Library")
                            .build()
                )
                .build()

            LibraryResult.ofItem(rootItem, params)
        }

        /**
         * Allow clients to browse content (essential for "Play Music" generally)
         */
        override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            Log.d(TAG, "onGetChildren called for parentId: $parentId, page: $page, pageSize: $pageSize")

            when (parentId) {
                "root" -> {
                    // Use the cached list that Room keeps fresh via a Flow — no blocking DB call
                    // needed here, and no risk of an outdated list after a library rescan.
                    val songs = cachedSongList.ifEmpty {
                        // Cache hasn't populated yet on the very first call — fetch once as fallback.
                        audioRepository.getAllAudioList()
                    }

                    // Convert Audio models to MediaItems
                    val mediaItems = songs.map { audio ->
                        MediaItem.Builder()
                            .setMediaId(audio.id.toString())
                            .setAudioSource(audio)
                            .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(audio.getProperTitle())
                                        .setArtist(audio.getProperArtists())
                                        .setAlbumTitle(audio.getProperAlbum())
                                        .setIsBrowsable(false) // Songs are leaves, not folders
                                        .setIsPlayable(true)
                                        .build()
                            )
                            .build()
                    }

                    // Handle pagination
                    val startIndex = page * pageSize
                    val endIndex = minOf(startIndex + pageSize, mediaItems.size)
                    val paginatedItems = if (startIndex < mediaItems.size) {
                        mediaItems.subList(startIndex, endIndex)
                    } else {
                        emptyList()
                    }

                    Log.d(TAG, "Returning ${paginatedItems.size} items out of ${mediaItems.size} total")
                    LibraryResult.ofItemList(ImmutableList.copyOf(paginatedItems), params)
                }
                else -> {
                    // Unknown parent ID
                    Log.w(TAG, "Unknown parent ID: $parentId")
                    LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                }
            }
        }

        /**
         * Handle "Play [Song Name]" commands from Assistant (Search Intent)
         */
        override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = serviceScope.future {
            Log.d(TAG, "onAddMediaItems called with ${mediaItems.size} items")

            val updatedMediaItems = mediaItems.mapNotNull { mediaItem ->
                // If the mediaItem comes from a search query, it often lacks a URI
                if (mediaItem.requestMetadata.searchQuery != null) {
                    val query = mediaItem.requestMetadata.searchQuery!!
                    Log.d(TAG, "Assistant requested search for: $query")

                    // Search for the song in the AudioRepository
                    // Try title search first, then artist search
                    val titleResults = audioRepository.searchByTitle(query)
                    val artistResults = audioRepository.searchByArtist(query)
                    val audio = titleResults.firstOrNull() ?: artistResults.firstOrNull()

                    if (audio != null) {
                        Log.d(TAG, "Found audio: ${audio.title} by ${audio.artist}")
                        // Return the fully populated MediaItem with URI
                        MediaItem.Builder()
                            .setMediaId(audio.id.toString())
                            .setAudioSource(audio)
                            .setMediaMetadata(
                                    MediaMetadata.Builder()
                                        .setTitle(audio.getProperTitle())
                                        .setArtist(audio.getProperArtists())
                                        .setAlbumTitle(audio.getProperAlbum())
                                        .setIsPlayable(true)
                                        .build()
                            )
                            .build()
                    } else {
                        Log.w(TAG, "No audio found for query: $query")
                        null
                    }
                } else if (mediaItem.localConfiguration != null) {
                    // Already has a URI, return as-is
                    mediaItem
                } else {
                    // Try to resolve by media ID
                    val mediaId = mediaItem.mediaId
                    if (mediaId.isNotEmpty()) {
                        val audioId = mediaId.toLongOrNull()
                        if (audioId != null) {
                            // Get audio by ID from database
                            val query = "SELECT * FROM audio WHERE id = ?"
                            val args = arrayOf<Any>(audioId)
                            val results = audioRepository.executeRawQuery(query, args)
                            val audio = results.firstOrNull()

                            if (audio != null) {
                                Log.d(TAG, "Resolved media ID $mediaId to audio: ${audio.title}")
                                MediaItem.Builder()
                                    .setMediaId(audio.id.toString())
                                    .setAudioSource(audio)
                                    .setMediaMetadata(
                                            MediaMetadata.Builder()
                                                .setTitle(audio.getProperTitle())
                                                .setArtist(audio.getProperArtists())
                                                .setAlbumTitle(audio.getProperAlbum())
                                                .setIsPlayable(true)
                                                .build()
                                    )
                                    .build()
                            } else {
                                Log.w(TAG, "No audio found for media ID: $mediaId")
                                null
                            }
                        } else {
                            Log.w(TAG, "Invalid media ID format: $mediaId")
                            null
                        }
                    } else {
                        Log.w(TAG, "MediaItem has no URI, search query, or valid media ID")
                        null
                    }
                }
            }.toMutableList()

            Log.d(TAG, "Resolved ${updatedMediaItems.size} media items")
            updatedMediaItems
        }

        /**
         * Restores the last-known playback queue and position when the system starts this
         * service without an active player state — e.g. a media button event (Bluetooth
         * play/pause, headset button, or a resumption request from the system/Android Auto)
         * arriving while the app process is dead.
         *
         * Without this override, [Context.startForegroundService] is invoked by
         * [androidx.media3.session.MediaButtonReceiver] but the player never receives any
         * media items to play. Since nothing ever starts playing, [MediaSessionService]
         * never promotes the service to the foreground via [Service.startForeground], and
         * the framework kills the app with a
         * `ForegroundServiceDidNotStartInTimeException` a few seconds later.
         *
         * By returning the previously saved queue here, media3 automatically sets it on the
         * player and calls play(), which lets the service post its notification and call
         * startForeground() in time.
         */
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            Log.d(TAG, "onPlaybackResumption requested by: ${controller.packageName}")

            val db = AudioDatabase.getInstance(applicationContext)
            val state = PlaybackStateManager.fetchPlaybackState(db)
            val restoredSongs = PlaybackStateManager.getAudiosFromQueueIDs(db)

            if (restoredSongs.isNullOrEmpty()) {
                Log.w(TAG, "onPlaybackResumption: no saved queue found; nothing to resume.")
                return@future MediaSession.MediaItemsWithStartPosition(
                        emptyList(), C.INDEX_UNSET, C.TIME_UNSET
                )
            }

            val savedIndex = (state?.index ?: 0).coerceIn(0, restoredSongs.size - 1)
            val savedPositionMs = (state?.position ?: 0L).coerceAtLeast(0L)

            // Keep MediaPlaybackManager's in-memory state in sync so the widget, notification
            // favorite/repeat buttons, and stat recording all reflect the resumed queue —
            // mediaController is null at this point so this call only updates local state.
            withContext(Dispatchers.Main) {
                MediaPlaybackManager.setSongs(
                        restoredSongs, savedIndex, savedPositionMs, autoPlay = false, isRestore = true
                )
                state?.activeQueueId?.let { MediaPlaybackManager.setActiveQueueId(it) }
            }

            val mediaItems = restoredSongs.map { audio: Audio ->
                MediaItem.Builder()
                    .setMediaId(audio.id.toString())
                    .setAudioSource(audio)
                    .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(audio.getProperTitle())
                                .setArtist(audio.getProperArtists())
                                .setAlbumTitle(audio.getProperAlbum())
                                .setIsPlayable(true)
                                .build()
                    )
                    .build()
            }

            Log.d(
                    TAG, "onPlaybackResumption: restoring ${mediaItems.size} items, " +
                    "startIndex=$savedIndex, startPositionMs=$savedPositionMs"
            )

            MediaSession.MediaItemsWithStartPosition(mediaItems, savedIndex, savedPositionMs)
        }
    }

    companion object {
        private const val TAG = "MadMaxPlayerService"
        private const val REPLAY_GAIN_CACHE_LIMIT = 512

        /** How often the position is checked while waiting for the "count as played" point. */
        private const val PLAY_COUNT_POLL_MS = 500L

        /** Format labels (from [mimeTypeToFormatString]) treated as lossless for the fidelity score. */
        private val LOSSLESS_FORMATS = setOf("FLAC", "ALAC", "WAV", "AIFF", "AIFC", "APE", "WAVPACK", "WV", "TTA", "TAK", "DSD", "DSF", "DFF", "PCM", "RAW")
        private const val GAP_DURATION_MS = 800L // Duration of silence gap when gapless playback is disabled

        /**
         * Fraction of a song's duration that must have elapsed before a transition is NOT
         * counted as a skip. Songs navigated away from before this threshold increment
         * the skip counter in the song statistics database.
         */
        private const val SKIP_THRESHOLD = 0.30

        /**
         * Cooldown window in milliseconds that coalesces rapid-fire [buildAndPushSnapshot]
         * calls during a song transition. Up to 6 callbacks (decoder init, format change,
         * item transition, state ready, playing changed, snapshot pulse) can fire within
         * ~200ms of each other. This debounce ensures only the last call in a burst
         * produces a snapshot, reducing duplicate pipeline updates from 6 to 1.
         */
        private const val SNAPSHOT_DEBOUNCE_MS = 200L

        /** A changed output setting reopens the stream; Audio Info is read again after this. */
        private const val SETTING_REOPEN_REFRESH_MS = 1500L

        /** Custom session command sent when the user taps the repeat button in the notification. */
        const val COMMAND_TOGGLE_REPEAT = "com.madmax.player.TOGGLE_REPEAT"

        /** Custom session command sent when the user taps the favorite button in the notification. */
        const val COMMAND_TOGGLE_FAVORITE = "com.madmax.player.TOGGLE_FAVORITE"

        /** Custom session commands for the optional notification buttons. */
        const val COMMAND_TOGGLE_SHUFFLE = "com.madmax.player.TOGGLE_SHUFFLE"
        const val COMMAND_SEEK_BACK = "com.madmax.player.SEEK_BACK"
        const val COMMAND_SEEK_FORWARD = "com.madmax.player.SEEK_FORWARD"
    }

    /** Reverb mix (the Effects tab's Reverb). */
    private fun ambienceMix(): Float = EqualizerPreferences.getReverbMix()

    /** The Effects tab's effects that are on, for Audio Info's DSP step ("Clarity 40%"). */
    private fun soundEffectLabels(): List<String> = buildList {
        if (EffectsPreferences.isClarityEnabled()) add("Clarity ${EffectsPreferences.getClarityAmount()}%")
        val reverb = (EqualizerPreferences.getReverbMix() * 100f).roundToInt()
        if (reverb > 0) add("Reverb $reverb%")
        if (EffectsPreferences.isSpatialEnabled()) add("Spatial Audio ${EffectsPreferences.getSpatialAmount()}%")
        if (EffectsPreferences.isLevelerEnabled()) add("Volume Leveler ${EffectsPreferences.getLevelerAmount()}%")
        if (EffectsPreferences.isBassEnhanceEnabled()) add("Bass Enhance ${EffectsPreferences.getBassEnhanceAmount()}%")
        com.madmax.player.core.dsp.MusicalBalance.summary(
                EffectsPreferences.getMusicalBeatDb(),
                EffectsPreferences.getMusicalBassDb(),
                EffectsPreferences.getMusicalHarmonyDb(),
                EffectsPreferences.getMusicalMelodyDb()
        )?.let { add(it) }
    }
}