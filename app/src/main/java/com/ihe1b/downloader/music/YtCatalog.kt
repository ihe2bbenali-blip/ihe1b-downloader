package com.ihe1b.downloader.music

import com.ihe1b.downloader.Engine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException

/**
 * Public YouTube browsing through the app's own engine (yt-dlp): works without any account or
 * API key. Every call returns real results or throws; nothing is ever made up.
 *
 * Speed: one yt-dlp run takes a few seconds on a phone, so lists are cached for a while and the
 * audio link of songs the user is likely to play next is fetched ahead of time ([prefetch]).
 */
object YtCatalog {
    private const val LIST_TTL_MS = 30 * 60 * 1000L
    private data class CachedList(val items: List<MusicItem>, val at: Long)
    private val lists = ConcurrentHashMap<String, CachedList>()

    private suspend fun cachedList(key: String, load: suspend () -> List<MusicItem>): List<MusicItem> {
        lists[key]?.takeIf { System.currentTimeMillis() - it.at < LIST_TTL_MS }?.let { return it.items }
        val items = load()
        if (items.isNotEmpty()) lists[key] = CachedList(items, System.currentTimeMillis())
        return items
    }

    suspend fun search(query: String, type: SearchType, page: Int = 0): List<MusicItem> =
        cachedList("s|$type|${query.trim().lowercase()}|$page") { parseFlatList(Engine.runYtDlp(searchUrl(query, type), listOptions(page))) }

    suspend fun channelVideos(channel: MusicItem, page: Int = 0): List<MusicItem> =
        cachedList("c|${channel.id}|$page") { parseFlatList(Engine.runYtDlp(channelVideosUrl(channel), listOptions(page))) }

    suspend fun playlistItems(playlistUrl: String, page: Int = 0): List<MusicItem> =
        cachedList("p|$playlistUrl|$page") { parseFlatList(Engine.runYtDlp(playlistUrl, listOptions(page))).filter { it.kind == ItemKind.VIDEO } }

    // ---- streams for the player --------------------------------------------------------------

    private data class Cached(val streams: Streams, val at: Long)
    private val cache = ConcurrentHashMap<String, Cached>()
    private val inflight = ConcurrentHashMap<String, CompletableFuture<Streams>>()
    private const val TTL_MS = 2 * 3600 * 1000L // YouTube stream links last ~6 h; refresh well before

    private fun cached(key: String) = cache[key]?.takeIf { System.currentTimeMillis() - it.at < TTL_MS }?.streams

    /**
     * Playable URLs for a video. Fast path first (no JS player); falls back to the full method.
     * If the same video is already being fetched (e.g. by [prefetch]), waits for that instead of
     * starting a second yt-dlp run. Blocking: call from a background thread.
     */
    fun resolveBlocking(videoId: String, video: Boolean): Streams {
        val key = "$videoId|$video"
        cached(key)?.let { return it }
        val mine = CompletableFuture<Streams>()
        val running = inflight.putIfAbsent(key, mine)
        if (running != null) {
            return try { running.get() } catch (e: ExecutionException) { throw e.cause ?: e }
        }
        try {
            val s = fetch(videoId, video)
            cache[key] = Cached(s, System.currentTimeMillis())
            mine.complete(s)
            return s
        } catch (t: Throwable) {
            mine.completeExceptionally(t)
            throw t
        } finally {
            inflight.remove(key)
        }
    }

    private fun fetch(videoId: String, video: Boolean): Streams {
        val url = "https://www.youtube.com/watch?v=$videoId"
        var last: Throwable? = null
        for (fast in listOf(true, false)) {
            try {
                val s = parseStreams(Engine.runYtDlpBlocking(url, streamOptions(video, fast)))
                if (s != null && (!video || s.videoUrl != null)) return s
            } catch (t: Throwable) { last = t }
        }
        throw IllegalStateException("No playable stream", last)
    }

    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetchSlots = Semaphore(1) // one background yt-dlp run at a time

    /**
     * Fetches the audio links of [videoIds] in the background so tapping them starts at once.
     * Skipped while a download runs, so it never takes speed (network or CPU) from downloads.
     */
    fun prefetch(videoIds: List<String>) {
        if (Engine.state.value.tasks.any { it.state == com.ihe1b.downloader.TaskState.RUNNING }) return
        videoIds.distinct().forEach { id ->
            val key = "$id|false"
            if (cached(key) != null || inflight.containsKey(key)) return@forEach
            prefetchScope.launch { prefetchSlots.withPermit { runCatching { resolveBlocking(id, video = false) } } }
        }
    }

    fun forget(videoId: String) { cache.keys.filter { it.startsWith("$videoId|") }.forEach { cache.remove(it) } }
}
