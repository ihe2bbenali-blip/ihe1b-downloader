package com.ihe1b.downloader.music

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * App-owned music data: local playlists, liked items, play history and search history.
 * Kept in one JSON file in the app's private storage (written atomically). These are LOCAL:
 * nothing here is synced to YouTube.
 */
object MusicStore {
    private val _lib = MutableStateFlow(MusicLibrary())
    val library: StateFlow<MusicLibrary> = _lib
    private lateinit var file: File
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Any()
    private var loaded = false

    fun init(ctx: Context) {
        if (loaded) return
        loaded = true
        file = File(ctx.filesDir, "music_library.json")
        _lib.value = decodeLibrary(runCatching { file.readText() }.getOrNull())
    }

    private fun change(f: (MusicLibrary) -> MusicLibrary) {
        _lib.update(f)
        val snapshot = _lib.value
        io.launch {
            synchronized(writeLock) {
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(encodeLibrary(snapshot))
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            }
        }
    }

    // ---- likes ----
    fun isLiked(id: String) = _lib.value.liked.any { it.id == id }
    fun toggleLike(item: MusicItem) = change { l ->
        if (l.liked.any { it.id == item.id }) l.copy(liked = l.liked.filterNot { it.id == item.id })
        else l.copy(liked = listOf(item) + l.liked)
    }

    // ---- history ----
    fun addHistory(item: MusicItem) = change { l -> l.copy(history = (listOf(item) + l.history.filterNot { it.id == item.id }).take(200)) }
    fun removeHistory(id: String) = change { l -> l.copy(history = l.history.filterNot { it.id == id }) }
    fun clearHistory() = change { it.copy(history = emptyList()) }

    // ---- search history ----
    fun addSearch(q: String) {
        val s = q.trim().takeIf { it.isNotEmpty() } ?: return
        change { l -> l.copy(searches = (listOf(s) + l.searches.filterNot { it.equals(s, true) }).take(20)) }
    }
    fun clearSearches() = change { it.copy(searches = emptyList()) }

    // ---- playlists ----
    fun createPlaylist(name: String): Long {
        val id = System.currentTimeMillis()
        change { l -> l.copy(playlists = l.playlists + LocalPlaylist(id, name.trim().ifEmpty { "My playlist" })) }
        return id
    }
    private fun editPlaylist(id: Long, f: (LocalPlaylist) -> LocalPlaylist) =
        change { l -> l.copy(playlists = l.playlists.map { if (it.id == id) f(it) else it }) }
    fun renamePlaylist(id: Long, name: String) = editPlaylist(id) { it.copy(name = name.trim().ifEmpty { it.name }) }
    fun setCover(id: Long, itemId: String) = editPlaylist(id) { it.copy(coverId = itemId) }
    fun addToPlaylist(id: Long, item: MusicItem) = editPlaylist(id) { p -> if (p.items.any { it.id == item.id }) p else p.copy(items = p.items + item) }
    fun removeFromPlaylist(id: Long, itemId: String) = editPlaylist(id) { p -> p.copy(items = p.items.filterNot { it.id == itemId }) }
    fun moveInPlaylist(id: Long, from: Int, to: Int) = editPlaylist(id) { p -> p.copy(items = p.items.moved(from, to)) }
    fun deletePlaylist(id: Long) = change { l -> l.copy(playlists = l.playlists.filterNot { it.id == id }) }
}
