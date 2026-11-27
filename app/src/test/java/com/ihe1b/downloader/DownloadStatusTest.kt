package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadStatusTest {
    private val url = "https://www.youtube.com/watch?v=abc123"
    private val audio = SavedItem("song.mp3", "content://x/1", "audio/mpeg", 1L, source = "$url&si=track")

    @Test fun savedAudioIsFoundButNotForVideo() {
        assertTrue(downloadStatus(emptyList(), listOf(audio), url, Mode.AUDIO) is DlStatus.Saved)
        assertEquals(DlStatus.None, downloadStatus(emptyList(), listOf(audio), url, Mode.VIDEO))
    }

    @Test fun runningTaskWinsAndShowsPercent() {
        val t = Task(1, DownloadRequest(url, "Song", null, Mode.VIDEO), Platform.YOUTUBE, state = TaskState.RUNNING, progress = 45.6f)
        val st = downloadStatus(listOf(t), listOf(audio), url, Mode.VIDEO)
        assertTrue(st is DlStatus.InList)
        assertEquals("45%", downloadLabel("Video", "Video ✓", st))
        assertEquals("Video ✓", downloadLabel("Video", "Video ✓", DlStatus.Saved(audio)))
        assertEquals("Video", downloadLabel("Video", "Video ✓", DlStatus.None))
    }

    @Test fun oldHistoryWithoutSourceIsNeverMatched() {
        val old = audio.copy(source = "")
        assertEquals(DlStatus.None, downloadStatus(emptyList(), listOf(old), url, Mode.AUDIO))
    }

    @Test fun sourceSurvivesSaveAndOldFormatStillLoads() {
        assertEquals(listOf(audio), decodeSaved(encodeSaved(listOf(audio))))
        val oldLine = listOf("a.mp4", "content://x/2", "video/mp4", "5").joinToString("\u001F")
        assertEquals("", decodeSaved(oldLine).single().source)
    }
}
