package com.ihe1b.downloader.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicModelsTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun parsesRealSongSearch() {
        val songs = parseFlatList(fixture("music_songs.jsonl"))
        assertTrue(songs.size >= 3)
        songs.forEach {
            assertEquals(ItemKind.VIDEO, it.kind)
            assertEquals("https://i.ytimg.com/vi/${it.id}/mqdefault.jpg", it.thumb)
            assertEquals("https://www.youtube.com/watch?v=${it.id}", it.url)
        }
    }

    @Test fun parsesRealChannelAndPlaylistSearch() {
        val channels = parseFlatList(fixture("music_channels.jsonl"))
        assertTrue(channels.isNotEmpty())
        channels.forEach {
            assertEquals(ItemKind.CHANNEL, it.kind)
            assertTrue(it.thumb == null || it.thumb!!.startsWith("https:")) // "//yt3…" is fixed
            assertTrue(channelVideosUrl(it).endsWith("/videos"))
        }
        val playlists = parseFlatList(fixture("music_playlists.jsonl"))
        assertTrue(playlists.isNotEmpty())
        playlists.forEach { assertEquals(ItemKind.PLAYLIST, it.kind); assertTrue(it.url.contains("list=")) }
    }

    @Test fun badLinesAreSkipped() {
        assertEquals(emptyList<MusicItem>(), parseFlatList("not json\n{broken\n"))
    }

    @Test fun searchUrlsAndPaging() {
        assertTrue(searchUrl("fairuz kifak", SearchType.SONGS).startsWith("https://music.youtube.com/search?q=fairuz+kifak"))
        assertTrue(searchUrl("x", SearchType.CHANNELS).endsWith("sp=EgIQAg%3D%3D"))
        assertEquals("21:40", listOptions(1).toMap()["--playlist-items"])
    }

    @Test fun streamsSingleAndMerged() {
        val audio = parseStreams("""{"url":"https://a.example/x","http_headers":{"User-Agent":"UA"}}""")
        assertEquals(Streams("https://a.example/x", null, "UA"), audio)
        val merged = parseStreams(
            """{"requested_formats":[{"url":"https://v.example","vcodec":"avc1","acodec":"none"},{"url":"https://a.example","vcodec":"none","acodec":"mp4a"}],"http_headers":{}}""",
        )
        assertEquals("https://v.example", merged!!.videoUrl)
        assertEquals("https://a.example", merged.audioUrl)
        assertNull(parseStreams("ERROR: nope"))
        assertTrue(streamOptions(video = true, fast = true).toMap()["-f"]!!.contains("+ba"))
    }

    @Test fun libraryRoundTripAndCorruptData() {
        val song = MusicItem("abc", ItemKind.VIDEO, "Kifak Inta", "Fairuz", null, 214, videoThumb("abc"))
        val local = MusicItem("content://media/9", ItemKind.LOCAL, "My file")
        val lib = MusicLibrary(
            playlists = listOf(LocalPlaylist(1, "Morning", listOf(song, local), coverId = "abc")),
            liked = listOf(song), history = listOf(local, song), searches = listOf("fairuz"),
        )
        val back = decodeLibrary(encodeLibrary(lib))
        assertEquals(lib, back)
        assertEquals(song.artwork, back.playlists[0].cover)
        assertEquals(MusicLibrary(), decodeLibrary("{{{ corrupt"))
        assertEquals(MusicLibrary(), decodeLibrary(null))
    }

    @Test fun reorder() {
        assertEquals(listOf("b", "a", "c"), listOf("a", "b", "c").moved(0, 1))
        assertEquals(listOf("a", "b", "c"), listOf("a", "b", "c").moved(0, 5))
    }
}
