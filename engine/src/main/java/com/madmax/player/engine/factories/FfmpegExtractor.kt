package com.madmax.player.engine.factories

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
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
import com.madmax.player.core.ffmpeg.FfmpegFormats
import com.madmax.player.engine.dsd.DsdPcmDecimator
import com.madmax.player.engine.ffmpeg.FfmpegDemuxer
import com.madmax.player.preferences.AudioPreferences
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 extractor for the formats in [FfmpegFormats] (Monkey's Audio, WMA, TAK, WavPack,
 * Musepack, TTA, DSF, DSDIFF). FFmpeg reads and decodes the file; this extractor outputs the
 * decoded PCM as "audio/raw", so Media3 passes it straight to MadMax's normal audio path.
 *
 * FFmpeg reads the file through its own file descriptor so it can seek freely. Media3's own
 * input is skipped forward in step with what FFmpeg has read: Media3 decides when to pause
 * loading from how far that input has advanced, and without this it would decode the whole
 * file into memory at once.
 */
@UnstableApi
class FfmpegExtractor(private val context: Context, private val uri: Uri) : Extractor {

    private lateinit var extractorOutput: ExtractorOutput
    private var trackOutput: TrackOutput? = null
    private var demuxer: FfmpegDemuxer? = null

    private val buffer = ByteArray(OUTPUT_BUFFER_BYTES)
    private val sampleData = ParsableByteArray()

    /** Set for DSD, which FFmpeg decodes to DSD rate / 8; brings it down to 88.2/176.4 kHz. */
    private var decimator: DsdPcmDecimator? = null
    private var decimateIn = FloatArray(0)
    private var decimateOut = FloatArray(0)
    private val decimatedBytes = ByteArray(OUTPUT_BUFFER_BYTES)

    /** Media3 input position that corresponds to [nativeBase] bytes read by FFmpeg. */
    private var inputBase = 0L
    private var nativeBase = 0L
    private var inputExhausted = false

    override fun sniff(input: ExtractorInput): Boolean {
        val header = ByteArray(FfmpegFormats.HEADER_BYTES)
        if (!input.peekFully(header, 0, header.size, true)) return false
        val tagSize = FfmpegFormats.id3v2Size(header)
        if (tagSize < 0 || tagSize > MAX_ID3_BYTES) return false
        if (tagSize > 0) {
            input.resetPeekPosition()
            if (!input.advancePeekPosition(tagSize, true)) return false
            if (!input.peekFully(header, 0, header.size, true)) return false
        }
        return FfmpegFormats.detect(header) != null
    }

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        val d = demuxer ?: open(input)
        val track = trackOutput ?: throw IllegalStateException("No track")

        val n = d.read(buffer)
        when {
            n > 0 -> {
                val dec = decimator
                val bytes = if (dec != null) decimate(dec, n) else n
                if (bytes > 0) {
                    sampleData.reset(if (dec != null) decimatedBytes else buffer, bytes)
                    track.sampleData(sampleData, bytes)
                    track.sampleMetadata(d.lastPtsUs, C.BUFFER_FLAG_KEY_FRAME, bytes, 0, null)
                }
            }
            n == FfmpegDemuxer.RESULT_END -> return Extractor.RESULT_END_OF_INPUT
            n < 0 -> throw ParserException.createForMalformedContainer(
                    "FFmpeg: " + FfmpegDemuxer.lastError(), null)
        }
        followNativeReads(input, d)
        return Extractor.RESULT_CONTINUE
    }

    override fun seek(position: Long, timeUs: Long) {
        val d = demuxer ?: return
        if (!d.seek(timeUs)) Log.w(TAG, "Seek to $timeUs us failed: ${FfmpegDemuxer.lastError()}")
        decimator?.reset()
        inputBase = position
        nativeBase = d.bytesRead
        inputExhausted = false
    }

    override fun release() {
        demuxer?.close()
        demuxer = null
    }

    private fun open(input: ExtractorInput): FfmpegDemuxer {
        val d = try {
            openFileDescriptor().use { FfmpegDemuxer.open(it.fd) }
        } catch (e: IOException) {
            throw ParserException.createForMalformedContainer("FFmpeg: ${e.message}", e)
        }
        demuxer = d

        val encoding = when (d.kind) {
            FfmpegDemuxer.KIND_S16 -> C.ENCODING_PCM_16BIT
            FfmpegDemuxer.KIND_S24 -> C.ENCODING_PCM_24BIT
            FfmpegDemuxer.KIND_S32 -> C.ENCODING_PCM_32BIT
            else -> C.ENCODING_PCM_FLOAT
        }
        // DSD decodes to float at DSD rate / 8 (352.8 kHz and up); bring it down to the DSD-to-PCM
        // rate so DSD256/512 play at all and DSD64 does not run the pipeline at 352.8 kHz.
        val isDsd = d.formatAndCodec.substringAfter('/').startsWith("dsd_")
        val factor = if (isDsd && encoding == C.ENCODING_PCM_FLOAT) {
            DsdPcmDecimator.factorFor(d.sampleRate, AudioPreferences.getDsdPcmRate())
        } else {
            1
        }
        decimator = if (factor > 1) DsdPcmDecimator(d.channelCount, factor) else null
        val outputRate = d.sampleRate / factor

        val bitrateBps = FfmpegFormats.estimateAverageBitrateBps(d.fileSize, d.durationUs)
        val formatBuilder = Format.Builder()
                .setContainerMimeType(FfmpegFormats.mimeTypeForDemuxer(d.formatAndCodec.substringBefore('/')))
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setChannelCount(d.channelCount)
                .setSampleRate(outputRate)
                .setPcmEncoding(encoding)
                .setMaxInputSize(OUTPUT_BUFFER_BYTES)
        if (bitrateBps > 0) formatBuilder.setAverageBitrate(bitrateBps)
        val format = formatBuilder.build()

        val track = extractorOutput.track(0, C.TRACK_TYPE_AUDIO)
        track.format(format)
        trackOutput = track
        extractorOutput.seekMap(seekMapFor(d))
        extractorOutput.endTracks()

        inputBase = input.position
        nativeBase = d.bytesRead
        Log.i(TAG, "${d.formatAndCodec}: ${d.channelCount} ch, ${d.sampleRate} Hz, " +
                "kind ${d.kind} (${d.bitsPerRawSample} bits), ${d.durationUs} us" +
                if (factor > 1) ", DSD to PCM ${outputRate} Hz (÷$factor)" else "")
        return d
    }

    /**
     * Runs the [n] float bytes in [buffer] through [dec] into [decimatedBytes].
     * @return bytes written.
     */
    private fun decimate(dec: DsdPcmDecimator, n: Int): Int {
        val channels = dec.channels
        val frames = n / 4 / channels
        val samples = frames * channels
        if (decimateIn.size < samples) decimateIn = FloatArray(samples)
        val outSamples = dec.maxOutputFrames(frames) * channels
        if (decimateOut.size < outSamples) decimateOut = FloatArray(outSamples)
        ByteBuffer.wrap(buffer, 0, samples * 4).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(decimateIn, 0, samples)
        val outFrames = dec.process(decimateIn, frames, decimateOut)
        val bytes = outFrames * channels * 4
        ByteBuffer.wrap(decimatedBytes, 0, bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(decimateOut, 0, outFrames * channels)
        return bytes
    }

    private fun openFileDescriptor(): ParcelFileDescriptor {
        return when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT ->
                context.contentResolver.openFileDescriptor(uri, "r")
                        ?: throw FileNotFoundException("No file descriptor for $uri")
            ContentResolver.SCHEME_FILE, null -> {
                val path = uri.path ?: throw FileNotFoundException("No path in $uri")
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            }
            else -> throw FileNotFoundException("Unsupported location for the FFmpeg demuxer: $uri")
        }
    }

    private fun seekMapFor(d: FfmpegDemuxer): SeekMap {
        val durationUs = d.durationUs
        if (durationUs <= 0) return SeekMap.Unseekable(C.TIME_UNSET)
        val fileSize = d.fileSize
        return object : SeekMap {
            override fun isSeekable(): Boolean = true
            override fun getDurationUs(): Long = durationUs
            override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
                val t = timeUs.coerceIn(0, durationUs)
                return SeekMap.SeekPoints(SeekPoint(t, FfmpegFormats.estimateBytePosition(t, durationUs, fileSize)))
            }
        }
    }

    /** Skips Media3's input forward to match the bytes FFmpeg has read (see the class comment). */
    private fun followNativeReads(input: ExtractorInput, d: FfmpegDemuxer) {
        if (inputExhausted) return
        var toSkip = inputBase + (d.bytesRead - nativeBase) - input.position
        var budget = MAX_SKIP_PER_READ
        while (toSkip > 0 && budget > 0) {
            val step = minOf(toSkip, budget.toLong()).toInt()
            val skipped = input.skip(step)
            if (skipped == C.RESULT_END_OF_INPUT) {
                inputExhausted = true
                return
            }
            toSkip -= skipped
            budget -= skipped
        }
    }

    companion object {
        private const val TAG = "FfmpegExtractor"

        /** Largest PCM block handed to Media3 at once (still over 20 ms for 8-channel float at 384 kHz). */
        private const val OUTPUT_BUFFER_BYTES = 256 * 1024

        /** ID3v2 tags in front of the audio larger than this are not sniffed past (cover art). */
        private const val MAX_ID3_BYTES = 8 * 1024 * 1024

        private const val MAX_SKIP_PER_READ = 1024 * 1024
    }
}
