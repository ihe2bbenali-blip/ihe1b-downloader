package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

class YtDlpUpdaterTest {
    private val bundled = File("src/main/res/raw/ytdlp") // Gradle runs unit tests from the module folder

    @Test fun readsTagFromRedirect() {
        assertEquals("2026.11.23", tagFromLocation("https://github.com/yt-dlp/yt-dlp/releases/tag/2026.11.23"))
        assertEquals("2026.11.24.231822", tagFromLocation("https://github.com/yt-dlp/yt-dlp-nightly-builds/releases/tag/2026.11.24.231822"))
        assertNull(tagFromLocation("https://github.com/login"))
        assertNull(tagFromLocation(null))
    }

    @Test fun comparesVersionsNumerically() {
        assertTrue(compareVersions("2026.11.23", "2025.11.12") > 0)
        assertTrue(compareVersions("2026.11.23.100", "2026.11.23") > 0)
        assertTrue(compareVersions("2026.2.1", "2026.11.1") < 0)
        assertEquals(0, compareVersions("2026.11.23", "2026.11.23"))
    }

    @Test fun findsChecksum() {
        val sums = "e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256  yt-dlp\n" +
            "1111111111111111111111111111111111111111111111111111111111111111  yt-dlp.exe\n"
        assertEquals("e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256", sha256For(sums, "yt-dlp"))
        assertNull(sha256For(sums, "yt-dlp_linux"))
    }

    @Test fun bundledFileIsTheVerifiedRelease() {
        val bytes = bundled.readBytes()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        // Official SHA2-256SUMS of yt-dlp 2026.11.23 (checked when the file was added).
        assertEquals("e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256", sha)
        assertTrue(looksLikeZipApp(bytes))
        assertFalse(looksLikeZipApp(ByteArray(2_000_000)))
    }

    @Test fun bundledVersionConstantMatchesFile() {
        ZipFile(bundled).use { z ->
            val text = z.getInputStream(z.getEntry("yt_dlp/version.py")).bufferedReader().readText()
            val v = Regex("""__version__ = '([^']+)'""").find(text)!!.groupValues[1]
            assertEquals(YtDlpUpdater.BUNDLED_VERSION, v)
        }
    }
}
