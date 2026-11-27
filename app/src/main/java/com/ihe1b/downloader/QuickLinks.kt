package com.ihe1b.downloader

import android.content.Context
import java.security.MessageDigest

/**
 * Rules for the quick popup and clipboard detection.
 *
 * Automatic offers (a link found on the clipboard) only use hosts the engine is known to handle,
 * so random copied text never triggers a popup. Explicit actions (share, text selection, tile)
 * accept any http(s) link and let the engine decide.
 */

/** Hosts yt-dlp handles without an account (checked on PC for the first group; the rest are yt-dlp extractors). */
private val VIDEO_HOSTS = listOf(
    "youtube.com", "youtu.be", "youtube-nocookie.com",
    "tiktok.com", "instagram.com", "instagr.am",
    "facebook.com", "fb.watch", "fb.com",
    "x.com", "twitter.com",
    "vimeo.com", "dailymotion.com", "dai.ly",
    "soundcloud.com", "pinterest.com", "pin.it",
    "twitch.tv", "threads.net", "threads.com", "snapchat.com", "likee.video", "kwai.com",
    "vk.com", "vkvideo.ru", "ok.ru", "rumble.com", "streamable.com", "bilibili.com", "bilibili.tv",
    "bandcamp.com", "mixcloud.com", "imgur.com", "tumblr.com", "9gag.com", "rutube.ru",
)

private val MEDIA_EXT = Regex("""\.(mp4|m4v|mov|webm|mkv|mp3|m4a|aac|ogg|opus|wav|flac|m3u8)(?:$|[?#])""", RegexOption.IGNORE_CASE)

private fun hostOf(url: String): String =
    Regex("""^https?://(?:[^@/?#]*@)?([^/?#:]+)""", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)?.lowercase().orEmpty()

/** True for links the engine is known to download (or direct media files). */
fun isSupportedVideoLink(url: String): Boolean {
    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return false
    val host = hostOf(url)
    if (host.isEmpty()) return false
    if (VIDEO_HOSTS.any { host == it || host.endsWith(".$it") }) return true
    return MEDIA_EXT.containsMatchIn(url.substringBefore('#'))
}

/** Same link with tracking parameters removed, so "copy again" with a new ?si= is still the same link. */
fun normalizeLink(url: String): String {
    val noFragment = url.substringBefore('#').trim()
    val base = noFragment.substringBefore('?').trimEnd('/')
    val query = noFragment.substringAfter('?', "")
    val tracking = setOf("si", "igsh", "igshid", "feature", "is_from_webapp", "sender_device", "pp", "fbclid", "mibextid", "ref", "s", "t")
    val kept = query.split('&').filter { it.isNotBlank() }.filter { p ->
        val k = p.substringBefore('=').lowercase()
        k !in tracking && !k.startsWith("utm_")
    }.sorted()
    // Only scheme + host are case-insensitive; video ids in the path are not.
    val m = Regex("""^(https?)://([^/]+)(.*)$""", RegexOption.IGNORE_CASE).find(base)
    val normBase = if (m == null) base else {
        val host = m.groupValues[2].lowercase().removePrefix("www.").removePrefix("m.")
        "https://$host${m.groupValues[3]}"
    }
    return normBase + if (kept.isEmpty()) "" else "?" + kept.joinToString("&")
}

/** Only a hash of the last offered link is kept, never the clipboard text itself. */
fun linkFingerprint(url: String): String =
    MessageDigest.getInstance("SHA-256").digest(normalizeLink(url).toByteArray()).joinToString("") { "%02x".format(it) }

fun shouldOfferClipboardLink(url: String, lastFingerprint: String?): Boolean =
    isSupportedVideoLink(url) && linkFingerprint(url) != lastFingerprint

/** Small settings for the quick popup, stored with the other app preferences. */
object QuickPrefs {
    private const val KEY_POPUP = "quick_popup"
    private const val KEY_CLIPBOARD = "clipboard_detect"
    private const val KEY_LAST = "clip_last_fingerprint"

    private fun p(ctx: Context) = ctx.getSharedPreferences("app", 0)

    fun popupEnabled(ctx: Context) = p(ctx).getBoolean(KEY_POPUP, true)
    fun setPopupEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(KEY_POPUP, on).apply()

    fun clipboardDetect(ctx: Context) = p(ctx).getBoolean(KEY_CLIPBOARD, true)
    fun setClipboardDetect(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean(KEY_CLIPBOARD, on).apply()

    fun lastOffered(ctx: Context): String? = p(ctx).getString(KEY_LAST, null)
    fun markOffered(ctx: Context, url: String) = p(ctx).edit().putString(KEY_LAST, linkFingerprint(url)).apply()
}
