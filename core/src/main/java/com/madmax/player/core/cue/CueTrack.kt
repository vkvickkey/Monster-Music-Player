package com.madmax.player.core.cue

data class CueTrack(
        val number: Int,
        val type: String?,
        var title: String? = null,
        var performer: String? = null,
        var startMs: Long = 0L,
        var pregapMs: Long = 0L
) {
    /**
     * The FILE this track belongs to. Kept out of the constructor on purpose: [CueFile] lists
     * its tracks, so including it in the generated equals/hashCode/toString would recurse
     * forever (StackOverflowError).
     */
    var file: CueFile? = null
}