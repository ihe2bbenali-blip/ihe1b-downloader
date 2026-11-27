package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLinksTest {
    @Test fun acceptsKnownVideoSites() {
        listOf(
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            "https://m.youtube.com/watch?v=x",
            "https://music.youtube.com/watch?v=x",
            "https://vt.tiktok.com/ZSabc/",
            "https://www.instagram.com/reel/Df2aGgPtPZQ/?igsh=x",
            "https://www.facebook.com/cnn/videos/1/",
            "https://fb.watch/abc/",
            "https://x.com/a/status/1",
            "https://vimeo.com/76979871",
            "https://pin.it/abc",
            "https://soundcloud.com/a/b",
            "https://www.threads.net/@a/post/x",
            "https://example.com/files/clip.mp4?token=1",
        ).forEach { assertTrue(it, isSupportedVideoLink(it)) }
    }

    @Test fun rejectsOtherLinksAndText() {
        listOf(
            "https://www.google.com/search?q=x",
            "https://notyoutube.com/watch",
            "https://bank.example.com/login",
            "ftp://youtube.com/x",
            "youtube.com/watch?v=x",
            "https://example.com/page.html",
        ).forEach { assertFalse(it, isSupportedVideoLink(it)) }
    }

    @Test fun trackingParametersDoNotMakeANewLink() {
        assertEquals(
            normalizeLink("https://youtu.be/dQw4w9WgXcQ?si=AAA"),
            normalizeLink("https://youtu.be/dQw4w9WgXcQ?si=BBB"),
        )
        assertEquals(
            normalizeLink("https://www.instagram.com/reel/X/?igsh=1&utm_source=ig"),
            normalizeLink("https://instagram.com/reel/X"),
        )
        assertEquals(
            normalizeLink("https://www.youtube.com/watch?v=abc&feature=share"),
            normalizeLink("https://m.youtube.com/watch?v=abc"),
        )
    }

    @Test fun differentVideosStayDifferent() {
        // Video ids are case-sensitive and the "v" parameter is kept.
        assertNotEquals(normalizeLink("https://youtu.be/AbCd"), normalizeLink("https://youtu.be/abcd"))
        assertNotEquals(normalizeLink("https://www.youtube.com/watch?v=a"), normalizeLink("https://www.youtube.com/watch?v=b"))
    }

    @Test fun duplicateDetection() {
        val url = "https://www.tiktok.com/@tiktok/video/7708408003065580831"
        assertTrue(shouldOfferClipboardLink(url, null))
        val seen = linkFingerprint(url)
        assertFalse(shouldOfferClipboardLink(url, seen))
        assertFalse(shouldOfferClipboardLink("$url?is_from_webapp=1&sender_device=pc", seen))
        assertTrue(shouldOfferClipboardLink("https://www.tiktok.com/@tiktok/video/1", seen))
        assertFalse(shouldOfferClipboardLink("https://www.google.com/", null))
    }

    @Test fun fingerprintIsAHashNotTheLink() {
        val fp = linkFingerprint("https://youtu.be/secret123")
        assertEquals(64, fp.length)
        assertFalse(fp.contains("secret"))
    }
}
