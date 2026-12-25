package com.madmax.player.engine.extractors

import androidx.media3.common.C
import androidx.media3.common.Format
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
import com.madmax.player.engine.dsd.DopRoute
import com.madmax.player.engine.dsd.DopStreamReader
import com.madmax.player.engine.dsd.DsdPcmStreamReader
import com.madmax.player.engine.dsd.DsdUnitReader
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.engine.dsd.DsdFormat
import com.madmax.player.engine.dsd.DsdStreamInfo

/**
 * Plays uncompressed DSF and DSDIFF files, without FFmpeg, in one of two ways decided when the
 * file is opened:
 *  - DoP, when [DopRoute] allows it right now: the DSD bits are packed, untouched, into 24-bit PCM
 *    at the DSD rate / 16 for a DSD DAC on MadMax's USB driver. Once playing, the mixer keeps
 *    checking and silences DoP rather than let it reach an output that would turn it into noise.
 *  - Otherwise PCM, converted by MadMax's own DSD to PCM converter ([DsdPcmStreamReader]) at the
 *    DSD to PCM rate setting.
 *
 * DST-compressed DSDIFF is left to the next extractor (FFmpeg).
 */
@UnstableApi
class DsdExtractor : Extractor {

    private lateinit var extractorOutput: ExtractorOutput
    private var trackOutput: TrackOutput? = null
    private var info: DsdStreamInfo? = null
    private var reader: DsdUnitReader? = null

    /** Decided in [sniff]: DoP, or PCM by MadMax's converter. */
    private var asDop = false

    private var raw = ByteArray(0)
    private var rawFill = 0
    private var out = ByteArray(0)
    private val sampleData = ParsableByteArray()

    /** Bytes into the sound data where the unit being filled starts. */
    private var dataPosition = 0L

    /** Set after a seek to the start of the file: skip the header again before reading. */
    private var skipToData = false

    override fun sniff(input: ExtractorInput): Boolean {
        val header = peekHeader(input) ?: return false
        asDop = DopRoute.isWanted() && DopRoute.whyNotDop(header) == null
        return true
    }

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val stream = info ?: return open(input)
        val r = reader ?: throw IllegalStateException("No reader")
        val track = trackOutput ?: throw IllegalStateException("No track")

        if (skipToData) {
            val toSkip = stream.dataOffset - input.position
            if (toSkip > 0) input.skipFully(toSkip.toInt())
            skipToData = false
            dataPosition = 0
            rawFill = 0
            r.reset()
        }

        val remaining = r.dataBytes - dataPosition
        if (remaining <= 0) return Extractor.RESULT_END_OF_INPUT
        val want = minOf(r.unitBytes.toLong(), remaining).toInt()
        val got = input.read(raw, rawFill, want - rawFill)
        if (got == C.RESULT_END_OF_INPUT) {
            if (rawFill > 0) emit(track, r, rawFill)
            return Extractor.RESULT_END_OF_INPUT
        }
        rawFill += got
        if (rawFill < want) return Extractor.RESULT_CONTINUE
        emit(track, r, want)
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        val stream = info ?: return
        rawFill = 0
        reader?.reset()
        if (position < stream.dataOffset) {
            skipToData = true
        } else {
            skipToData = false
            dataPosition = position - stream.dataOffset
        }
    }

    override fun release() {}

    private fun emit(track: TrackOutput, r: DsdUnitReader, length: Int) {
        val n = r.pack(raw, length, dataPosition, out)
        if (n > 0) {
            sampleData.reset(out, n)
            track.sampleData(sampleData, n)
            track.sampleMetadata(r.timeUsAt(dataPosition), C.BUFFER_FLAG_KEY_FRAME, n, 0, null)
        }
        dataPosition += length
        rawFill = 0
    }

    private fun open(input: ExtractorInput): Int {
        val stream = peekHeader(input)
                ?: throw ParserException.createForMalformedContainer("Not a DSF/DSDIFF file", null)
        input.resetPeekPosition()
        val dop = asDop
        val pcm = if (dop) null else DsdPcmStreamReader(stream, AudioPreferences.getDsdPcmRate())
        val r: DsdUnitReader = pcm ?: DopStreamReader(stream)
        info = stream
        reader = r
        raw = ByteArray(r.unitBytes)
        out = ByteArray(r.maxOutputBytes)
        if (pcm != null) DopRoute.recordPcm(stream, pcm.outputRate)

        val format = Format.Builder()
                .setContainerMimeType(if (stream.container == "DSF") MIME_DSF else MIME_DFF)
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setCodecs(if (dop) CODECS_DOP else CODECS_DSD_PCM)
                .setPcmEncoding(if (dop) C.ENCODING_PCM_24BIT else C.ENCODING_PCM_FLOAT)
                .setSampleRate(pcm?.outputRate ?: stream.dopPcmRate)
                .setChannelCount(stream.channels)
                .setAverageBitrate(stream.dsdRate * stream.channels)
                .setMaxInputSize(r.maxOutputBytes)
                .build()
        val track = extractorOutput.track(0, C.TRACK_TYPE_AUDIO)
        track.format(format)
        trackOutput = track
        extractorOutput.seekMap(seekMapFor(stream, r))
        extractorOutput.endTracks()

        skipToData = true
        return Extractor.RESULT_CONTINUE
    }

    private fun seekMapFor(stream: DsdStreamInfo, r: DsdUnitReader): SeekMap {
        val durationUs = r.durationUs
        if (durationUs <= 0) return SeekMap.Unseekable(C.TIME_UNSET)
        return object : SeekMap {
            override fun isSeekable(): Boolean = true
            override fun getDurationUs(): Long = durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val p = r.seekPosition(timeUs.coerceIn(0, durationUs))
                return SeekMap.SeekPoints(SeekPoint(r.timeUsAt(p), stream.dataOffset + p))
            }
        }
    }

    /** Parses the header from peeked bytes, or null when this is not an uncompressed DSD file. */
    private fun peekHeader(input: ExtractorInput): DsdStreamInfo? {
        val buf = ByteArray(HEADER_BYTES)
        // Check the magic first so sniffing every other file stays cheap.
        if (!input.peekFully(buf, 0, 4, true)) return null
        val magic = String(buf, 0, 4, Charsets.ISO_8859_1)
        if (magic != "DSD " && magic != "FRM8") return null
        var n = 4
        while (n < buf.size) {
            val r = input.peek(buf, n, buf.size - n)
            if (r == C.RESULT_END_OF_INPUT) break
            n += r
        }
        if (n < 16) return null
        val header = buf.copyOf(n)
        return try {
            when (magic) {
                "DSD " -> DsdFormat.parseDsf(header)
                "FRM8" -> DsdFormat.parseDff(header)
                else -> null
            }
        } catch (e: DsdFormat.DsdFormatException) {
            null
        }
    }

    companion object {
        /** Format.codecs of a DoP track, so Audio Info can tell it from PCM. */
        const val CODECS_DOP = "dop"

        /** Format.codecs of DSD converted to PCM by MadMax's converter. */
        const val CODECS_DSD_PCM = "dsd-madmax"

        private const val MIME_DSF = "audio/x-dsf"
        private const val MIME_DFF = "audio/x-dff"

        /** Enough for the DSF header and for DSDIFF files with comment or ID3 chunks before the data. */
        private const val HEADER_BYTES = 64 * 1024
    }
}
