package com.ihe1b.downloader.music

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper

/**
 * Pure parsers for the official YouTube Data API v3 answers used by ihe1b Music
 * (liked videos, subscriptions, playlists, playlist items, own channel). Unit-tested.
 */

data class Page(val items: List<MusicItem>, val next: String?)
data class Identity(val name: String, val avatar: String?)

const val YT_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
const val YT_API = "https://www.googleapis.com/youtube/v3"

private val mapper = ObjectMapper()

private fun JsonNode.str(name: String): String? = get(name)?.takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }

private fun bestThumb(snippet: JsonNode?): String? {
    val t = snippet?.get("thumbnails") ?: return null
    return listOf("medium", "high", "default").firstNotNullOfOrNull { t.get(it)?.str("url") }
}

/** ISO-8601 duration from the API ("PT1H2M3S") in seconds; 0 when unknown. */
fun parseIsoDuration(text: String?): Int {
    val m = Regex("""^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""").find(text.orEmpty()) ?: return 0
    val (d, h, mi, s) = m.destructured
    return (d.toIntOrNull() ?: 0) * 86400 + (h.toIntOrNull() ?: 0) * 3600 + (mi.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
}

private fun root(json: String): JsonNode = mapper.readTree(json)
private fun next(n: JsonNode) = n.str("nextPageToken")

/** videos?myRating=like */
fun parseVideosPage(json: String): Page {
    val n = root(json)
    val items = n.get("items")?.mapNotNull { v ->
        val id = v.str("id") ?: return@mapNotNull null
        val sn = v.get("snippet")
        MusicItem(
            id = id, kind = ItemKind.VIDEO, title = sn?.str("title") ?: return@mapNotNull null,
            channel = sn.str("channelTitle").orEmpty(),
            channelUrl = sn.str("channelId")?.let { "https://www.youtube.com/channel/$it" },
            duration = parseIsoDuration(v.get("contentDetails")?.str("duration")),
            thumb = videoThumb(id),
        )
    } ?: emptyList()
    return Page(items, next(n))
}

/** subscriptions?mine=true */
fun parseSubscriptionsPage(json: String): Page {
    val n = root(json)
    val items = n.get("items")?.mapNotNull { s ->
        val sn = s.get("snippet") ?: return@mapNotNull null
        val channelId = sn.get("resourceId")?.str("channelId") ?: return@mapNotNull null
        MusicItem(
            id = channelId, kind = ItemKind.CHANNEL, title = sn.str("title") ?: return@mapNotNull null,
            channel = sn.str("title").orEmpty(), channelUrl = "https://www.youtube.com/channel/$channelId",
            thumb = bestThumb(sn),
        )
    } ?: emptyList()
    return Page(items, next(n))
}

/** playlists?mine=true */
fun parsePlaylistsPage(json: String): Page {
    val n = root(json)
    val items = n.get("items")?.mapNotNull { p ->
        val id = p.str("id") ?: return@mapNotNull null
        val sn = p.get("snippet")
        MusicItem(id = id, kind = ItemKind.PLAYLIST, title = sn?.str("title") ?: return@mapNotNull null, channel = sn.str("channelTitle").orEmpty(), thumb = bestThumb(sn))
    } ?: emptyList()
    return Page(items, next(n))
}

/** playlistItems?playlistId=… (deleted / private videos are skipped). */
fun parsePlaylistItemsPage(json: String): Page {
    val n = root(json)
    val items = n.get("items")?.mapNotNull { it ->
        val sn = it.get("snippet") ?: return@mapNotNull null
        val id = it.get("contentDetails")?.str("videoId") ?: sn.get("resourceId")?.str("videoId") ?: return@mapNotNull null
        val title = sn.str("title") ?: return@mapNotNull null
        if (title == "Deleted video" || title == "Private video") return@mapNotNull null
        MusicItem(
            id = id, kind = ItemKind.VIDEO, title = title, channel = sn.str("videoOwnerChannelTitle").orEmpty(),
            channelUrl = sn.str("videoOwnerChannelId")?.let { c -> "https://www.youtube.com/channel/$c" }, thumb = videoThumb(id),
        )
    } ?: emptyList()
    return Page(items, next(n))
}

/** channels?mine=true */
fun parseIdentity(json: String): Identity? {
    val sn = root(json).get("items")?.firstOrNull()?.get("snippet") ?: return null
    return Identity(sn.str("title") ?: return null, bestThumb(sn))
}

/** Short message for an API error answer (never shows tokens). */
fun apiErrorMessage(code: Int, body: String?): String {
    val reason = runCatching { root(body.orEmpty()).get("error")?.get("errors")?.firstOrNull()?.str("reason") }.getOrNull()
    return when {
        code == 401 -> "Please reconnect your YouTube account"
        reason == "accessNotConfigured" || reason == "SERVICE_DISABLED" -> "YouTube Data API is not enabled in the Google Cloud project"
        reason == "quotaExceeded" || reason == "dailyLimitExceeded" -> "YouTube daily limit reached. Try again tomorrow."
        code == 403 -> "YouTube refused access ($reason)"
        else -> "YouTube error $code"
    }
}
