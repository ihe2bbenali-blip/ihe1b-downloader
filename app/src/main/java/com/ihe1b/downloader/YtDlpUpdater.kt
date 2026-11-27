package com.ihe1b.downloader

import android.content.Context
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Keeps yt-dlp fresh without the GitHub API (the library's updater uses it, and mobile networks hit
 * its 60-requests-per-hour limit, so phones stayed on a year-old yt-dlp that Instagram/TikTok reject).
 *
 * - A recent yt-dlp ships inside the app (res/raw/ytdlp) and is installed on first run / app update.
 * - Newer releases are found via the plain "releases/latest" redirect and downloaded straight from
 *   the release assets, checked against the release's SHA2-256SUMS.
 */
object YtDlpUpdater {
    /** Version of res/raw/ytdlp (keep in sync when replacing that file). */
    const val BUNDLED_VERSION = "2026.11.23"
    private const val TAG = "IHE1B"
    private const val KEY_VERSION = "ytdlp_version"

    private fun installed(ctx: Context) = File(ctx.noBackupFilesDir, "youtubedl-android/yt-dlp/yt-dlp")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("app", 0)

    fun installedVersion(ctx: Context): String? = prefs(ctx).getString(KEY_VERSION, null)

    /** Puts the bundled yt-dlp in place when nothing (or something older) is recorded. Call before YoutubeDL.init. */
    fun ensureBundled(ctx: Context) {
        val current = installedVersion(ctx)
        val file = installed(ctx)
        if (current != null && file.isFile && compareVersions(current, BUNDLED_VERSION) >= 0) return
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "yt-dlp.new")
        ctx.resources.openRawResource(R.raw.ytdlp).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        replace(tmp, file)
        prefs(ctx).edit().putString(KEY_VERSION, BUNDLED_VERSION).apply()
        Log.i(TAG, "installed bundled yt-dlp $BUNDLED_VERSION (was $current)")
    }

    /** Latest release tag, read from the redirect of /releases/latest (no API, no rate limit). */
    fun latestTag(nightly: Boolean): String? {
        val repo = if (nightly) "yt-dlp/yt-dlp-nightly-builds" else "yt-dlp/yt-dlp"
        val c = URL("https://github.com/$repo/releases/latest").openConnection() as HttpURLConnection
        return try {
            c.instanceFollowRedirects = false
            c.requestMethod = "HEAD"
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            tagFromLocation(c.getHeaderField("Location"))
        } finally { c.disconnect() }
    }

    /**
     * Installs the newest yt-dlp if it is newer than the installed one. Returns the new version, or
     * null when already up to date. Throws on network/verification errors. The caller must make
     * sure no yt-dlp process is running.
     */
    fun update(ctx: Context, nightly: Boolean): String? {
        val tag = latestTag(nightly) ?: error("could not read latest yt-dlp version")
        val current = installedVersion(ctx)
        if (current != null && compareVersions(tag, current) <= 0 && installed(ctx).isFile) return null
        val repo = if (nightly) "yt-dlp/yt-dlp-nightly-builds" else "yt-dlp/yt-dlp"
        val base = "https://github.com/$repo/releases/download/$tag"
        val sums = String(download("$base/SHA2-256SUMS", 1 shl 20))
        val expected = sha256For(sums, "yt-dlp") ?: error("no checksum for yt-dlp in $tag")
        val bytes = download("$base/yt-dlp", 64 shl 20)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(actual.equals(expected, ignoreCase = true)) { "yt-dlp checksum mismatch" }
        check(looksLikeZipApp(bytes)) { "downloaded yt-dlp is not a zip app" }
        val file = installed(ctx)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "yt-dlp.new")
        tmp.writeBytes(bytes)
        replace(tmp, file)
        prefs(ctx).edit().putString(KEY_VERSION, tag).apply()
        return tag
    }

    private fun replace(tmp: File, target: File) {
        if (!tmp.renameTo(target)) { // rename over an existing file can fail on some file systems
            target.delete()
            check(tmp.renameTo(target)) { "could not install yt-dlp" }
        }
    }

    private fun download(url: String, maxBytes: Int): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.instanceFollowRedirects = true // github.com -> release-assets host (both https)
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            check(c.responseCode in 200..299) { "HTTP ${c.responseCode} for $url" }
            c.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    check(out.size() <= maxBytes) { "download too large" }
                }
                return out.toByteArray()
            }
        } finally { c.disconnect() }
    }
}

// ---- pure helpers (unit-tested) ---------------------------------------------------------------

/** "https://github.com/yt-dlp/yt-dlp/releases/tag/2026.11.23" -> "2026.11.23". */
fun tagFromLocation(location: String?): String? =
    location?.substringAfterLast("/tag/", "")?.trim()?.takeIf { Regex("""^\d{4}\.\d{2}\.\d{2}(\.\d+)?$""").matches(it) }

/** Compares yt-dlp versions like 2026.11.23 and 2026.11.23.123456 numerically. */
fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.').map { it.toLongOrNull() ?: 0L }
    val pb = b.split('.').map { it.toLongOrNull() ?: 0L }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val d = (pa.getOrElse(i) { 0L }).compareTo(pb.getOrElse(i) { 0L })
        if (d != 0) return d
    }
    return 0
}

/** Finds the hash for [fileName] in a SHA2-256SUMS text ("<hash>  <name>" per line). */
fun sha256For(sums: String, fileName: String): String? =
    sums.lineSequence().map { it.trim().split(Regex("\\s+")) }
        .firstOrNull { it.size == 2 && it[1].trimStart('*') == fileName && it[0].length == 64 }?.get(0)

/** yt-dlp's unix build is "#!/usr/bin/env python3" followed by a zip archive. */
fun looksLikeZipApp(bytes: ByteArray): Boolean {
    if (bytes.size < 1_000_000 || bytes[0] != '#'.code.toByte() || bytes[1] != '!'.code.toByte()) return false
    // End-of-central-directory record "PK\u0005\u0006" sits near the end of a zip.
    val from = maxOf(0, bytes.size - 70_000)
    for (i in bytes.size - 22 downTo from) {
        if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() && bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()) return true
    }
    return false
}
