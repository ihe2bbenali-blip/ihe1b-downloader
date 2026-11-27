package com.ihe1b.downloader

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CoJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

enum class Tab { HOME, DOWNLOADS, SETTINGS } // Music and liked songs live inside Home

data class LinkPreview(val url: String, val platform: Platform, val title: String?, val thumbUrl: String?)
data class Failure(val message: String, val request: DownloadRequest)
data class Outcome(val saved: SavedItem? = null, val failure: Failure? = null, val thumbUrl: String? = null)

data class UiState(
    val tab: Tab = Tab.HOME,
    val query: String = "",
    // engine (mirrored from Engine.state)
    val ready: Boolean = false,
    val initError: String? = null,
    val updating: Boolean = false,
    val engineVersion: String? = null,
    val tasks: List<Task> = emptyList(), // download manager: waiting, downloading, paused, failed
    val history: List<SavedItem> = emptyList(), // finished downloads
    // home
    val searching: Boolean = false,
    val results: List<SearchResult> = emptyList(),
    val preview: LinkPreview? = null,
    val outcome: Outcome? = null,
    val thumbs: Map<String, ImageBitmap> = emptyMap(),
    // lists + settings
    val favorites: List<FavItem> = emptyList(),
    val settings: DlSettings = DlSettings(),
    val nightly: Boolean = false,
    val popupEnabled: Boolean = true,
    val clipboardDetect: Boolean = true,
    val clipOffer: LinkPreview? = null, // a copied link offered in the quick popup inside the app
    val lastError: String? = null,
    val lastCrash: String? = null,
    val message: String? = null, // short toast; cleared by the UI
)

val UiState.activeTasks get() = tasks.filter { it.isActive }

class DownloadViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("app", 0)
    private val _state = MutableStateFlow(
        UiState(
            favorites = decodeFavs(prefs.getString(KEY_FAVS, null)),
            settings = Engine.settings,
            nightly = Engine.nightly,
            popupEnabled = QuickPrefs.popupEnabled(app),
            clipboardDetect = QuickPrefs.clipboardDetect(app),
        ),
    )
    val state: StateFlow<UiState> = _state

    private var searchJob: CoJob? = null
    private val thumbLimiter = Semaphore(4)
    private val thumbsLoading = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            Engine.state.collect { e ->
                _state.update {
                    it.copy(
                        ready = e.ready, initError = e.initError, updating = e.updating, engineVersion = e.version,
                        tasks = e.tasks, history = e.history,
                    )
                }
                e.tasks.forEach { t -> loadThumb(t.request.thumbUrl) }
            }
        }
        viewModelScope.launch {
            Engine.events.collect { ev ->
                when (ev) {
                    is EngineEvent.Saved -> _state.update {
                        it.copy(outcome = Outcome(saved = ev.item, thumbUrl = ev.request.thumbUrl), message = "Download complete")
                    }
                    is EngineEvent.Failed -> _state.update {
                        it.copy(outcome = Outcome(failure = Failure(ev.message, ev.request), thumbUrl = ev.request.thumbUrl), lastError = Engine.lastError())
                    }
                    is EngineEvent.Canceled -> toast("Canceled")
                    is EngineEvent.Info -> toast(ev.message)
                }
            }
        }
        refreshDiagnostics()
        val crash = App.crashFile(app)
        if (crash.isFile && crash.lastModified() > prefs.getLong(KEY_CRASH_ACK, 0L)) {
            prefs.edit().putLong(KEY_CRASH_ACK, crash.lastModified()).apply()
            toast("The app closed unexpectedly last time. Details in Settings.")
        }
    }

    // ---- simple setters -------------------------------------------------------------------
    fun setTab(tab: Tab) {
        _state.update { it.copy(tab = tab) }
        if (tab == Tab.SETTINGS) refreshDiagnostics()
    }
    fun setQuery(text: String) = _state.update { it.copy(query = text) }
    fun toast(msg: String) = _state.update { it.copy(message = msg) }
    fun clearMessage() = _state.update { it.copy(message = null) }
    fun dismissOutcome() = _state.update { it.copy(outcome = null) }

    fun onShared(text: String?) {
        val url = extractUrl(text) ?: run { toast("No link found"); return }
        _state.update { it.copy(query = url, tab = Tab.HOME) }
        showPreview(url)
    }

    // ---- search / preview -----------------------------------------------------------------
    fun search() {
        val q = _state.value.query.trim()
        if (q.isEmpty()) { toast("Paste a link or type a song name"); return }
        val url = extractUrl(q)
        if (url != null) { showPreview(url); return }
        runNameSearch(q, thenDownload = null)
    }

    private fun runNameSearch(q: String, thenDownload: Mode?) {
        searchJob?.cancel()
        _state.update { it.copy(searching = true, results = emptyList(), preview = null, outcome = null) }
        searchJob = viewModelScope.launch {
            try {
                val results = withContext(Dispatchers.IO) { Engine.search(q) }
                _state.update { it.copy(searching = false, results = results) }
                if (results.isEmpty()) toast("No results. Try other words.")
                results.forEach { loadThumb(it.thumbUrl) }
                if (thenDownload != null) results.firstOrNull()?.let { download(it.toRequest(thenDownload)) }
            } catch (e: YoutubeDL.CanceledException) {
                // replaced by a newer search
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("IHE1B", "search failed", t)
                _state.update { it.copy(searching = false, message = friendlyError(t.message)) }
            }
        }
    }

    private fun showPreview(url: String) {
        searchJob?.cancel()
        val platform = platformOf(url)
        _state.update { it.copy(searching = false, results = emptyList(), outcome = null, preview = LinkPreview(url, platform, null, null)) }
        // Title + thumbnail from the site's oEmbed (instant, no yt-dlp). Instagram has none: the card stays simple.
        val o = oEmbedUrl(url) ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val parsed = Net.text(o)?.let { parseOEmbed(it) } ?: return@launch
            _state.update { s ->
                if (s.preview?.url == url) s.copy(preview = s.preview.copy(title = parsed.first, thumbUrl = parsed.second)) else s
            }
            parsed.second?.let { loadThumb(it) }
        }
    }

    fun loadThumb(url: String?) {
        if (url == null || url in _state.value.thumbs) return
        synchronized(thumbsLoading) { if (!thumbsLoading.add(url)) return }
        viewModelScope.launch(Dispatchers.IO) {
            val bmp = thumbLimiter.withPermit { Net.bitmap(url) }?.asImageBitmap()
            synchronized(thumbsLoading) { thumbsLoading.remove(url) }
            if (bmp != null) _state.update { s ->
                val m = LinkedHashMap(s.thumbs)
                m[url] = bmp
                while (m.size > 40) m.remove(m.keys.first()) // keep memory small
                s.copy(thumbs = m)
            }
        }
    }

    // ---- download manager -----------------------------------------------------------------
    fun download(r: DownloadRequest) {
        val s = _state.value
        if (s.initError != null) { toast("Engine failed to start. See Settings > Error log."); return }
        val res = Engine.add(r)
        if (res != Engine.AddResult.ADDED && res != Engine.AddResult.RESUMED) { toast(Engine.addMessage(res, r.mode)); return }
        DownloadService.start(getApplication())
        _state.update { it.copy(outcome = null) }
        if (s.tasks.count { it.state == TaskState.RUNNING } >= MAX_PARALLEL_DOWNLOADS) toast("Added to the queue")
    }

    /** The MP3 / MP4 tiles: use whatever is on screen, or search the typed name and take the first hit. */
    fun downloadFromTiles(mode: Mode) {
        val s = _state.value
        val p = s.preview
        val url = extractUrl(s.query)
        when {
            p != null -> download(p.toRequest(mode))
            url != null -> { showPreview(url); download(DownloadRequest(url, platformOf(url).label, null, mode)) }
            s.results.isNotEmpty() -> download(s.results.first().toRequest(mode))
            s.query.isNotBlank() -> runNameSearch(s.query.trim(), thenDownload = mode)
            else -> toast("Paste a link or type a song name")
        }
    }

    fun retry() { _state.value.outcome?.failure?.let { download(it.request) } }

    fun pause(id: Long) {
        if (!Engine.pause(id)) toast("Almost done, can't pause now")
    }

    fun resume(id: Long) {
        Engine.resume(id)
        DownloadService.start(getApplication())
    }

    fun cancel(id: Long) = Engine.cancel(id)
    fun pauseAll() = Engine.pauseAll()

    fun resumeAll() {
        Engine.resumeAll()
        DownloadService.start(getApplication())
    }

    fun removeHistory(item: SavedItem) = Engine.removeHistory(item)

    // ---- favourites -------------------------------------------------------------------------
    fun toggleFavorite(url: String, title: String) {
        val favs = _state.value.favorites
        val next = if (favs.any { it.url == url }) favs.filterNot { it.url == url } else listOf(FavItem(url, title)) + favs
        prefs.edit().putString(KEY_FAVS, encodeFavs(next)).apply()
        _state.update { it.copy(favorites = next, message = if (next.size > favs.size) "Added to favorites" else "Removed from favorites") }
    }

    fun removeFavorite(f: FavItem) {
        val next = _state.value.favorites - f
        prefs.edit().putString(KEY_FAVS, encodeFavs(next)).apply()
        _state.update { it.copy(favorites = next) }
    }

    fun openFavorite(f: FavItem) {
        _state.update { it.copy(query = f.url, tab = Tab.HOME) }
        showPreview(f.url)
    }

    // ---- quick popup: copied link offered inside the app -----------------------------------
    /**
     * Called when the app gains focus (Android lets an app read the clipboard only then).
     * Offers a copied supported video link once; the same link is never offered twice.
     */
    fun onClipboardText(text: String?) {
        val s = _state.value
        if (!s.clipboardDetect || s.clipOffer != null) return
        val url = extractUrl(text) ?: return
        val app = getApplication<Application>()
        // Already on screen (typed, shared or previewed): nothing to offer.
        val onScreen = listOfNotNull(extractUrl(s.query), s.preview?.url).any { normalizeLink(it) == normalizeLink(url) }
        if (onScreen || !shouldOfferClipboardLink(url, QuickPrefs.lastOffered(app))) return
        QuickPrefs.markOffered(app, url)
        _state.update { it.copy(clipOffer = LinkPreview(url, platformOf(url), null, null)) }
        oEmbedUrl(url)?.let { o ->
            viewModelScope.launch(Dispatchers.IO) {
                val parsed = Net.text(o)?.let { parseOEmbed(it) } ?: return@launch
                _state.update { st -> st.clipOffer?.takeIf { it.url == url }?.let { st.copy(clipOffer = it.copy(title = parsed.first, thumbUrl = parsed.second)) } ?: st }
                parsed.second?.let { loadThumb(it) }
            }
        }
    }

    fun dismissClipOffer() = _state.update { it.copy(clipOffer = null) }

    fun downloadClipOffer(mode: Mode) {
        val p = _state.value.clipOffer ?: return
        _state.update { it.copy(clipOffer = null) }
        download(p.toRequest(mode))
    }

    // ---- settings / diagnostics -----------------------------------------------------------
    fun setQuality(q: Int) { Engine.settings = Engine.settings.copy(quality = q); _state.update { it.copy(settings = Engine.settings) } }
    fun setAudioM4a(on: Boolean) { Engine.settings = Engine.settings.copy(audioM4a = on); _state.update { it.copy(settings = Engine.settings) } }
    fun setNightly(on: Boolean) { Engine.nightly = on; _state.update { it.copy(nightly = on) } }
    fun updateEngine() = Engine.updateNow()

    fun setPopupEnabled(on: Boolean) {
        QuickPrefs.setPopupEnabled(getApplication(), on)
        _state.update { it.copy(popupEnabled = on) }
    }

    fun setClipboardDetect(on: Boolean) {
        QuickPrefs.setClipboardDetect(getApplication(), on)
        _state.update { it.copy(clipboardDetect = on, clipOffer = if (on) it.clipOffer else null) }
    }

    fun refreshDiagnostics() {
        val crash = App.crashFile(getApplication()).takeIf { it.isFile }?.readText()
        _state.update { it.copy(lastError = Engine.lastError(), lastCrash = crash) }
    }

    fun clearDiagnostics() {
        Engine.clearLastError()
        App.crashFile(getApplication()).delete()
        refreshDiagnostics()
        toast("Log cleared")
    }

    private companion object {
        const val KEY_FAVS = "favorites"
        const val KEY_CRASH_ACK = "crash_ack"
    }
}

fun SearchResult.toRequest(mode: Mode) = DownloadRequest(url, title, thumbUrl, mode)
fun LinkPreview.toRequest(mode: Mode) = DownloadRequest(url, title ?: platform.label, thumbUrl, mode)
fun SavedItem.isAudio() = mime.startsWith("audio")
fun SavedItem.uriParsed(): Uri = Uri.parse(uri)
