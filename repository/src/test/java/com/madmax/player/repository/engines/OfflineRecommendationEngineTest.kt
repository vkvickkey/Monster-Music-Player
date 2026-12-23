package com.madmax.player.repository.engines

import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.AudioWithStat
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineRecommendationEngineTest {

    private val engine = OfflineRecommendationEngine()

    private fun library(size: Int): List<AudioWithStat> = (1..size).map { n ->
        val audio = Audio().apply {
            id = n.toLong()
            isAvailable = true
            isAlwaysSkip = false
        }
        AudioWithStat(audio, lastPlayed = System.currentTimeMillis(), playCount = 1, skipCount = 0, replayCount = 0)
    }

    @Test
    fun smallLibraryUsesAll() {
        val picks = engine.recommendRandomPicks(library(30), 200)
        assertEquals(30, picks.size)
        assertEquals(30, picks.map { it.audio.id }.toSet().size)
    }

    @Test
    fun limitIsRespected() {
        assertEquals(10, engine.recommendRandomPicks(library(30), 10).size)
    }

    @Test
    fun overallMixHoldsEveryPlayedSongOnce() {
        val mix = engine.recommendOverallMix(library(30), 200)
        assertEquals(30, mix.size)
        assertEquals(30, mix.map { it.audio.id }.toSet().size)
    }

    @Test
    fun largeLibraryFillsTwoHundred() {
        val mix = engine.recommendRandomPicks(library(500), 200)
        assertEquals(200, mix.size)
        assertEquals(200, mix.map { it.audio.id }.toSet().size)
    }
}
