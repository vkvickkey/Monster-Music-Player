package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInfoLabelsTest {

    private val L = AudioInfoLabels

    @Test
    fun kilohertzDropsATrailingZero() {
        assertEquals("44.1 kHz", L.khz(44100))
        assertEquals("48 kHz", L.khz(48000))
        assertEquals("192 kHz", L.khz(192000))
        assertEquals("—", L.khz(0))
    }

    @Test
    fun eqBandsReadCountRangeAndQ() {
        assertEquals("10 (31 - 16K, Q: 1.50)", L.eqBands(10, 31f, 16000f, 1.5f))
        assertEquals("5 (60 - 14K, Q: 0.90)", L.eqBands(5, 60f, 14000f, 0.9f))
        assertEquals("15 (25 - 1.3K, Q: 2.00)", L.eqBands(15, 25f, 1250f, 2f))
    }

    @Test
    fun eqStateIsOffOrThePresetName() {
        assertEquals("Equ Off", L.eqState(false, "Rock"))
        assertEquals("Rock", L.eqState(true, "Rock"))
        assertEquals("Equ On", L.eqState(true, null))
    }

    @Test
    fun effectsListLimiterStereoAndAlwaysBalance() {
        assertEquals("Limiter, Stereo Expand (40%), Balance (0%)", L.effects(true, 40, 0f))
        assertEquals("Balance (-92%)", L.effects(false, 100, -0.92f))
        assertEquals("Clarity 40%, Spatial Audio 20%, Limiter, Balance (0%)",
                L.effects(true, 100, 0f, listOf("Clarity 40%", "Spatial Audio 20%")))
    }

    @Test
    fun toneShowsBothShelvesOnTheirOwnLinesEvenWhenFlat() {
        assertEquals("Bass 90 Hz, Q: 0.80 (flat)\nTreble 10K, Q: 0.60 (flat)",
                L.tone(0f, 90, 0.8f, 0.01f, 10000, 0.6f))
    }

    @Test
    fun toneShowsFrequencyQAndGainOfEachShelf() {
        assertEquals("Bass 90 Hz, Q: 0.80 (+3.0 dB)\nTreble 10K, Q: 0.60 (-2.5 dB)",
                L.tone(3f, 90, 0.8f, -2.5f, 10000, 0.6f))
        assertEquals("Bass 150 Hz, Q: 0.80 (flat)\nTreble 12K, Q: 0.70 (+1.0 dB)",
                L.tone(0f, 150, 0.8f, 1f, 12000, 0.7f))
    }

    @Test
    fun decibelsCarryASignExceptZero() {
        assertEquals("0.0 dB", L.db(0f))
        assertEquals("+2.5 dB", L.db(2.5f))
        assertEquals("-6.0 dB", L.db(-6f))
    }

    @Test
    fun crossfadeIsNoFadingOrItsLength() {
        assertEquals("No fading", L.crossfade(false, 5000, true))
        assertEquals("Crossfade 5 s", L.crossfade(true, 5000, false))
        assertEquals("Crossfade 2.5 s, manual skips too", L.crossfade(true, 2500, true))
    }

    @Test
    fun volumeControlNamesWhoControlsTheVolume() {
        // DVC's gain still runs before the USB driver.
        assertEquals("DVC, then USB volume", L.volumeControl(dvc = true, bluetooth = false, dvcOnBluetooth = false, usbDirect = true))
        assertEquals("USB DAC volume", L.volumeControl(dvc = false, bluetooth = false, dvcOnBluetooth = false, usbDirect = true))
        assertEquals("No DVC", L.volumeControl(dvc = false, bluetooth = false, dvcOnBluetooth = false, usbDirect = false))
        assertEquals("No DVC (Bluetooth absolute volume)",
                L.volumeControl(dvc = true, bluetooth = true, dvcOnBluetooth = false, usbDirect = false))
        assertEquals("DVC", L.volumeControl(dvc = true, bluetooth = true, dvcOnBluetooth = true, usbDirect = false))
    }

    @Test
    fun volumeControlAddsThePhonesVolumeStepsWhenKnown() {
        assertEquals("No DVC, Volume levels (15)",
                L.volumeControl(dvc = false, bluetooth = false, dvcOnBluetooth = false, usbDirect = false, levels = 15))
        assertEquals("DVC, Volume levels (150)",
                L.volumeControl(dvc = true, bluetooth = false, dvcOnBluetooth = false, usbDirect = false, levels = 150))
        // The DAC's own volume: Android's steps don't describe it.
        assertEquals("USB DAC volume",
                L.volumeControl(dvc = false, bluetooth = false, dvcOnBluetooth = false, usbDirect = true, levels = 15))
    }

    @Test
    fun volumeControlSaysWhenUntouchedOutputSkipsDvc() {
        assertEquals("No DVC (untouched output)",
                L.volumeControl(dvc = true, bluetooth = false, dvcOnBluetooth = false, usbDirect = false, untouched = true))
        assertEquals("USB DAC volume (DVC skipped: untouched output)",
                L.volumeControl(dvc = true, bluetooth = false, dvcOnBluetooth = false, usbDirect = true, untouched = true))
    }

    @Test
    fun rateChainShowsAndroidOnlyWhenItChangesTheRate() {
        assertEquals("44.1 kHz → Android → 48 kHz → 44.1 kHz", L.rateChain(44100, 48000, 44100, bypassMixer = false))
        assertEquals("96 kHz", L.rateChain(96000, 96000, 96000, bypassMixer = false))
        assertEquals("192 kHz → 48 kHz", L.rateChain(192000, 0, 48000, bypassMixer = false))
        assertEquals("96 kHz", L.rateChain(96000, 48000, 96000, bypassMixer = true))
    }

    @Test
    fun bitsShowAnArrowOnlyWhenTheyChange() {
        assertEquals("24 bit", L.bits(24, 24))
        assertEquals("32 bit → 16 bit", L.bits(32, 16))
        assertEquals("16 bit", L.bits(16, 0))
    }

    @Test
    fun decoderNamesSayWhoDecodes() {
        assertEquals("Android software decoder (c2.android.flac.decoder)", L.decoder("c2.android.flac.decoder"))
        assertEquals("Android software decoder (OMX.google.mp3.decoder)", L.decoder("OMX.google.mp3.decoder"))
        assertEquals("Phone maker's decoder (c2.qti.aac.decoder)", L.decoder("c2.qti.aac.decoder"))
        assertEquals("MadMax built-in FFmpeg decoder", L.decoder("MadMax Native FFmpeg Decoder"))
        // Media3's FFmpeg decoder reports "ffmpeg<version>-<codec>".
        assertEquals("MadMax built-in FFmpeg 6.0 decoder (flac)", L.decoder("MadMax Native FFmpeg Decoder (ffmpeg6.0-flac)"))
        assertEquals("MadMax built-in FFmpeg decoder (mp3float)", L.decoder("ffmpeg-mp3float"))
        assertEquals("Waiting for the Android decoder", L.decoder("Android Built-in (pending)"))
        assertEquals("Waiting for the FFmpeg decoder", L.decoder("MadMax Native FFmpeg Decoder (pending)"))
        assertEquals("—", L.decoder(""))
    }

    @Test
    fun builtInResamplerNamesItsStopbandNotTaps() {
        // The built-in engine's quality steps set the stopband depth; the filter length follows.
        assertEquals("Built-in sinc – high quality (120 dB stopband)", L.resampler(64))
        assertEquals("Built-in sinc – very high quality (150 dB stopband)", L.resampler(128))
        assertEquals("Built-in sinc – fast (80 dB stopband)", L.resampler(16))
        assertEquals("Built-in sinc – standard (100 dB stopband)", L.resampler(32))
    }

    @Test
    fun resamplerTypeNamesSoxAndSwrLikePoweramp() {
        assertEquals("SoX – very high quality (28-bit)", L.resampler(64, L.RESAMPLER_SOX))
        assertEquals("SoX – high quality (20-bit)", L.resampler(32, L.RESAMPLER_SOX))
        assertEquals("FFmpeg SWR – high quality (64 taps)", L.resampler(64, L.RESAMPLER_SWR))
        assertEquals("Built-in sinc – fast (80 dB stopband)", L.resampler(16, L.RESAMPLER_BUILT_IN))
    }

    @Test
    fun soxHasFourDistinctStepsAndAPhase() {
        val steps = listOf(16, 32, 64, 128).map { L.resampler(it, L.RESAMPLER_SOX) }
        assertEquals(4, steps.distinct().size)
        assertEquals("SoX – fast (16-bit)", steps[0])
        assertEquals("SoX – best (32-bit, double precision)", steps[3])
        assertEquals("SoX – very high quality (28-bit), minimum phase",
                L.resampler(64, L.RESAMPLER_SOX, L.RESAMPLER_PHASE_MINIMUM))
        assertEquals("SoX – very high quality (28-bit), intermediate phase",
                L.resampler(64, L.RESAMPLER_SOX, L.RESAMPLER_PHASE_INTERMEDIATE))
        // Only SoX has a phase setting: the others stay linear and don't claim otherwise.
        assertEquals("FFmpeg SWR – high quality (64 taps)",
                L.resampler(64, L.RESAMPLER_SWR, L.RESAMPLER_PHASE_MINIMUM))
    }

    @Test
    fun aResamplerThatFellBackIsSaid() {
        assertEquals("SoX could not start for this rate; Built-in sinc is used",
                L.resamplerFallback(L.RESAMPLER_SOX, L.RESAMPLER_BUILT_IN))
        assertEquals("", L.resamplerFallback(L.RESAMPLER_SOX, L.RESAMPLER_SOX))
        assertEquals("", L.resamplerFallback(L.RESAMPLER_SOX, -1))
    }

    @Test
    fun fileSizeAndDurationReadLikeAFileManager() {
        assertEquals("34.2 MB", L.fileSize(35_862_118))
        assertEquals("879 KB", L.fileSize(900_000))
        assertEquals("1.25 GB", L.fileSize(1_342_177_280))
        assertEquals(null, L.fileSize(0))
        assertEquals("4:12", L.duration(252_000))
        assertEquals("1:02:03", L.duration(3_723_000))
        assertEquals(null, L.duration(0))
    }

    @Test
    fun compressionComesFromTheCodecNotTheFileName() {
        assertEquals("Lossless", L.compression("FLAC"))
        assertEquals("Lossless", L.compression("ALAC"))
        assertEquals("Lossless", L.compression("dsd"))
        assertEquals("Lossless", L.compression("TrueHD"))
        assertEquals("Lossless", L.compression("TRUE-HD"))
        assertEquals("Lossy", L.compression("MP3"))
        assertEquals("Lossy", L.compression("OPUS"))
        assertEquals("Lossy", L.compression("DTS"))
        assertEquals("Lossless or hybrid (WavPack)", L.compression("WAVPACK"))
        assertEquals(null, L.compression("WMA"))
        assertEquals(null, L.compression("Unknown"))
    }

    @Test
    fun replayGainTagsShowWhatTheFileCarries() {
        assertEquals("Track -7.20 dB · Album -6.90 dB", L.replayGainTags("-7.20 dB", "-6.90 dB"))
        assertEquals("Track +1.5 dB", L.replayGainTags("+1.5 dB", null))
        assertEquals("None in the file", L.replayGainTags(null, " "))
    }

    @Test
    fun underrunsSayNotReportedWhenTheOutputCannotCount() {
        assertEquals("Not reported", L.underruns(-1))
        assertEquals("None", L.underruns(0))
        assertEquals("3", L.underruns(3))
    }

    @Test
    fun decoderReasonExplainsWhyThisDecoderRuns() {
        val ff = "MadMax Native FFmpeg Decoder"
        val an = "c2.android.flac.decoder"
        assertEquals("Android's decoder failed on this file, so FFmpeg took over",
                L.decoderReason(L.DECODER_ANDROID, ff, fallbackActive = true))
        assertEquals("Your setting: Android decoders only", L.decoderReason(L.DECODER_ANDROID, an, false))
        assertEquals("Android can't open this format, so FFmpeg is used", L.decoderReason(L.DECODER_ANDROID, ff, false))
        assertEquals("Your setting: FFmpeg first", L.decoderReason(L.DECODER_FFMPEG, ff, false))
        assertEquals("FFmpeg has no decoder for this format, so Android's is used",
                L.decoderReason(L.DECODER_FFMPEG, an, false))
        assertEquals("Automatic: Android has a decoder for this format", L.decoderReason(L.DECODER_AUTOMATIC, an, false))
        assertEquals("Automatic: Android has no decoder for this format, so FFmpeg is used",
                L.decoderReason(L.DECODER_AUTOMATIC, ff, false))
        assertEquals("Uncompressed PCM: no decoder needed", L.decoderReason(L.DECODER_AUTOMATIC, "PCM Bypass (Direct)", false))
        assertEquals("", L.decoderReason(L.DECODER_AUTOMATIC, "Unknown", false))
    }

    @Test
    fun filesFfmpegDecodesWhileReadingAreJudgedByTheirRealFormat() {
        assertEquals("audio/x-musepack", L.sourceCodecMime("audio/raw", "audio/x-musepack"))
        assertEquals("audio/x-ms-wma", L.sourceCodecMime("audio/raw", "audio/x-ms-wma"))
        assertEquals("audio/raw", L.sourceCodecMime("audio/raw", "audio/wav"))
        assertEquals("audio/flac", L.sourceCodecMime("audio/flac", "audio/flac"))
        assertTrue(L.isFfmpegReader("audio/raw", "audio/x-ape"))
        assertFalse(L.isFfmpegReader("audio/raw", "audio/wav"))
        assertEquals("FFmpeg decodes this format while reading the file",
                L.decoderReason(L.DECODER_AUTOMATIC, "PCM Bypass (Direct)", false, ffmpegReader = true))
    }

    @Test
    fun onlyLocalFilesAreOpenedForArtworkAndLyrics() {
        assertTrue(L.isLocalFile("content://media/external/audio/media/12"))
        assertTrue(L.isLocalFile("file:///sdcard/Music/a.flac"))
        assertTrue(L.isLocalFile("/storage/emulated/0/Music/a.flac"))
        assertFalse(L.isLocalFile("https://radio.example/stream"))
        assertFalse(L.isLocalFile("http://radio.example/stream.mp3"))
        assertFalse(L.isLocalFile(""))
    }

    @Test
    fun aResamplerTypeMissingFromTheBuildFallsBackToBuiltIn() {
        assertEquals(L.RESAMPLER_SOX, L.effectiveResampler(L.RESAMPLER_SOX) { true })
        assertEquals(L.RESAMPLER_BUILT_IN, L.effectiveResampler(L.RESAMPLER_SWR) { it != L.RESAMPLER_SWR })
        assertEquals(L.RESAMPLER_BUILT_IN, L.effectiveResampler(7) { false })
    }

    @Test
    fun libraryShowsSourceAndPosition() {
        assertEquals("All Songs - 1 / 111", L.library("All Songs", 1, 111))
        assertEquals("Queue", L.library("Queue", 0, 0))
    }

    @Test
    fun usbClockSaysHowTheDacIsFollowed() {
        val measured = L.usbClock(feedback = true, measuredHz = 44_100.37, confirmedRate = 44_100, openRate = 44_100)
        assertTrue(measured, measured.contains("async") && measured.contains("44100.4") && measured.contains("confirmed"))
        assertTrue(L.usbClock(true, 0.0, 0, 48_000).contains("waiting"))
        val host = L.usbClock(false, 0.0, 0, 48_000)
        assertTrue(host, host.contains("host-paced") && host.contains("not read back"))
        assertTrue(L.usbClock(false, 0.0, 44_100, 48_000).contains("44100 Hz"))
    }

    @Test
    fun channelLayoutFormatsMultichannelLabels() {
        assertEquals("—", L.channelLayout(0))
        assertEquals("Mono", L.channelLayout(1))
        assertEquals("Stereo", L.channelLayout(2))
        assertEquals("2.1 (FL/FR/LFE)", L.channelLayout(3, 0x1 or 0x2 or 0x8))
        assertEquals("Quad (4.0)", L.channelLayout(4))
        assertEquals("5.1 (FL/FR/FC/LFE/BL/BR)", L.channelLayout(6))
        assertEquals("7.1 (FL/FR/FC/LFE/BL/BR/SL/SR)", L.channelLayout(8))
        assertEquals("10 Channels", L.channelLayout(10))
    }
}
