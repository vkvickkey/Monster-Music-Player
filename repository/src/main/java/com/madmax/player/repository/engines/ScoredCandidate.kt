package com.madmax.player.repository.engines

import com.madmax.player.repository.models.AudioWithStat

data class ScoredCandidate(
        val audioWithStat: AudioWithStat,
        val score: Double
)