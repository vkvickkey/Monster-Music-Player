package com.madmax.player.engine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Playback speed and pitch on float audio, for every output. Media3's own speed stage lives in
 * the AudioTrack sink's processor chain, which never runs on MadMax's native outputs (AAudio,
 * Oboe, OpenSL ES, USB) or on float AudioTrack output, so speed used to change nothing there.
 * This runs Media3's Sonic time-stretcher (float-capable) inside MadMax's own sink instead.
 *
 * Called on the mixer thread only. At speed and pitch 1 it does nothing ([PASSTHROUGH]).
 */
class SpeedStage {

    companion object {
        /** [process] result meaning "unchanged, use the input as it is". */
        const val PASSTHROUGH = -1
    }

    @Volatile private var wantSpeed = 1f
    @Volatile private var wantPitch = 1f

    private val sonic = SonicAudioProcessor()
    private var speed = 1f
    private var pitch = 1f
    private var rate = 0
    private var channels = 0
    private var active = false
    private var input: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    /** Float view of [input], made once per (re)allocation instead of once per call. */
    private var inputFloats: FloatBuffer = input.asFloatBuffer()

    /** The time-stretched samples of the last [process] call. */
    var output: FloatArray = FloatArray(0)
        private set

    fun setParameters(speed: Float, pitch: Float) {
        wantSpeed = speed
        wantPitch = pitch
    }

    /** Drops what Sonic holds (seek, flush, route change). */
    fun flush() {
        if (active) sonic.flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    /**
     * Stretches [count] interleaved samples. Returns how many samples are now in [output]
     * (it can be 0 while Sonic fills up), or [PASSTHROUGH] when nothing needs to change.
     */
    fun process(samples: FloatArray, count: Int, channels: Int, rate: Int): Int {
        if (wantSpeed != speed || wantPitch != pitch || rate != this.rate || channels != this.channels) {
            reconfigure(rate, channels)
        }
        if (!active || count <= 0) return PASSTHROUGH

        val bytes = count * 4
        if (input.capacity() < bytes) {
            input = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            inputFloats = input.asFloatBuffer()
        }
        input.clear()
        inputFloats.clear()
        inputFloats.put(samples, 0, count)
        input.limit(bytes)
        sonic.queueInput(input)

        // Absolute reads: no FloatBuffer view of Sonic's buffer per call.
        val out = sonic.getOutput()
        out.order(ByteOrder.nativeOrder())
        val start = out.position()
        val n = out.remaining() / 4
        if (output.size < n) output = FloatArray(n)
        val o = output
        for (i in 0 until n) o[i] = out.getFloat(start + i * 4)
        out.position(out.limit())
        return n
    }

    private fun reconfigure(rate: Int, channels: Int) {
        speed = wantSpeed
        pitch = wantPitch
        this.rate = rate
        this.channels = channels
        sonic.setSpeed(speed)
        sonic.setPitch(pitch)
        active = try {
            sonic.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_FLOAT))
            sonic.flush(AudioProcessor.StreamMetadata.DEFAULT)
            sonic.isActive
        } catch (e: AudioProcessor.UnhandledAudioFormatException) {
            false
        }
    }
}
