package com.ihe1b.downloader

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper

/** Pure helpers (no Android types) so they can be unit-tested on the JVM. */

enum class Mode { VIDEO, AUDIO }

enum class Platform(val label: String) {
    YOUTUBE("YouTube"), TIKTOK("TikTok"), INSTAGRAM("Instagram"), FACEBOOK("Facebook"), X("X"), OTHER("Link")
}

/** User choices kept in settings. quality = short side in pixels; 0 = best available. */
data class DlSettings(val quality: Int = 720, val audioM4a: Boolean = false)

private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

/** Pulls the first http(s) link out of shared text like "Watch this! https://youtu.be/x?si=1". */
fun extractUrl(text: String?): String? =
    text?.let { urlRegex.find(it)?.value?.trimEnd('.', ',', ')', ']', '!', '?', '؟', '،') }

fun platformOf(url: String): Platform {
    val host = Regex("""^https?://([^/?#]+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)?.lowercase().orEmpty()
    fun h(vararg d: String) = d.any { host == it || host.endsWith(".$it") }
    return when {
        h("youtube.com", "youtu.be", "youtube-nocookie.com") -> Platform.YOUTUBE
        h("tiktok.com") -> Platform.TIKTOK
        h("instagram.com", "instagr.am") -> Platform.INSTAGRAM
        h("facebook.com", "fb.watch", "fb.com") -> Platform.FACEBOOK
        h("x.com", "twitter.com") -> Platform.X
        else -> Platform.OTHER
    }
}

/**
 * yt-dlp options for one download. Output goes to [outDir], which the caller empties first.
 * [youtubeFast] skips YouTube's JS player (no slow challenge solving on the phone); the caller
 * retries without it if that attempt fails.
 */
fun buildDownloadOptions(
    mode: Mode,
    outDir: String,
    settings: DlSettings,
    youtubeFast: Boolean = false,
    ipv4: Boolean = false,
): List<Pair<String, String?>> {
    val opts = mutableListOf<Pair<String, String?>>(
        "--no-playlist" to null,
        "--playlist-items" to "1", // carousels / playlist links: first item only
        "--no-mtime" to null,
        "--socket-timeout" to "20",
        "--retries" to "5",
        "--fragment-retries" to "10",
        "--concurrent-fragments" to "8",
        "-o" to "$outDir/%(title).100B.%(ext)s",
    )
    // Normally the phone picks IPv6 or IPv4 itself: on IPv6 mobile networks (most 5G) forcing IPv4
    // goes through the phone's slow software translator. IPv4 is only forced for a retry after a
    // network failure (networks with broken IPv6).
    if (ipv4) opts += "--force-ipv4" to null
    // formats=dashy turns YouTube files into chunks that --concurrent-fragments fetches 8 at a time
    // (tested ~1.8x faster, and a chunk that fails is retried instead of failing the whole file).
    opts += "--extractor-args" to if (youtubeFast) "youtube:player_skip=js;formats=dashy" else "youtube:formats=dashy"
    when (mode) {
        // "res" is the short side, so 720 also means 720p for vertical TikTok/Instagram videos.
        Mode.VIDEO -> opts += listOf(
            "-f" to "bv*+ba/b",
            "-S" to (if (settings.quality > 0) "res:${settings.quality}," else "res,") + "vcodec:h264,acodec:aac,ext:mp4:m4a",
            "--merge-output-format" to "mp4",
        )
        Mode.AUDIO -> {
            opts += listOf("-f" to "ba/b", "-S" to "acodec:aac,ext:m4a", "-x" to null)
            if (settings.audioM4a) {
                opts += "--audio-format" to "m4a" // YouTube audio is already m4a: no conversion at all
            } else {
                // ~190 kbps MP3 (more than the 128k source) with LAME's fast mode: half the conversion time.
                opts += listOf(
                    "--audio-format" to "mp3",
                    "--audio-quality" to "2",
                    "--postprocessor-args" to "ExtractAudio:-compression_level 7",
                )
            }
        }
    }
    return opts
}

/**
 * Rewrites links whose normal page needs an account but whose embed player does not.
 * vimeo.com/123 and vimeo.com/123/abcdef -> player.vimeo.com/video/123(?h=abcdef)
 */
fun rewriteForDownload(url: String): String {
    Regex("""^https?://(?:www\.)?vimeo\.com/(?:channels/[^/]+/)?(\d+)(?:/([0-9a-f]{6,}))?/?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)
        .find(url)?.let { m ->
            val (id, hash) = m.destructured
            return "https://player.vimeo.com/video/$id" + if (hash.isNotEmpty()) "?h=$hash" else ""
        }
    return url
}

/** yt-dlp options for a fast name search on YouTube (no video page is opened). */
fun buildSearchOptions(): List<Pair<String, String?>> = listOf(
    "--flat-playlist" to null,
    "--dump-json" to null,
    "--socket-timeout" to "15",
    "--no-warnings" to null,
)

data class SearchResult(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val duration: Int,
    val thumbUrl: String,
)

private val mapper = ObjectMapper()

private fun JsonNode.str(name: String): String? = get(name)?.takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }

/** Parses `--flat-playlist --dump-json` output (one JSON object per line). Bad lines are skipped. */
fun parseSearchResults(stdout: String): List<SearchResult> =
    stdout.lineSequence().map { it.trim().trimStart('﻿') }.filter { it.startsWith("{") }.mapNotNull { line ->
        try {
            val n = mapper.readTree(line)
            val id = n.str("id") ?: return@mapNotNull null
            SearchResult(
                id = id,
                url = n.str("url") ?: "https://www.youtube.com/watch?v=$id",
                title = n.str("title") ?: return@mapNotNull null,
                channel = n.str("channel") ?: n.str("uploader") ?: "",
                duration = n.get("duration")?.takeIf { it.isNumber }?.asDouble()?.toInt() ?: 0,
                thumbUrl = "https://i.ytimg.com/vi/$id/mqdefault.jpg",
            )
        } catch (e: Exception) { null }
    }.distinctBy { it.id }.toList()

/** Title + thumbnail from an oEmbed JSON answer (YouTube, TikTok). */
fun parseOEmbed(json: String): Pair<String, String?>? = try {
    val n = mapper.readTree(json)
    n.str("title")?.let { it to n.str("thumbnail_url") }
} catch (e: Exception) { null }

fun oEmbedUrl(url: String): String? {
    val enc = java.net.URLEncoder.encode(url, "UTF-8")
    return when (platformOf(url)) {
        Platform.YOUTUBE -> "https://www.youtube.com/oembed?format=json&url=$enc"
        Platform.TIKTOK -> "https://www.tiktok.com/oembed?url=$enc"
        else -> null
    }
}

/**
 * Picks the finished file in a job folder: skips temp parts and un-merged streams
 * (".f137.mp4"), then takes the biggest wanted media file.
 */
fun pickOutputFile(files: List<Pair<String, Long>>, mode: Mode): String? {
    val wanted = if (mode == Mode.AUDIO) setOf("mp3", "m4a", "opus", "ogg", "aac") else setOf("mp4", "mkv", "webm", "mov")
    val clean = files.filter { (name, size) ->
        size > 0 && !name.endsWith(".part") && !name.endsWith(".ytdl") && !name.endsWith(".temp") &&
            !Regex("""\.f[\w-]+\.\w+$""").containsMatchIn(name)
    }
    return clean.filter { it.first.substringAfterLast('.').lowercase() in wanted }.maxByOrNull { it.second }?.first
        ?: clean.maxByOrNull { it.second }?.first
}

fun mimeTypeFor(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
    "mp4", "m4v" -> "video/mp4"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "mov" -> "video/quicktime"
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "aac" -> "audio/aac"
    "opus", "ogg" -> "audio/ogg"
    else -> "application/octet-stream"
}

fun isNetworkError(raw: String?): Boolean {
    val m = raw.orEmpty()
    return listOf("Unable to resolve host", "Network is unreachable", "Failed to resolve", "getaddrinfo", "timed out", "Connection reset", "No route to host", "Connection refused")
        .any { m.contains(it, ignoreCase = true) }
}

// Short messages shown to the user. Kept as constants so the UI can tell which ones are worth a Retry.
const val MSG_UNSUPPORTED = "Unsupported link"
const val MSG_OFFLINE = "No internet connection"
const val MSG_STORAGE = "Not enough storage"
const val MSG_PRIVATE = "This video is private"
const val MSG_AGE = "Age-restricted video"
const val MSG_RESTRICTED = "Not available to everyone"
const val MSG_NO_VIDEO = "No video in this post"
const val MSG_DRM = "Protected video (DRM)"
const val MSG_PROTECTED = "Private or protected content"
const val MSG_GONE = "Video not available"
const val MSG_FAILED = "Download failed. Try again."

/** Problems that a Retry cannot fix (the content itself is private, restricted, protected, gone…). */
private val FINAL_ERRORS = setOf(MSG_UNSUPPORTED, MSG_PRIVATE, MSG_AGE, MSG_RESTRICTED, MSG_NO_VIDEO, MSG_DRM, MSG_PROTECTED, MSG_GONE)

/** Whether to offer "Retry" for a failure message from [friendlyError]. */
fun canRetry(message: String?): Boolean = message == null || message !in FINAL_ERRORS

/**
 * yt-dlp prints warnings next to the real error (e.g. Instagram's harmless "No CSRF token set by
 * Instagram API"). Only the ERROR lines decide the message; warnings never do.
 */
private fun errorText(raw: String?): String {
    val text = raw.orEmpty()
    val errors = text.lineSequence().filter { it.contains("ERROR:") }.toList()
    return if (errors.isNotEmpty()) errors.joinToString("\n") else text.lineSequence().filterNot { it.trimStart().startsWith("WARNING:") }.joinToString("\n")
}

/** Turns a yt-dlp error into a short, plain English message for the screen. */
fun friendlyError(raw: String?, platform: Platform = Platform.OTHER): String {
    val m = errorText(raw)
    return when {
        m.contains("Unsupported URL", true) -> MSG_UNSUPPORTED
        isNetworkError(m) -> MSG_OFFLINE
        m.contains("No space left", true) -> MSG_STORAGE
        m.contains("Private video", true) || m.contains("This video is private", true) -> MSG_PRIVATE
        m.contains("Sign in to confirm your age", true) || m.contains("age-restricted", true) -> MSG_AGE
        // Instagram: "This content isn't available to everyone. It can't be seen by certain audiences."
        m.contains("available to everyone", true) || m.contains("certain audiences", true) ||
            m.contains("not available in your country", true) || m.contains("geo restrict", true) -> MSG_RESTRICTED
        m.contains("There is no video in this post", true) || m.contains("No video formats found", true) -> MSG_NO_VIDEO
        m.contains("DRM", false) -> MSG_DRM
        m.contains("not a bot", true) -> "YouTube is busy. Try again in a minute."
        // Instagram's generic refusal names "rate-limit" and "login" together: usually temporary.
        m.contains("rate-limit", true) || m.contains("HTTP Error 429", true) -> "${platform.label} is busy. Try again in a minute."
        m.contains("login", true) || m.contains("sign in", true) || m.contains("authentication", true) -> MSG_PROTECTED
        m.contains("not available", true) || m.contains("HTTP Error 404", true) -> MSG_GONE
        else -> MSG_FAILED
    }
}
