package com.ihe1b.downloader.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Samples shaped like the official YouTube Data API v3 answers (documented fields only). */
class YouTubeApiTest {
    @Test fun isoDurations() {
        assertEquals(214, parseIsoDuration("PT3M34S"))
        assertEquals(3723, parseIsoDuration("PT1H2M3S"))
        assertEquals(86400 + 60, parseIsoDuration("P1DT1M"))
        assertEquals(0, parseIsoDuration(null))
    }

    @Test fun likedVideosPage() {
        val json = """{"nextPageToken":"NEXT","items":[{"id":"abc","snippet":{"title":"Song","channelTitle":"Artist","channelId":"UC1"},"contentDetails":{"duration":"PT4M"}}]}"""
        val p = parseVideosPage(json)
        assertEquals("NEXT", p.next)
        assertEquals("Song", p.items[0].title)
        assertEquals(240, p.items[0].duration)
        assertEquals("https://www.youtube.com/channel/UC1", p.items[0].channelUrl)
    }

    @Test fun subscriptionsPage() {
        val json = """{"items":[{"snippet":{"title":"Fairuz","resourceId":{"kind":"youtube#channel","channelId":"UCx"},"thumbnails":{"medium":{"url":"https://yt3/x.jpg"}}}}]}"""
        val p = parseSubscriptionsPage(json)
        assertNull(p.next)
        assertEquals(ItemKind.CHANNEL, p.items[0].kind)
        assertEquals("https://yt3/x.jpg", p.items[0].thumb)
    }

    @Test fun playlistsAndItems() {
        val pl = parsePlaylistsPage("""{"items":[{"id":"PL1","snippet":{"title":"Mine","thumbnails":{"default":{"url":"https://i/1.jpg"}}}}]}""")
        assertEquals(ItemKind.PLAYLIST, pl.items[0].kind)
        val items = parsePlaylistItemsPage(
            """{"items":[{"snippet":{"title":"A","videoOwnerChannelTitle":"X"},"contentDetails":{"videoId":"v1"}},{"snippet":{"title":"Deleted video"},"contentDetails":{"videoId":"v2"}}]}""",
        )
        assertEquals(listOf("v1"), items.items.map { it.id })
    }

    @Test fun identityAndErrors() {
        assertEquals("Ihab", parseIdentity("""{"items":[{"snippet":{"title":"Ihab","thumbnails":{"default":{"url":"u"}}}}]}""")!!.name)
        assertNull(parseIdentity("""{"items":[]}"""))
        assertTrue(apiErrorMessage(403, """{"error":{"errors":[{"reason":"accessNotConfigured"}]}}""").contains("not enabled"))
        assertTrue(apiErrorMessage(403, """{"error":{"errors":[{"reason":"quotaExceeded"}]}}""").contains("limit"))
        assertTrue(apiErrorMessage(401, null).contains("reconnect"))
    }
}
