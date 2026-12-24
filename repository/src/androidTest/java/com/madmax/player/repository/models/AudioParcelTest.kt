package com.madmax.player.repository.models

import android.os.Parcel
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A song must come back from a Parcel unchanged. The size was written as a long but read as an
 * int, which shifted every field after it (album artist, year, bitrate, path, ReplayGain, ...).
 * Needs a phone or emulator: Parcel is not available in plain JVM tests.
 */
@RunWith(AndroidJUnit4::class)
class AudioParcelTest {

    @Test
    fun aSongSurvivesAParcelRoundTrip() {
        val song = Audio().apply {
            name = "01 Song.flac"
            size = 5_000_000_000L // over 2 GB, so it doesn't fit in an int
            albumArtist = "Album Artist"
            year = "1999"
            bitrate = 2823L
            duration = 252_000L
            path = "/storage/emulated/0/Music/01 Song.flac"
            replayGainTrackGain = "-7.20 dB"
            replayGainAlbumGain = "-6.90 dB"
            cueStartMs = 1_000L
            cueEndMs = 253_000L
        }
        val parcel = Parcel.obtain()
        try {
            song.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val back = Audio.CREATOR.createFromParcel(parcel)
            assertEquals(song.name, back.name)
            assertEquals(5_000_000_000L, back.size)
            assertEquals("Album Artist", back.albumArtist)
            assertEquals("1999", back.year)
            assertEquals(2823L, back.bitrate)
            assertEquals(252_000L, back.duration)
            assertEquals(song.path, back.path)
            assertEquals("-7.20 dB", back.replayGainTrackGain)
            assertEquals("-6.90 dB", back.replayGainAlbumGain)
            assertEquals(1_000L, back.cueStartMs)
            assertEquals(253_000L, back.cueEndMs)
            assertEquals(0, parcel.dataAvail())
        } finally {
            parcel.recycle()
        }
    }
}
