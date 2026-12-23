package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TagEncodingTest {

    /** How a tag written in [charset] looks after being read as Latin-1. */
    private fun misread(original: String, charset: String): String =
        String(original.toByteArray(charset(charset)), Charsets.ISO_8859_1)

    @Test
    fun cyrillicIsRecovered() {
        val garbled = misread("Песня", "windows-1251")
        assertEquals("Песня", TagEncoding.redecode(garbled, "windows-1251"))
    }

    @Test
    fun japaneseIsRecovered() {
        val garbled = misread("東京", "Shift_JIS")
        assertEquals("東京", TagEncoding.redecode(garbled, "Shift_JIS"))
    }

    @Test
    fun offLeavesTextAlone() {
        val garbled = misread("Песня", "windows-1251")
        assertSame(garbled, TagEncoding.redecode(garbled, TagEncoding.AUTO))
    }

    @Test
    fun plainAsciiAndUnicodeAreLeftAlone() {
        assertEquals("Hello", TagEncoding.redecode("Hello", "windows-1251"))
        assertEquals("Песня", TagEncoding.redecode("Песня", "windows-1251"))
        assertNull(TagEncoding.redecode(null, "windows-1251"))
    }

    @Test
    fun textThatDoesNotDecodeIsKept() {
        // 0x81 is not a valid Shift_JIS lead byte followed by a space
        val odd = "\u0081 "
        assertEquals(odd, TagEncoding.redecode(odd, "Shift_JIS"))
    }

    @Test
    fun unknownCharsetIsIgnored() {
        assertEquals("Ïåñíÿ", TagEncoding.redecode("Ïåñíÿ", "no-such-charset"))
    }

    @Test
    fun everyOfferedCharsetIsKnown() {
        for (c in TagEncoding.CHARSETS) {
            assert(TagEncoding.isUsable(c)) { c }
        }
    }
}
