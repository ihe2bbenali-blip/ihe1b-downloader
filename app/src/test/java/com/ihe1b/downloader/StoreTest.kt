package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Test

class StoreTest {
    @Test fun savedRoundTrip() {
        val items = listOf(
            SavedItem("أغنية.mp3", "content://media/1", "audio/mpeg", 123L),
            SavedItem("bad\nname", "content://media/2", "video/mp4", 456L),
        )
        val back = decodeSaved(encodeSaved(items))
        assertEquals(2, back.size)
        assertEquals("أغنية.mp3", back[0].name)
        assertEquals("bad name", back[1].name)
        assertEquals(456L, back[1].time)
    }

    @Test fun duplicatesAreDropped() {
        // Duplicate keys would crash the lists on screen, so decoding removes them.
        val dup = encodeSaved(listOf(SavedItem("a", "content://1", "audio/mpeg", 1), SavedItem("b", "content://1", "audio/mpeg", 2)))
        assertEquals(1, decodeSaved(dup).size)
        val favs = encodeFavs(listOf(FavItem("u", "a"), FavItem("u", "b")))
        assertEquals(1, decodeFavs(favs).size)
    }

    @Test fun favRoundTripAndEmpty() {
        val favs = listOf(FavItem("https://youtu.be/x", "Me at the zoo"))
        assertEquals(favs, decodeFavs(encodeFavs(favs)))
        assertEquals(emptyList<FavItem>(), decodeFavs(null))
        assertEquals(emptyList<SavedItem>(), decodeSaved(""))
    }

    @Test fun durations() {
        assertEquals("3:45", formatDuration(225))
        assertEquals("1:02:03", formatDuration(3723))
        assertEquals("", formatDuration(0))
    }
}
