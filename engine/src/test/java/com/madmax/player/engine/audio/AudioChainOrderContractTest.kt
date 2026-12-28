package com.madmax.player.engine.audio

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AudioChainOrderContractTest {

    private fun src(rel: String): String {
        val path = "src/main/java/com/madmax/player/engine/$rel"
        return listOf(File(path), File("engine/$path")).first { it.isFile }
            .readText().replace("\r\n", "\n")
    }

    private fun nativeSrc(name: String): String {
        val path = "src/main/jni/dsp/$name"
        return listOf(File(path), File("engine/$path")).first { it.isFile }
            .readText().replace("\r\n", "\n")
    }

    @Test
    fun postMixChainRunsEachStageOnceInOrder() {
        val body = src("audio/MadMaxAudioSink.kt")
            .substringAfter("private fun runChain(")
            .substringBefore("private fun toChainInput(")
        val order = listOf(
            "PlaybackVolumeManager.processor.processInPlace",
            "karaoke?.processFloatInPlace",
            "DspProcessor.STAGE_MAIN",
            "compressor?.processFloatInPlace",
            "DspProcessor.STAGE_FINISH",
            "PeakGuard.process(a, n)",
            "visualizer.feedFloat",
            "speedStage.process",
            "PeakGuard.process(speedStage.output, stretched)"
        )
        var cursor = 0
        for (stage in order) {
            val at = body.indexOf(stage, cursor)
            assertTrue("Missing or out-of-order stage $stage", at >= cursor)
            cursor = at + stage.length
        }
    }

    @Test
    fun exoPlayerDoesNotRunADuplicateDspChain() {
        val service = src("services/MadMaxPlayerService.kt")
        assertTrue(service, service.contains(".setAudioProcessors(emptyArray())"))
        val processors = src("managers/AudioProcessorManager.kt")
        assertTrue(processors, processors.contains("processors.add(SilenceTrimmingProcessor())"))
    }

    @Test
    fun nativeStagesRunMainThenFinishWithLimiterBeforeDither() {
        val cpp = nativeSrc("dsp-engine.cpp")
        val main = cpp.substringAfter("void processMain(").substringBefore("void processFinish(")
        val finish = cpp.substringAfter("void processFinish(").substringBefore("JNIEXPORT")
        assertTrue(main, main.indexOf("stage 1") < main.indexOf("applyBassEnhance"))
        assertTrue(main, main.indexOf("applyBassEnhance") < main.indexOf("applyReverb"))
        assertTrue(finish, finish.indexOf("applyLimiter") < finish.indexOf("applyDither"))
    }
}
