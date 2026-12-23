package com.madmax.player.core.cue

data class CueSheet(
        val files: List<CueFile>,
        val tracks: List<CueTrack>,
        val title: String? = null,
        val performer: String? = null,
        /** From `REM DATE`, e.g. "1997". */
        val date: String? = null,
        /** From `REM GENRE`. */
        val genre: String? = null
)