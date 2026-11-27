package com.ihe1b.downloader.music

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ihe1b.downloader.DownloadRequest
import com.ihe1b.downloader.DownloadService
import com.ihe1b.downloader.Engine
import com.ihe1b.downloader.Mode
import com.ihe1b.downloader.isAudio
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MusicSection { HOME, EXPLORE, LIBRARY }

/** A screen opened on top of Home / Explore / Library. */
sealed interface Detail {
    val title: String
    data class Channel(val item: MusicItem) : Detail { override val title get() = item.title }
    data class YtPlaylist(val item: MusicItem, val mine: Boolean) : Detail { override val title get() = item.title }
    data class Local(val playlistId: Long) : Detail { override val title get() = "Playlist" }
    data object YtLiked : Detail { override val title = "Liked on YouTube" }
    data object Subscriptions : Detail { override val title = "Subscriptions" }
    data object YtPlaylists : Detail { override val title = "YouTube playlists" }
    data object LocalLiked : Detail { override val title = "Liked songs" }
    data object History : Detail { override val title = "Recently played" }
    data object Downloaded : Detail { override val title = "Downloaded" }
    data object Playlists : Detail { override val title = "My playlists" }
    data object Library : Detail { override val title = "Music library" }
}

/** One loadable list: real data, a loading flag, an error, and whether more pages exist. */
data class ListState(
    val items: List<MusicItem> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val canLoadMore: Boolean = false,
    val loaded: Boolean = false,
)

data class MusicUi(
    val section: MusicSection = MusicSection.HOME,
    val stack: List<Detail> = emptyList(),
    val chip: Int = 0,
    val chipList: ListState = ListState(),
    val query: String = "",
    val type: SearchType = SearchType.SONGS,
    val results: ListState = ListState(),
    val detailList: ListState = ListState(),
    val playerOpen: Boolean = false,
    val message: String? = null,
)

class MusicViewModel(app: Application) : AndroidViewModel(app) {
    private val _ui = MutableStateFlow(MusicUi())
    val ui: StateFlow<MusicUi> = _ui
    val library = MusicStore.library
    val player = MusicPlayer.ui
    val account = YouTubeAccount.state

    private var searchJob: Job? = null
    private var searchPage = 0
    private var chipPage = 0
    private var detailJob: Job? = null
    private var detailPage = 0
    private var detailToken: String? = null

    fun loadChipOnce() {
        val c = _ui.value.chipList
        if (!c.loaded && !c.loading) loadChip(_ui.value.chip)
    }

    private val ctx get() = getApplication<Application>()

    fun toast(m: String) = _ui.update { it.copy(message = m) }
    fun clearMessage() = _ui.update { it.copy(message = null) }

    private fun friendly(t: Throwable): String {
        val m = t.message.orEmpty()
        return when {
            com.ihe1b.downloader.isNetworkError(m) -> "No internet connection"
            m.contains("YouTube") || m.contains("reconnect") || m.contains("Google") -> m
            else -> "Couldn't load. Try again."
        }
    }

    // ---- navigation ------------------------------------------------------------------------
    fun setSection(s: MusicSection) = _ui.update { it.copy(section = s, stack = emptyList()) }
    fun open(d: Detail) {
        _ui.update { it.copy(stack = it.stack + d, detailList = ListState()) }
        loadDetail(reset = true)
    }
    /** Returns false when there was nothing to go back to. */
    fun back(): Boolean {
        val s = _ui.value
        if (s.playerOpen) { _ui.update { it.copy(playerOpen = false) }; return true }
        if (s.stack.isEmpty()) return false
        _ui.update { it.copy(stack = it.stack.dropLast(1), detailList = ListState()) }
        if (_ui.value.stack.isNotEmpty()) loadDetail(reset = true)
        return true
    }
    fun openPlayer(open: Boolean) = _ui.update { it.copy(playerOpen = open) }
    /** Home button: close every music page and the full player in one tap. */
    fun goHome() = _ui.update { it.copy(stack = emptyList(), playerOpen = false, detailList = ListState()) }

    // ---- home chips (real searches) --------------------------------------------------------
    fun loadChip(i: Int, more: Boolean = false) {
        val chip = HOME_CHIPS.getOrNull(i) ?: return
        if (!more) chipPage = 0
        _ui.update { it.copy(chip = i, chipList = if (more) it.chipList.copy(loading = true) else ListState(loading = true)) }
        viewModelScope.launch {
            try {
                val got = YtCatalog.search(chip.query, chip.type, chipPage)
                chipPage++
                if (!more) YtCatalog.prefetch(got.filter { it.kind == ItemKind.VIDEO }.take(2).map { it.id })
                _ui.update { s -> if (s.chip != i) s else s.copy(chipList = ListState((if (more) s.chipList.items else emptyList()) + got, false, null, got.size >= 20, true)) }
            } catch (t: Throwable) {
                _ui.update { s -> if (s.chip != i) s else s.copy(chipList = s.chipList.copy(loading = false, error = friendly(t), loaded = true)) }
            }
        }
    }

    // ---- search ----------------------------------------------------------------------------
    fun setQuery(q: String) = _ui.update { it.copy(query = q) }
    fun setType(t: SearchType) { _ui.update { it.copy(type = t) }; if (_ui.value.query.isNotBlank()) search() }

    fun search(more: Boolean = false) {
        val q = _ui.value.query.trim()
        if (q.isEmpty()) return
        if (!more) { searchPage = 0; MusicStore.addSearch(q) }
        val type = _ui.value.type
        searchJob?.cancel()
        _ui.update { it.copy(section = MusicSection.EXPLORE, stack = emptyList(), results = if (more) it.results.copy(loading = true, error = null) else ListState(loading = true)) }
        searchJob = viewModelScope.launch {
            try {
                val got = YtCatalog.search(q, type, searchPage)
                searchPage++
                _ui.update { s -> s.copy(results = ListState((if (more) s.results.items else emptyList()) + got, false, null, got.size >= 20, true)) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) {
                Log.w("IHE1B", "music search failed", t)
                _ui.update { s -> s.copy(results = s.results.copy(loading = false, error = friendly(t), loaded = true)) }
            }
        }
    }

    // ---- detail screens ----------------------------------------------------------------------
    fun loadDetail(reset: Boolean = false) {
        val d = _ui.value.stack.lastOrNull() ?: return
        if (reset) { detailPage = 0; detailToken = null }
        // Local screens read straight from the store / download history: nothing to fetch.
        when (d) {
            is Detail.Local, Detail.LocalLiked, Detail.History, Detail.Downloaded, Detail.Playlists, Detail.Library -> {
                _ui.update { it.copy(detailList = ListState(loaded = true)) }; return
            }
            else -> Unit
        }
        detailJob?.cancel()
        _ui.update { it.copy(detailList = if (reset) ListState(loading = true) else it.detailList.copy(loading = true, error = null)) }
        detailJob = viewModelScope.launch {
            try {
                val (items, more) = when (d) {
                    is Detail.Channel -> YtCatalog.channelVideos(d.item, detailPage).let { it to (it.size >= 20) }
                    is Detail.YtPlaylist ->
                        if (d.mine) YouTubeAccount.playlistItems(ctx, d.item.id, detailToken).let { detailToken = it.next; it.items to (it.next != null) }
                        else YtCatalog.playlistItems(d.item.url, detailPage).let { it to (it.size >= 20) }
                    Detail.YtLiked -> YouTubeAccount.liked(ctx, detailToken).let { detailToken = it.next; it.items to (it.next != null) }
                    Detail.Subscriptions -> YouTubeAccount.subscriptions(ctx, detailToken).let { detailToken = it.next; it.items to (it.next != null) }
                    Detail.YtPlaylists -> YouTubeAccount.playlists(ctx, detailToken).let { detailToken = it.next; it.items to (it.next != null) }
                    else -> emptyList<MusicItem>() to false
                }
                detailPage++
                _ui.update { s -> s.copy(detailList = ListState((if (reset) emptyList() else s.detailList.items) + items, false, null, more, true)) }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (t: Throwable) {
                _ui.update { s -> s.copy(detailList = s.detailList.copy(loading = false, error = friendly(t), loaded = true)) }
            }
        }
    }

    /** Files the user downloaded with ihe1b, playable offline and in the background. */
    fun downloadedItems(): List<MusicItem> = Engine.state.value.history.map {
        MusicItem(id = it.uri, kind = ItemKind.LOCAL, title = it.name.substringBeforeLast('.'), channel = if (it.isAudio()) "Audio file" else "Video file")
    }

    // ---- playback --------------------------------------------------------------------------
    fun play(items: List<MusicItem>, index: Int, shuffle: Boolean = false) {
        val item = items.getOrNull(index)
        if (item != null && !item.playable) { openItem(item); return }
        MusicPlayer.play(ctx, items, index, shuffle)
    }

    /** Channels and playlists open; videos play. */
    fun openItem(item: MusicItem) = when (item.kind) {
        ItemKind.CHANNEL -> open(Detail.Channel(item))
        ItemKind.PLAYLIST -> open(Detail.YtPlaylist(item, mine = _ui.value.stack.lastOrNull() == Detail.YtPlaylists))
        else -> play(listOf(item), 0)
    }

    fun addToQueue(item: MusicItem) { MusicPlayer.addToQueue(ctx, item); toast("Added to queue") }

    // ---- likes & playlists (local) ---------------------------------------------------------
    fun toggleLike(item: MusicItem) {
        val was = MusicStore.isLiked(item.id)
        MusicStore.toggleLike(item)
        toast(if (was) "Removed from liked songs" else "Added to liked songs")
    }
    fun createPlaylist(name: String, first: MusicItem?) {
        val id = MusicStore.createPlaylist(name)
        first?.let { MusicStore.addToPlaylist(id, it) }
        toast(if (first != null) "Added to new playlist" else "Playlist created")
    }
    fun addToPlaylist(id: Long, item: MusicItem) { MusicStore.addToPlaylist(id, item); toast("Added to playlist") }
    fun deletePlaylist(id: Long) { MusicStore.deletePlaylist(id); back(); toast("Playlist deleted") }

    // ---- downloads (existing engine and queue) ---------------------------------------------
    fun download(item: MusicItem, mode: Mode) {
        if (item.kind != ItemKind.VIDEO) return
        val res = Engine.add(DownloadRequest(item.url, item.title, item.thumb, mode))
        if (res == Engine.AddResult.ADDED || res == Engine.AddResult.RESUMED) DownloadService.start(ctx)
        toast(Engine.addMessage(res, mode))
    }

    // ---- account -----------------------------------------------------------------------------
    suspend fun connect(account: android.accounts.Account?): ConnectStep = YouTubeAccount.connect(ctx, account)
    suspend fun finishConnect(data: android.content.Intent?): ConnectStep = YouTubeAccount.finish(ctx, data)
    fun disconnect() = viewModelScope.launch { YouTubeAccount.disconnect(ctx); toast("YouTube account disconnected") }
}
