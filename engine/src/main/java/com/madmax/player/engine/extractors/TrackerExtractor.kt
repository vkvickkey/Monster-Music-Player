package com.madmax.player.engine.extractors

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.ParserException
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.madmax.player.core.openmpt.OpenMptNative
import com.madmax.player.core.openmpt.TrackerFormats
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plays tracker modules (MOD, S3M, XM, IT, MPTM and the other [TrackerFormats]) with
 * libopenmpt. A module is a score plus samples, not recorded audio, so the whole file is
 * loaded and libopenmpt renders it into 32-bit float stereo at [TrackerFormats.RENDER_RATE].
 * That PCM then goes through MadMax's normal chain (resampler, DVC, EQ, effects, output) like
 * any decoded song. Seeking asks libopenmpt to jump to the time.
 *
 * Pacing: the file is loaded by peeking, then the input is moved forward through the file in
 * step with the rendered time (every [STEP_US]). With [com.madmax.player.engine.factories.TrackerMediaSourceFactory]
 * checking the buffer on every such step, the player's buffer limit pauses rendering like it
 * does for any file, instead of the whole song being rendered into memory at once.
 *
 * Only offered when [com.madmax.player.core.openmpt.OpenMptSupport.isAvailable].
 */
@UnstableApi
class TrackerExtractor : Extractor {

    private lateinit var extractorOutput: ExtractorOutput
    private var trackOutput: TrackOutput? = null
    private var module: OpenMptNative? = null

    private val floats = FloatArray(BLOCK_FRAMES * 2)
    private val bytes = ByteBuffer.allocate(BLOCK_FRAMES * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
    private val sampleData = ParsableByteArray()

    /** Frames rendered since the start of the song (or the last seek). */
    private var frames = 0L

    private var fileBytes = 0L
    private var durationUs = 0L

    /** Rendered time at the last input step. */
    private var lastStepUs = 0L

    override fun sniff(input: ExtractorInput): Boolean {
        val want = OpenMptNative.probeSize().coerceIn(64, 256 * 1024)
        val header = ByteArray(want)
        var n = 0
        while (n < want) {
            val r = input.peek(header, n, want - n)
            if (r == C.RESULT_END_OF_INPUT) break
            n += r
        }
        if (n == 0) return false
        val length = input.length
        // −1 (more data wanted) only happens for files shorter than a header: not a module.
        return OpenMptNative.probe(header.copyOf(n), if (length > 0) length else n.toLong()) == 1
    }

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val m = module ?: return open(input)
        val track = trackOutput ?: throw IllegalStateException("No track")

        val got = m.read(TrackerFormats.RENDER_RATE, floats, BLOCK_FRAMES)
        if (got <= 0) return Extractor.RESULT_END_OF_INPUT
        bytes.clear()
        for (i in 0 until got * 2) bytes.putFloat(floats[i])
        val size = got * 2 * 4
        sampleData.reset(bytes.array(), size)
        track.sampleData(sampleData, size)
        track.sampleMetadata(timeUs(), C.BUFFER_FLAG_KEY_FRAME, size, 0, null)
        frames += got
        step(input)
        return Extractor.RESULT_CONTINUE
    }

    private fun timeUs(): Long = frames * C.MICROS_PER_SECOND / TrackerFormats.RENDER_RATE

    /** Moves the input to the file position that matches the rendered time (see the class comment). */
    private fun step(input: ExtractorInput) {
        val now = timeUs()
        if (now - lastStepUs < STEP_US) return
        lastStepUs = now
        val target = TrackerFormats.bytePositionAt(now, durationUs, fileBytes)
        val n = target - input.position
        if (n >= MIN_STEP_BYTES) input.skipFully(n.toInt(), true)
    }

    override fun seek(position: Long, timeUs: Long) {
        val m = module ?: return
        val ms = m.seekMs(timeUs / 1000)
        frames = ms * TrackerFormats.RENDER_RATE / 1000
        lastStepUs = timeUs()
    }

    override fun release() {
        module?.close()
        module = null
    }

    /** Reads the whole file, hands it to libopenmpt and announces the PCM track. */
    private fun open(input: ExtractorInput): Int {
        val length = input.length
        if (length > TrackerFormats.MAX_FILE_BYTES) {
            throw ParserException.createForMalformedContainer("Module larger than ${TrackerFormats.MAX_FILE_BYTES} bytes", null)
        }
        // Peeked, not read: the input stays at byte 0 and moves forward with the rendered time.
        input.resetPeekPosition()
        val file = ByteArrayOutputStream(if (length > 0) length.toInt() else 1 shl 20)
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val r = input.peek(chunk, 0, chunk.size)
            if (r == C.RESULT_END_OF_INPUT) break
            file.write(chunk, 0, r)
            if (file.size() > TrackerFormats.MAX_FILE_BYTES) {
                throw ParserException.createForMalformedContainer("Module too large", null)
            }
        }
        val m = OpenMptNative.open(file.toByteArray())
                ?: throw ParserException.createForMalformedContainer("libopenmpt could not open the module", null)
        module = m
        frames = 0
        lastStepUs = 0
        fileBytes = file.size().toLong()
        durationUs = m.durationMs * 1000

        val type = m.metadata("type")
        val comments = ArrayList<Metadata.Entry>()
        m.metadata("title")?.let { comments += VorbisComment("TITLE", it) }
        m.metadata("artist")?.let { comments += VorbisComment("ARTIST", it) }
        val format = Format.Builder()
                .setContainerMimeType(TrackerFormats.MIME_TYPE)
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setCodecs(if (type != null) "${TrackerFormats.CODECS}.$type" else TrackerFormats.CODECS)
                .setLabel(TrackerFormats.label(type, m.metadata("type_long")))
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .setSampleRate(TrackerFormats.RENDER_RATE)
                .setChannelCount(2)
                .setAverageBitrate(TrackerFormats.RENDER_RATE * 2 * 32)
                .setMaxInputSize(BLOCK_FRAMES * 2 * 4)
                .setMetadata(if (comments.isEmpty()) null else Metadata(comments))
                .build()
        val track = extractorOutput.track(0, C.TRACK_TYPE_AUDIO)
        track.format(format)
        trackOutput = track
        extractorOutput.seekMap(seekMapFor(durationUs))
        extractorOutput.endTracks()
        return Extractor.RESULT_CONTINUE
    }

    private fun seekMapFor(durationUs: Long): SeekMap {
        if (durationUs <= 0) return SeekMap.Unseekable(C.TIME_UNSET)
        return object : SeekMap {
            override fun isSeekable(): Boolean = true
            override fun getDurationUs(): Long = durationUs
            // The module is already in memory; the byte position only keeps the pacing in step.
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val t = timeUs.coerceIn(0, durationUs)
                return SeekMap.SeekPoints(SeekPoint(t, TrackerFormats.bytePositionAt(t, durationUs, fileBytes)))
            }
        }
    }

    private companion object {
        /** Frames rendered per read: about 21 ms at 48 kHz. */
        const val BLOCK_FRAMES = 1024

        /** Rendered time between input steps. */
        const val STEP_US = 500_000L

        /** Smallest step; [com.madmax.player.engine.factories.TrackerMediaSourceFactory] checks at 2 bytes. */
        const val MIN_STEP_BYTES = 2L
    }
}
