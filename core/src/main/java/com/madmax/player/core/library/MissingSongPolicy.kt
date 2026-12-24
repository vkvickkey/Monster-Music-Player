package com.madmax.player.core.library

/**
 * What the library scan does with a song whose file it did not find. A folder the user removed
 * drops its songs; a folder that can't be reached (SD card or USB drive out) only hides them,
 * so favourites and always-skip flags come back with the card; a file that is really gone on a
 * reachable folder is removed.
 */
object MissingSongPolicy {

    enum class Action { KEEP, MARK_UNAVAILABLE, DELETE }

    fun decide(treeGranted: Boolean, treeReachable: Boolean, fileExists: Boolean, isAvailable: Boolean): Action = when {
        !treeGranted -> Action.DELETE
        !treeReachable -> if (isAvailable) Action.MARK_UNAVAILABLE else Action.KEEP
        fileExists -> Action.KEEP
        else -> Action.DELETE
    }
}
