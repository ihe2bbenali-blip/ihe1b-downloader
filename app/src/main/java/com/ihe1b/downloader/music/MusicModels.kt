package com.ihe1b.downloader.music

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import java.net.URLEncoder

/** Pure models and parsers for ihe1b Music (no Android types, unit-tested). */

enum class ItemKind { VIDEO, CHANNEL, PLAYLIST, LOCAL }

/**
 * One thing in a list: a YouTube video/song, a channel, a playlist, or a file the user already
 * downloaded ([ItemKind.LOCAL], id = content:// uri).
 */
data class MusicItem(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val channel: String = "",
    val channelUrl: String? = null,
    val duration: Int = 0,
    val thumb: String? = null,
) {
    val url: String
        get() = when (kind) {
            ItemKind.VIDEO -> "https://www.youtube.com/watch?v=$id"
            ItemKind.CHANNEL -> channelUrl ?: "https://www.youtube.com/channel/$id"
            ItemKind.PLAYLIST -> "https://www.youtube.com/playlist?list=$id"
            ItemKind.LOCAL -> id
        }

    /** Bigger picture for the player screen. */
    val artwork: String? get() = if (kind == ItemKind.VIDEO) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else thumb

    val playable get() = kind == ItemKind.VIDEO || kind == ItemKind.LOCAL
}

fun videoThumb(id: String) = "https://i.ytimg.com/vi/$id/mqdefault.jpg"

enum class SearchType(val label: String) { SONGS("Songs"), VIDEOS("Videos"), CHANNELS("Channels"), PLAYLISTS("Playlists") }

/** Search page URL for yt-dlp (YouTube Music for songs; YouTube result filters for the rest). */
fun searchUrl(query: String, type: SearchType): String {
    val q = URLEncoder.encode(query.trim(), "UTF-8")
    return when (type) {
        SearchType.SONGS -> "https://music.youtube.com/search?q=$q#songs"
        SearchType.VIDEOS -> "https://www.youtube.com/results?search_query=$q&sp=EgIQAQ%3D%3D"
        SearchType.CHANNELS -> "https://www.youtube.com/results?search_query=$q&sp=EgIQAg%3D%3D"
        SearchType.PLAYLISTS -> "https://www.youtube.com/results?search_query=$q&sp=EgIQAw%3D%3D"
    }
}

/** yt-dlp options for one page of a list ([page] starts at 0). */
fun listOptions(page: Int, pageSize: Int = 20): List<Pair<String, String?>> = listOf(
    "--flat-playlist" to null,
    "--dump-json" to null,
    "--socket-timeout" to "15",
    "--no-warnings" to null,
    "--playlist-items" to "${page * pageSize + 1}:${(page + 1) * pageSize}",
)

private val mapper = ObjectMapper()

private fun JsonNode.str(name: String): String? = get(name)?.takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }

private fun fixUrl(u: String?): String? = when {
    u == null -> null
    u.startsWith("//") -> "https:$u"
    else -> u
}

/** Parses yt-dlp `--flat-playlist --dump-json` lines into videos, channels and playlists. Bad lines are skipped. */
fun parseFlatList(stdout: String): List<MusicItem> =
    stdout.lineSequence().map { it.trim().trimStart('﻿') }.filter { it.startsWith("{") }.mapNotNull { line ->
        try {
            val n = mapper.readTree(line)
            val id = n.str("id") ?: return@mapNotNull null
            val url = n.str("url").orEmpty()
            val title = n.str("title") ?: return@mapNotNull null
            val thumbs = n.get("thumbnails")
            val firstThumb = fixUrl(thumbs?.takeIf { it.isArray && it.size() > 0 }?.let { it[it.size() - 1].str("url") ?: it[0].str("url") })
            val channel = n.str("channel") ?: n.str("uploader") ?: ""
            when {
                n.str("ie_key") == "Youtube" || url.contains("watch?v=") -> MusicItem(
                    id = id, kind = ItemKind.VIDEO, title = title, channel = channel,
                    channelUrl = n.str("channel_url"),
                    duration = n.get("duration")?.takeIf { it.isNumber }?.asDouble()?.toInt() ?: 0,
                    thumb = videoThumb(id),
                )
                url.contains("list=") -> MusicItem(id = id, kind = ItemKind.PLAYLIST, title = title, channel = channel, thumb = firstThumb)
                url.contains("/channel/") || url.contains("/@") -> MusicItem(
                    id = id, kind = ItemKind.CHANNEL, title = title, channel = channel, channelUrl = url, thumb = firstThumb,
                )
                else -> null
            }
        } catch (e: Exception) { null }
    }.distinctBy { it.kind to it.id }.toList()

/** URL of a channel's uploads, for yt-dlp. */
fun channelVideosUrl(channel: MusicItem): String = channel.url.trimEnd('/') + "/videos"

// ---- home chips: each runs a real search ------------------------------------------------------

data class Chip(val label: String, val query: String, val type: SearchType)

val HOME_CHIPS = listOf(
    Chip("Music", "top songs", SearchType.SONGS),
    Chip("Videos", "official music video", SearchType.VIDEOS),
    Chip("Rap", "rap", SearchType.SONGS),
    Chip("Chill", "chill music", SearchType.SONGS),
    Chip("Podcasts", "podcast", SearchType.PLAYLISTS),
    Chip("Trending", "trending songs", SearchType.SONGS),
)

// ---- stream resolution ---------------------------------------------------------------------------

/** What the player needs to play a YouTube video: an audio URL, and for video mode a video URL too. */
data class Streams(val audioUrl: String, val videoUrl: String?, val userAgent: String?)

fun streamOptions(video: Boolean, fast: Boolean): List<Pair<String, String?>> = buildList {
    add("-j" to null)
    add("--no-playlist" to null)
    add("--force-ipv4" to null)
    add("--socket-timeout" to "15")
    add("--no-warnings" to null)
    if (fast) add("--extractor-args" to "youtube:player_skip=js")
    // Plain https streams only (the player reads them directly); H.264 video up to 720p for any phone.
    add("-f" to if (video) "bv*[vcodec^=avc1][height<=720][protocol=https]+ba[ext=m4a][protocol=https]/bv*[height<=720][protocol=https]+ba[protocol=https]"
    else "ba[ext=m4a][protocol=https]/ba[protocol=https]")
}

/** Reads the URLs out of yt-dlp `-j` output. Null when nothing playable was returned. */
fun parseStreams(json: String): Streams? = try {
    val n = mapper.readTree(json.lineSequence().firstOrNull { it.trim().startsWith("{") } ?: return null)
    val ua = n.get("http_headers")?.str("User-Agent")
    val requested = n.get("requested_formats")
    if (requested != null && requested.isArray && requested.size() >= 2) {
        val video = requested.firstOrNull { it.str("vcodec") != null && it.str("vcodec") != "none" }?.str("url")
        val audio = requested.firstOrNull { it.str("acodec") != null && it.str("acodec") != "none" }?.str("url")
        if (audio != null) Streams(audio, video, ua) else null
    } else {
        n.str("url")?.let { Streams(it, null, ua) }
    }
} catch (e: Exception) { null }

// ---- local library (playlists, likes, history, search history) -----------------------------------

data class LocalPlaylist(val id: Long, val name: String, val items: List<MusicItem> = emptyList(), val coverId: String? = null) {
    /** Cover: the chosen item's picture, else the first item's. */
    val cover: String? get() = (items.firstOrNull { it.id == coverId } ?: items.firstOrNull())?.artwork
}

data class MusicLibrary(
    val playlists: List<LocalPlaylist> = emptyList(),
    val liked: List<MusicItem> = emptyList(),
    val history: List<MusicItem> = emptyList(),
    val searches: List<String> = emptyList(),
)

private fun itemToJson(i: MusicItem): ObjectNode = mapper.createObjectNode().apply {
    put("id", i.id); put("kind", i.kind.name); put("title", i.title); put("channel", i.channel)
    i.channelUrl?.let { put("channelUrl", it) }
    put("duration", i.duration)
    i.thumb?.let { put("thumb", it) }
}

private fun itemFromJson(n: JsonNode): MusicItem? {
    val id = n.str("id") ?: return null
    val kind = runCatching { ItemKind.valueOf(n.str("kind") ?: "") }.getOrNull() ?: return null
    return MusicItem(id, kind, n.str("title") ?: return null, n.str("channel").orEmpty(), n.str("channelUrl"), n.get("duration")?.asInt() ?: 0, n.str("thumb"))
}

private fun items(arr: List<MusicItem>): ArrayNode = mapper.createArrayNode().apply { arr.forEach { add(itemToJson(it)) } }

private fun readItems(n: JsonNode?): List<MusicItem> = n?.takeIf { it.isArray }?.mapNotNull { itemFromJson(it) } ?: emptyList()

fun encodeLibrary(lib: MusicLibrary): String {
    val root = mapper.createObjectNode()
    root.put("version", 1)
    root.set<JsonNode>("playlists", mapper.createArrayNode().apply {
        lib.playlists.forEach { p ->
            add(mapper.createObjectNode().apply {
                put("id", p.id); put("name", p.name); p.coverId?.let { put("coverId", it) }
                set<JsonNode>("items", items(p.items))
            })
        }
    })
    root.set<JsonNode>("liked", items(lib.liked))
    root.set<JsonNode>("history", items(lib.history))
    root.set<JsonNode>("searches", mapper.createArrayNode().apply { lib.searches.forEach { add(it) } })
    return mapper.writeValueAsString(root)
}

/** Corrupt or missing data gives an empty library instead of a crash. */
fun decodeLibrary(text: String?): MusicLibrary = try {
    if (text.isNullOrBlank()) MusicLibrary() else {
        val n = mapper.readTree(text)
        MusicLibrary(
            playlists = n.get("playlists")?.takeIf { it.isArray }?.mapNotNull { p ->
                val id = p.get("id")?.asLong() ?: return@mapNotNull null
                LocalPlaylist(id, p.str("name") ?: "Playlist", readItems(p.get("items")), p.str("coverId"))
            } ?: emptyList(),
            liked = readItems(n.get("liked")),
            history = readItems(n.get("history")),
            searches = n.get("searches")?.takeIf { it.isArray }?.mapNotNull { it.asText()?.takeIf { s -> s.isNotBlank() } } ?: emptyList(),
        )
    }
} catch (e: Exception) { MusicLibrary() }

/** Moves an item inside a list (for playlist reordering). Out-of-range moves leave it unchanged. */
fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    val m = toMutableList()
    m.add(to, m.removeAt(from))
    return m
}
