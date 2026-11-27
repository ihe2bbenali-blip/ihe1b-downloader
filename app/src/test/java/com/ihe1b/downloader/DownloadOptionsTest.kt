package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadOptionsTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun extractsUrlFromSharedText() {
        assertEquals("https://youtu.be/abc123?si=xyz", extractUrl("شوف هذا! https://youtu.be/abc123?si=xyz"))
        assertEquals("https://vt.tiktok.com/ZSabc/", extractUrl("Regarde la vidéo de @x ! #fyp https://vt.tiktok.com/ZSabc/"))
        assertEquals(
            "https://www.instagram.com/reel/DgF28H6PcXh/?igsh=MWZ1Z3B4==",
            extractUrl("https://www.instagram.com/reel/DgF28H6PcXh/?igsh=MWZ1Z3B4=="),
        )
    }

    @Test fun stripsTrailingPunctuation() {
        assertEquals("https://www.tiktok.com/@a/video/1", extractUrl("(https://www.tiktok.com/@a/video/1)."))
    }

    @Test fun noUrlReturnsNull() {
        assertNull(extractUrl("no link here"))
        assertNull(extractUrl(null))
    }

    @Test fun platformDetection() {
        assertEquals(Platform.YOUTUBE, platformOf("https://youtu.be/x"))
        assertEquals(Platform.YOUTUBE, platformOf("https://music.youtube.com/watch?v=x"))
        assertEquals(Platform.YOUTUBE, platformOf("https://m.youtube.com/shorts/x"))
        assertEquals(Platform.TIKTOK, platformOf("https://vt.tiktok.com/ZSabc/"))
        assertEquals(Platform.INSTAGRAM, platformOf("https://www.instagram.com/reel/x/"))
        assertEquals(Platform.X, platformOf("https://x.com/a/status/1"))
        assertEquals(Platform.OTHER, platformOf("https://notyoutube.com/x"))
    }

    @Test fun audioOptions() {
        val mp3 = buildDownloadOptions(Mode.AUDIO, "/tmp/x", DlSettings()).toMap()
        assertTrue("-x" in mp3)
        assertEquals("mp3", mp3["--audio-format"])
        assertEquals("/tmp/x/%(title).100B.%(ext)s", mp3["-o"])
        val m4a = buildDownloadOptions(Mode.AUDIO, "/tmp/x", DlSettings(audioM4a = true)).toMap()
        assertEquals("m4a", m4a["--audio-format"])
    }

    @Test fun videoOptionsUseShortSideQuality() {
        val v = buildDownloadOptions(Mode.VIDEO, "/tmp/x", DlSettings(quality = 720)).toMap()
        assertEquals("mp4", v["--merge-output-format"])
        assertEquals("bv*+ba/b", v["-f"])
        assertTrue(v["-S"]!!.startsWith("res:720,vcodec:h264"))
        val best = buildDownloadOptions(Mode.VIDEO, "/tmp/x", DlSettings(quality = 0)).toMap()
        assertTrue(best["-S"]!!.startsWith("res,"))
    }

    @Test fun youtubeFastPathAndNoCookies() {
        val fast = buildDownloadOptions(Mode.VIDEO, "/o", DlSettings(), youtubeFast = true).toMap()
        assertEquals("youtube:player_skip=js;formats=dashy", fast["--extractor-args"])
        assertFalse("--cookies" in fast) // account linking removed: never sends cookies
        assertFalse("--force-ipv4" in fast) // IPv6 allowed (fast on 5G); IPv4 only for a retry
        assertTrue("--force-ipv4" in buildDownloadOptions(Mode.VIDEO, "/o", DlSettings(), ipv4 = true).toMap())
        assertEquals("8", fast["--concurrent-fragments"])
        val normal = buildDownloadOptions(Mode.VIDEO, "/o", DlSettings()).toMap()
        assertEquals("youtube:formats=dashy", normal["--extractor-args"])
        assertFalse("--cookies" in normal)
    }

    @Test fun mp3UsesFastEncoderAndM4aSkipsConversion() {
        val mp3 = buildDownloadOptions(Mode.AUDIO, "/o", DlSettings()).toMap()
        assertEquals("ExtractAudio:-compression_level 7", mp3["--postprocessor-args"])
        assertEquals("2", mp3["--audio-quality"])
        assertFalse("--embed-metadata" in mp3)
        val m4a = buildDownloadOptions(Mode.AUDIO, "/o", DlSettings(audioM4a = true)).toMap()
        assertFalse("--postprocessor-args" in m4a)
    }

    @Test fun vimeoGoesThroughEmbedPlayer() {
        assertEquals("https://player.vimeo.com/video/76979871", rewriteForDownload("https://vimeo.com/76979871"))
        assertEquals("https://player.vimeo.com/video/123?h=abcdef12", rewriteForDownload("https://vimeo.com/123/abcdef12"))
        assertEquals("https://player.vimeo.com/video/75629013", rewriteForDownload("http://vimeo.com/channels/keypeele/75629013"))
        assertEquals("https://youtu.be/x", rewriteForDownload("https://youtu.be/x"))
    }

    @Test fun networkErrorsAreRecognised() {
        assertTrue(isNetworkError("ERROR: Unable to resolve host \"www.youtube.com\""))
        assertFalse(isNetworkError("ERROR: Unsupported URL"))
    }

    @Test fun parsesRealSearchOutput() {
        val results = parseSearchResults(fixture("search.jsonl") + "\nnot json\n{broken")
        assertEquals(5, results.size)
        val first = results.first()
        assertEquals("nvr4lPoKqzI", first.id)
        assertTrue(first.title.contains("Kifak", ignoreCase = true))
        assertEquals(214, first.duration)
        assertEquals("https://www.youtube.com/watch?v=nvr4lPoKqzI", first.url)
        assertEquals("https://i.ytimg.com/vi/nvr4lPoKqzI/mqdefault.jpg", first.thumbUrl)
    }

    @Test fun parsesOEmbed() {
        assertEquals("Me at the zoo" to "https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg",
            parseOEmbed("""{"title":"Me at the zoo","thumbnail_url":"https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg"}"""))
        assertNull(parseOEmbed("<html>blocked</html>"))
        assertTrue(oEmbedUrl("https://youtu.be/x")!!.startsWith("https://www.youtube.com/oembed"))
        assertNull(oEmbedUrl("https://www.instagram.com/reel/x/"))
    }

    @Test fun picksFinishedFileNotParts() {
        val files = listOf("song.f140.m4a" to 4_000L, "song.f137.mp4" to 90_000L, "song.mp4" to 95_000L, "song.mp4.part" to 99_000L)
        assertEquals("song.mp4", pickOutputFile(files, Mode.VIDEO))
        assertEquals("a.mp3", pickOutputFile(listOf("a.webm" to 5_000L, "a.mp3" to 4_000L), Mode.AUDIO))
        assertNull(pickOutputFile(listOf("x.part" to 10L, "y.mp4" to 0L), Mode.VIDEO))
    }

    @Test fun mimeTypes() {
        assertEquals("video/mp4", mimeTypeFor("a.MP4"))
        assertEquals("audio/mpeg", mimeTypeFor("song.mp3"))
        assertEquals("audio/mp4", mimeTypeFor("song.m4a"))
        assertEquals("application/octet-stream", mimeTypeFor("noext"))
    }

    @Test fun friendlyErrors() {
        assertEquals("Unsupported link", friendlyError("ERROR: Unsupported URL: https://x"))
        // No message ever tells the user to sign in.
        assertFalse(friendlyError("ERROR: [Instagram] x: Requested content is not available, rate-limit reached or login required", Platform.INSTAGRAM)
            .contains("sign in", ignoreCase = true))
        assertTrue(friendlyError("ERROR: [youtube] x: Sign in to confirm you're not a bot").contains("YouTube"))
        assertTrue(friendlyError("ERROR: This format is DRM protected").contains("DRM"))
        assertEquals("No internet connection", friendlyError("ERROR: Unable to resolve host"))
        // Instagram: restricted audience -> clear message, no Retry; CSRF warning never decides
        val restricted = friendlyError(
            "WARNING: [Instagram] X: No CSRF token set by Instagram API\nERROR: [Instagram] X: This content isn't available to everyone. It can't be seen by certain audiences.",
            Platform.INSTAGRAM,
        )
        assertEquals(MSG_RESTRICTED, restricted)
        assertFalse(canRetry(restricted))
        assertEquals(MSG_FAILED, friendlyError("WARNING: [Instagram] X: No CSRF token set by Instagram API\nERROR: something odd"))
        assertTrue(canRetry(friendlyError("ERROR: Unable to resolve host")))
        assertTrue(canRetry(friendlyError("ERROR: [Instagram] x: rate-limit reached or login required", Platform.INSTAGRAM)))
        assertFalse(canRetry(friendlyError("ERROR: Private video")))
        // every message is short (fits one line in the popup / task row)
        listOf("Unsupported URL", "timed out", "DRM", "not a bot", "login required", "HTTP Error 404", "boom")
            .forEach { assertTrue(it, friendlyError(it).length <= 45) }
        assertTrue(friendlyError(null).isNotBlank())
    }
}
