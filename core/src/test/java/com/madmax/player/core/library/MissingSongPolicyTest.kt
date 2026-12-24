package com.madmax.player.core.library

import com.madmax.player.core.library.MissingSongPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class MissingSongPolicyTest {

    private fun decide(granted: Boolean = true, reachable: Boolean = true, exists: Boolean = false, available: Boolean = true) =
        MissingSongPolicy.decide(treeGranted = granted, treeReachable = reachable, fileExists = exists, isAvailable = available)

    @Test
    fun aFolderTheUserRemovedDropsItsSongs() {
        assertEquals(Action.DELETE, decide(granted = false))
    }

    @Test
    fun aCardThatIsOutOnlyHidesItsSongs() {
        // Favourites and always-skip flags must survive taking the SD card or USB drive out.
        assertEquals(Action.MARK_UNAVAILABLE, decide(reachable = false))
        assertEquals(Action.KEEP, decide(reachable = false, available = false))
    }

    @Test
    fun aDeletedFileOnAReachableFolderIsRemoved() {
        assertEquals(Action.DELETE, decide())
        assertEquals(Action.DELETE, decide(available = false))
    }

    @Test
    fun aFileThatStillExistsIsKept() {
        assertEquals(Action.KEEP, decide(exists = true))
    }
}
