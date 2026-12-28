package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.manager.SharedPreferences

/**
 * Saved settings for the native sound effects: Spatial Audio, Bass Enhance, Clarity,
 * Loudness and Volume Leveler. Every strength-like value is stored as an Int so it maps
 * straight onto a slider; the engine side converts to its own ranges.
 */
object EffectsPreferences {

    const val SPATIAL_ENABLED = "effects_spatial_enabled"
    const val SPATIAL_AMOUNT = "effects_spatial_amount"
    const val SPATIAL_ROOM_SIZE = "effects_spatial_room_size"

    const val BASS_ENHANCE_ENABLED = "effects_bass_enhance_enabled"
    const val BASS_ENHANCE_AMOUNT = "effects_bass_enhance_amount"
    const val BASS_ENHANCE_CUTOFF = "effects_bass_enhance_cutoff"

    const val CLARITY_ENABLED = "effects_clarity_enabled"
    const val CLARITY_AMOUNT = "effects_clarity_amount"

    const val LOUDNESS_ENABLED = "effects_loudness_enabled"
    const val LOUDNESS_LEVEL = "effects_loudness_level"

    const val LEVELER_ENABLED = "effects_leveler_enabled"
    const val LEVELER_AMOUNT = "effects_leveler_amount"
    const val LEVELER_TARGET = "effects_leveler_target"

    // 4-band Musical Balance (dB, -12..+12; all 0 = exact bypass)
    const val MB_BEAT_DB = "effects_mb_beat_db"
    const val MB_BASS_DB = "effects_mb_bass_db"
    const val MB_HARMONY_DB = "effects_mb_harmony_db"
    const val MB_MELODY_DB = "effects_mb_melody_db"

    // --------------------------------------------------------------------------------------------- //

    /** Percent sliders: 0..100. */
    const val AMOUNT_MIN = 0
    const val AMOUNT_MAX = 100

    /** Bass Enhance cutoff in Hz. */
    const val BASS_CUTOFF_MIN = 60
    const val BASS_CUTOFF_MAX = 150

    /** Volume Leveler target RMS level in dBFS. */
    const val LEVELER_TARGET_MIN = -30
    const val LEVELER_TARGET_MAX = -10

    const val DEFAULT_SPATIAL_AMOUNT = 50
    const val DEFAULT_SPATIAL_ROOM_SIZE = 40
    const val DEFAULT_BASS_ENHANCE_AMOUNT = 50
    const val DEFAULT_BASS_ENHANCE_CUTOFF = 85
    const val DEFAULT_CLARITY_AMOUNT = 40
    const val DEFAULT_LOUDNESS_LEVEL = 60
    const val DEFAULT_LEVELER_AMOUNT = 50
    const val DEFAULT_LEVELER_TARGET = -18

    /** Reverb mix brought back by [setReverbOn] the first time (25 %). */
    const val DEFAULT_REVERB_MIX = 0.25f

    /** The reverb mix before the Effects tab's switch turned it off, for turning it on again. */
    private const val REVERB_LAST = "effects_reverb_last"

    /** Every key in this object, so listeners can cheaply ignore unrelated changes. */
    val ALL_KEYS: Set<String> = setOf(
            SPATIAL_ENABLED, SPATIAL_AMOUNT, SPATIAL_ROOM_SIZE,
            BASS_ENHANCE_ENABLED, BASS_ENHANCE_AMOUNT, BASS_ENHANCE_CUTOFF,
            CLARITY_ENABLED, CLARITY_AMOUNT,
            LOUDNESS_ENABLED, LOUDNESS_LEVEL,
            LEVELER_ENABLED, LEVELER_AMOUNT, LEVELER_TARGET,
            MB_BEAT_DB, MB_BASS_DB, MB_HARMONY_DB, MB_MELODY_DB
    )

    // --------------------------------------------------------------------------------------------- //

    /** The reverb runs when its mix is above 0. */
    fun isReverbOn(): Boolean = EqualizerPreferences.getReverbMix() > 0f

    /** Off keeps the mix for later; on brings it back ([DEFAULT_REVERB_MIX] the first time). */
    fun setReverbOn(on: Boolean) {
        val prefs = SharedPreferences.getSharedPreferences()
        val mix = EqualizerPreferences.getReverbMix()
        if (on) {
            if (mix <= 0f) EqualizerPreferences.setReverbMix(prefs.getFloat(REVERB_LAST, DEFAULT_REVERB_MIX).coerceIn(0.01f, 1f))
        } else if (mix > 0f) {
            prefs.edit { putFloat(REVERB_LAST, mix) }
            EqualizerPreferences.setReverbMix(0f)
        }
    }

    /** Turns the five effects of the Effects tab off (their amounts are kept); the EQ stays. */
    fun allOff() {
        setClarityEnabled(false)
        setSpatialEnabled(false)
        setReverbOn(false)
        setLevelerEnabled(false)
        setBassEnhanceEnabled(false)
        setLoudnessEnabled(false)
        resetMusicalBalance()
    }

    /** Resets all four Musical Balance sliders to 0 dB (exact bypass). */
    fun resetMusicalBalance() {
        SharedPreferences.getSharedPreferences().edit {
            putInt(MB_BEAT_DB, 0)
            putInt(MB_BASS_DB, 0)
            putInt(MB_HARMONY_DB, 0)
            putInt(MB_MELODY_DB, 0)
        }
    }

    fun getMusicalBeatDb(): Int =
        SharedPreferences.getSharedPreferences().getInt(MB_BEAT_DB, 0).coerceIn(-12, 12)

    fun setMusicalBeatDb(db: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MB_BEAT_DB, db.coerceIn(-12, 12)) }
    }

    fun getMusicalBassDb(): Int =
        SharedPreferences.getSharedPreferences().getInt(MB_BASS_DB, 0).coerceIn(-12, 12)

    fun setMusicalBassDb(db: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MB_BASS_DB, db.coerceIn(-12, 12)) }
    }

    fun getMusicalHarmonyDb(): Int =
        SharedPreferences.getSharedPreferences().getInt(MB_HARMONY_DB, 0).coerceIn(-12, 12)

    fun setMusicalHarmonyDb(db: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MB_HARMONY_DB, db.coerceIn(-12, 12)) }
    }

    fun getMusicalMelodyDb(): Int =
        SharedPreferences.getSharedPreferences().getInt(MB_MELODY_DB, 0).coerceIn(-12, 12)

    fun setMusicalMelodyDb(db: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MB_MELODY_DB, db.coerceIn(-12, 12)) }
    }

    // ---- Removal of the old FxSound preset layer ---------------------------------------------- //

    // Old keys: the FxSound master switch and the "fxsound_" bookkeeping. Not settings any more
    // (deleted at start-up), so not `const`: AudioSettingsResetTest lists `const` keys as settings.
    private val OLD_MASTER = "effects_fx_on"
    private val OLD_PREFIX = "fxsound_"
    private val OLD_REVERB_LAST = "fxsound_ambience_last"

    /**
     * Saved presets the old layer added by itself, by the flag that says it did. They stay until
     * the presets screen has deleted them ([removedAddedPresets]).
     */
    private val OLD_ADDED_PRESETS = mapOf(
            "fxsound_60rs_saved" to "FxSound 60 RS",
            "fxsound_my_pc_saved" to "FxSound General (my PC)")

    /**
     * Once, at start-up: removes the stored settings of the old FxSound preset layer. If its
     * master switch was off, the effects it silenced are switched off one by one first, so
     * nobody hears a change. Effect settings themselves are kept.
     */
    fun removeFxSoundSettingsOnce() {
        val prefs = SharedPreferences.getSharedPreferences()
        val old = oldKeysToRemove(prefs.all.keys)
        if (old.isEmpty()) return
        val masterWasOff = !prefs.getBoolean(OLD_MASTER, true)
        val reverbLast = prefs.getFloat(OLD_REVERB_LAST, 0f)
        if (reverbLast > 0f && !prefs.contains(REVERB_LAST)) prefs.edit { putFloat(REVERB_LAST, reverbLast) }
        if (masterWasOff) allOff()
        prefs.edit { old.forEach { remove(it) } }
    }

    /**
     * The old layer's stored keys to delete at start-up: the master switch and every "fxsound_"
     * key, except the flags of the presets it added (the presets screen still needs them).
     */
    fun oldKeysToRemove(stored: Collection<String>): List<String> = stored.filter {
        it == OLD_MASTER || (it.startsWith(OLD_PREFIX) && it !in OLD_ADDED_PRESETS.keys)
    }

    /** Names of the saved presets the old layer added, still to be deleted. */
    fun addedPresetsToRemove(): List<String> {
        val prefs = SharedPreferences.getSharedPreferences()
        return OLD_ADDED_PRESETS.filterKeys { prefs.getBoolean(it, false) }.values.toList()
    }

    /** Called once those presets are deleted. */
    fun removedAddedPresets() {
        SharedPreferences.getSharedPreferences().edit { OLD_ADDED_PRESETS.keys.forEach { remove(it) } }
    }

    // --------------------------------------------------------------------------------------------- //

    fun setSpatialEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SPATIAL_ENABLED, enabled) }
    }

    fun isSpatialEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SPATIAL_ENABLED, false)
    }

    fun setSpatialAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(SPATIAL_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getSpatialAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SPATIAL_AMOUNT, DEFAULT_SPATIAL_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    fun setSpatialRoomSize(size: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(SPATIAL_ROOM_SIZE, size.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getSpatialRoomSize(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SPATIAL_ROOM_SIZE, DEFAULT_SPATIAL_ROOM_SIZE)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setBassEnhanceEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(BASS_ENHANCE_ENABLED, enabled) }
    }

    fun isBassEnhanceEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(BASS_ENHANCE_ENABLED, false)
    }

    fun setBassEnhanceAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(BASS_ENHANCE_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getBassEnhanceAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(BASS_ENHANCE_AMOUNT, DEFAULT_BASS_ENHANCE_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    fun setBassEnhanceCutoff(hz: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(BASS_ENHANCE_CUTOFF, hz.coerceIn(BASS_CUTOFF_MIN, BASS_CUTOFF_MAX))
        }
    }

    fun getBassEnhanceCutoff(): Int {
        return SharedPreferences.getSharedPreferences().getInt(BASS_ENHANCE_CUTOFF, DEFAULT_BASS_ENHANCE_CUTOFF)
            .coerceIn(BASS_CUTOFF_MIN, BASS_CUTOFF_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setClarityEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CLARITY_ENABLED, enabled) }
    }

    fun isClarityEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CLARITY_ENABLED, false)
    }

    fun setClarityAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(CLARITY_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getClarityAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(CLARITY_AMOUNT, DEFAULT_CLARITY_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setLoudnessEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(LOUDNESS_ENABLED, enabled) }
    }

    fun isLoudnessEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(LOUDNESS_ENABLED, false)
    }

    /** Listening level 0..100: lower means quieter listening and more compensation. */
    fun setLoudnessLevel(level: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LOUDNESS_LEVEL, level.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getLoudnessLevel(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LOUDNESS_LEVEL, DEFAULT_LOUDNESS_LEVEL)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setLevelerEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(LEVELER_ENABLED, enabled) }
    }

    fun isLevelerEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(LEVELER_ENABLED, false)
    }

    fun setLevelerAmount(amount: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LEVELER_AMOUNT, amount.coerceIn(AMOUNT_MIN, AMOUNT_MAX))
        }
    }

    fun getLevelerAmount(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LEVELER_AMOUNT, DEFAULT_LEVELER_AMOUNT)
            .coerceIn(AMOUNT_MIN, AMOUNT_MAX)
    }

    /** Target RMS level in dBFS, -30..-10. */
    fun setLevelerTarget(db: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LEVELER_TARGET, db.coerceIn(LEVELER_TARGET_MIN, LEVELER_TARGET_MAX))
        }
    }

    fun getLevelerTarget(): Int {
        return SharedPreferences.getSharedPreferences().getInt(LEVELER_TARGET, DEFAULT_LEVELER_TARGET)
            .coerceIn(LEVELER_TARGET_MIN, LEVELER_TARGET_MAX)
    }
}
