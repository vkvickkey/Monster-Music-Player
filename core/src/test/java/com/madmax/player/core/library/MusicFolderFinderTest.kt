package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicFolderFinderTest {

    @Test
    fun groupsByTopLevelFolderLargestFirst() {
        val found = MusicFolderFinder.group(listOf(
                "external_primary" to "Music/A/One/",
                "external_primary" to "Music/B/",
                "external_primary" to "Download/",
                "external_primary" to "Music/",
                "1234-abcd" to "Music/Live/",
                "external_primary" to "",
                "external_primary" to null,
        ))
        assertEquals(3, found.size)
        assertEquals(MusicFolderFinder.Found("external_primary", "Music", 3), found[0])
        assertEquals("primary:Music", found[0].documentId)
        assertEquals("1234-ABCD:Music", found.first { it.volume == "1234-abcd" }.documentId)
    }

    @Test
    fun alreadyGrantedFoldersAreCovered() {
        val music = MusicFolderFinder.Found("external_primary", "Music", 10)
        assertTrue(MusicFolderFinder.isCovered(music, listOf("primary:Music")))
        assertTrue(MusicFolderFinder.isCovered(music, listOf("primary:")))
        assertFalse(MusicFolderFinder.isCovered(music, listOf("primary:Music/Rock")))
        assertFalse(MusicFolderFinder.isCovered(music, listOf("primary:Musicals")))
        assertFalse(MusicFolderFinder.isCovered(music, emptyList()))
    }
}
