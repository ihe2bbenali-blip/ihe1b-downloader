package com.ihe1b.downloader

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class EngineState(
    val ready: Boolean = false,
    val initError: String? = null,
    val updating: Boolean = false,
    val version: String? = null,
    val tasks: List<Task> = emptyList(),
    val history: List<SavedItem> = emptyList(),
)

sealed interface EngineEvent {
    data class Saved(val item: SavedItem, val request: DownloadRequest) : EngineEvent
    data class Failed(val message: String, val request: DownloadRequest) : EngineEvent
    data class Canceled(val request: DownloadRequest) : EngineEvent
    data class Info(val message: String) : EngineEvent
}

/**
 * Application-wide download manager. Lives as long as the process (not tied to a screen), runs up
 * to [MAX_PARALLEL_DOWNLOADS] downloads at once from a queue, supports pause / resume / cancel, and
 * keeps the history + the last error for Settings.
 *
 * Pause = stop the yt-dlp process but keep its folder (cache/jobs/<id>). Resume = run the same
 * download again in that folder: yt-dlp continues from the partial files.
 */
object Engine {
    private const val TAG = "IHE1B"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state
    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<EngineEvent> = _events

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private var started = false

    // Update must never replace yt-dlp while it is running: [gate] blocks new work during an update.
    private val gate = Mutex()
    private val active = AtomicInteger()

    /** Per running task: its current yt-dlp process id and what the user asked for. */
    private class Handle {
        @Volatile var processId: String? = null
        @Volatile var pause = false
        @Volatile var cancel = false
    }

    private val handles = ConcurrentHashMap<Long, Handle>()
    private val lock = Any() // guards task-list changes that must be atomic (state + handles)
    private val ids = AtomicLong(System.currentTimeMillis())
    private val processCounter = AtomicInteger()

    fun init(context: Context) {
        if (started) return
        started = true
        app = context.applicationContext
        prefs = app.getSharedPreferences("app", 0)
        val restored = decodeTasks(prefs.getString(KEY_TASKS, null))
        _state.update { it.copy(history = decodeSaved(prefs.getString(KEY_HISTORY, null)), tasks = restored) }
        scope.launch {
            // Account linking was removed in 1.4.0: delete any session cookies an older version saved.
            runCatching { File(app.filesDir, "cookies").deleteRecursively() }
            cleanJobFolders(restored.map { it.id }.toSet())
            try {
                // Fresh yt-dlp shipped in the app replaces the library's year-old one (old installs too).
                runCatching { YtDlpUpdater.ensureBundled(app) }.onFailure { Log.e(TAG, "bundled yt-dlp install failed", it) }
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                _state.update { it.copy(ready = true, version = version()) }
            } catch (t: Throwable) {
                Log.e(TAG, "init failed", t)
                recordError("init", t.stackTraceToString())
                _state.update { it.copy(initError = t.message ?: t.javaClass.simpleName) }
                return@launch
            }
            autoUpdateIfStale()
        }
    }

    // ---- settings -------------------------------------------------------------------------
    var settings: DlSettings
        get() = DlSettings(prefs.getInt(KEY_QUALITY, 720), prefs.getBoolean(KEY_M4A, false))
        set(v) { prefs.edit().putInt(KEY_QUALITY, v.quality).putBoolean(KEY_M4A, v.audioM4a).apply() }

    var nightly: Boolean
        get() = prefs.getBoolean(KEY_NIGHTLY, false)
        set(v) { prefs.edit().putBoolean(KEY_NIGHTLY, v).apply() }

    // ---- running yt-dlp safely -----------------------------------------------------------
    private suspend fun awaitReady() {
        val s = _state.first { it.ready || it.initError != null }
        if (!s.ready) throw IllegalStateException("Engine failed to start: ${s.initError}")
    }

    private suspend fun <T> useEngine(block: suspend () -> T): T {
        awaitReady()
        gate.withLock { active.incrementAndGet() } // waits here while an update runs
        try { return block() } finally { active.decrementAndGet() }
    }

    // ---- search ---------------------------------------------------------------------------
    /** YouTube search by name: list only (no video page), so it takes a couple of seconds. */
    private data class CachedSearch(val results: List<SearchResult>, val at: Long)
    private val searchCache = ConcurrentHashMap<String, CachedSearch>()

    suspend fun search(query: String, count: Int = 10): List<SearchResult> {
        val key = "${query.trim().lowercase()}|$count"
        searchCache[key]?.takeIf { System.currentTimeMillis() - it.at < 30 * 60_000L }?.let { return it.results }
        return searchUncached(query, count).also { if (it.isNotEmpty()) searchCache[key] = CachedSearch(it, System.currentTimeMillis()) }
    }

    private suspend fun searchUncached(query: String, count: Int): List<SearchResult> = useEngine { kotlinx.coroutines.withContext(Dispatchers.IO) {
        lastSearchId?.let { YoutubeDL.getInstance().destroyProcessById(it) } // a newer search replaces an older one
        val id = "ihe1b-search-${searchCounter.incrementAndGet()}"
        lastSearchId = id
        val req = YoutubeDLRequest("ytsearch$count:$query")
        buildSearchOptions().forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }
        val res = YoutubeDL.getInstance().execute(req, id)
        parseSearchResults(res.out)
    } }

    /**
     * Runs yt-dlp once and returns its stdout (used by ihe1b Music for lists and stream URLs).
     * Same safety as downloads: waits for the engine, never runs during an engine update.
     */
    suspend fun runYtDlp(target: String, options: List<Pair<String, String?>>): String = useEngine {
        // execute() blocks for seconds: never on the caller's thread (Music calls this from Main).
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val id = "ihe1b-music-${searchCounter.incrementAndGet()}"
            val req = YoutubeDLRequest(target)
            options.forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }
            YoutubeDL.getInstance().execute(req, id).out
        }
    }

    /** Blocking variant for code that already runs on a background thread (the player's loader). */
    fun runYtDlpBlocking(target: String, options: List<Pair<String, String?>>): String =
        kotlinx.coroutines.runBlocking { runYtDlp(target, options) }

    private val searchCounter = AtomicInteger()
    @Volatile private var lastSearchId: String? = null

    // ---- queue control --------------------------------------------------------------------
    /**
     * Adds a download. Returns false when the same link in the same format is already in the list
     * (waiting, downloading or paused). A failed copy of it is retried instead.
     */
    fun enqueue(r: DownloadRequest): Boolean = add(r).let { it == AddResult.ADDED || it == AddResult.RESUMED }

    enum class AddResult { ADDED, RESUMED, ALREADY_DOWNLOADING, ALREADY_SAVED }

    /**
     * Adds a download. Same link + format: a saved file that still exists is not downloaded again;
     * if the user deleted it, it downloads again. A paused or failed copy is resumed.
     */
    fun add(r: DownloadRequest): AddResult {
        val result = synchronized(lock) {
            val s = _state.value
            val saved = downloadStatus(emptyList(), s.history, r.url, r.mode) as? DlStatus.Saved
            if (saved != null) {
                if (fileExists(saved.item.uri)) return AddResult.ALREADY_SAVED
                val next = s.history - saved.item // file gone: forget it and download again
                prefs.edit().putString(KEY_HISTORY, encodeSaved(next)).apply()
                _state.update { it.copy(history = next) }
            }
            val same = _state.value.tasks.firstOrNull { it.request.mode == r.mode && normalizeLink(it.request.url) == normalizeLink(r.url) }
            val res = when {
                same == null -> {
                    val t = Task(id = ids.incrementAndGet(), request = r, platform = platformOf(r.url))
                    _state.update { it.copy(tasks = it.tasks + t) }
                    AddResult.ADDED
                }
                same.state == TaskState.FAILED || same.state == TaskState.PAUSED -> {
                    setState(same.id) { it.copy(state = TaskState.QUEUED, phase = TaskPhase.WAITING, error = null) }
                    AddResult.RESUMED
                }
                else -> return AddResult.ALREADY_DOWNLOADING
            }
            persist()
            res
        }
        pump()
        return result
    }

    /** True if a saved download is still on the phone (the user may have deleted it). */
    private fun fileExists(uri: String): Boolean = runCatching {
        app.contentResolver.query(android.net.Uri.parse(uri), arrayOf(android.provider.BaseColumns._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    }.getOrDefault(false)

    /** Short user message for [add]'s result. */
    fun addMessage(res: AddResult, mode: Mode): String {
        val what = if (mode == Mode.AUDIO) "Audio" else "Video"
        return when (res) {
            AddResult.ADDED -> "Downloading ${what.lowercase()}… See Downloads"
            AddResult.RESUMED -> "Download resumed"
            AddResult.ALREADY_DOWNLOADING -> "$what is already downloading. See Downloads"
            AddResult.ALREADY_SAVED -> "$what already downloaded. It's in Downloads"
        }
    }

    /**
     * Returns false when the task cannot be paused right now: while ffmpeg converts or merges, a kill
     * would leave ffmpeg running and could keep a truncated file (the library only stops python).
     */
    fun pause(id: Long): Boolean {
        synchronized(lock) {
            val t = task(id) ?: return false
            when (t.state) {
                TaskState.QUEUED -> setState(id) { it.copy(state = TaskState.PAUSED, phase = TaskPhase.WAITING, speed = null, etaSec = 0) }
                TaskState.RUNNING -> {
                    if (t.phase == TaskPhase.FINISHING || t.phase == TaskPhase.SAVING) return false
                    handles[id]?.let { h -> h.pause = true; h.processId?.let { YoutubeDL.getInstance().destroyProcessById(it) } }
                }
                else -> return false
            }
            persist()
            return true
        }
    }

    /** Continues a paused download, or retries a failed one, keeping what was already downloaded. */
    fun resume(id: Long) {
        synchronized(lock) {
            val t = task(id) ?: return
            if (t.state != TaskState.PAUSED && t.state != TaskState.FAILED) return
            setState(id) { it.copy(state = TaskState.QUEUED, phase = TaskPhase.WAITING, error = null) }
            persist()
        }
        pump()
    }

    /** Stops and removes a download (any state) and deletes its partial files. */
    fun cancel(id: Long) {
        var removed: Task? = null
        synchronized(lock) {
            val t = task(id) ?: return
            if (t.state == TaskState.RUNNING) {
                handles[id]?.let { h -> h.cancel = true; h.processId?.let { YoutubeDL.getInstance().destroyProcessById(it) } }
                return // the running coroutine removes it and cleans up
            }
            _state.update { s -> s.copy(tasks = s.tasks.filterNot { it.id == id }) }
            persist()
            removed = t
        }
        removed?.let {
            jobDir(id).deleteRecursively()
            _events.tryEmit(EngineEvent.Canceled(it.request))
        }
    }

    fun pauseAll() = _state.value.tasks.filter { it.isActive }.forEach { pause(it.id) }
    fun resumeAll() = _state.value.tasks.filter { it.state == TaskState.PAUSED }.forEach { resume(it.id) }

    /** Starts waiting tasks while there are free slots. */
    private fun pump() {
        val toStart = synchronized(lock) {
            val ids = tasksToStart(_state.value.tasks)
            ids.forEach { id ->
                handles[id] = Handle()
                setState(id) { it.copy(state = TaskState.RUNNING, phase = TaskPhase.STARTING, error = null) }
            }
            if (ids.isNotEmpty()) persist()
            ids
        }
        toStart.forEach { id -> scope.launch { run(id) } }
    }

    private suspend fun run(id: Long) {
        val h = handles[id] ?: return
        val t = task(id) ?: return
        try {
            val item = try {
                useEngine { downloadWithFallback(t, h) }
            } catch (e: Exception) {
                // A site may have changed: get the newest yt-dlp (if any) and try once more by itself.
                if (e is YoutubeDL.CanceledException || h.pause || h.cancel || isNetworkError(e.message)) throw e
                if (!canRetry(friendlyError(e.message, t.platform))) throw e // private / restricted / removed: an update won't help
                setPhase(id, TaskPhase.UPDATING)
                val updated = runCatching { doUpdate() }.getOrDefault(false)
                if (!updated || h.pause || h.cancel) throw e
                setPhase(id, TaskPhase.RETRYING)
                useEngine { downloadWithFallback(t, h, keepPartial = false) }
            }
            synchronized(lock) {
                _state.update { s -> s.copy(tasks = s.tasks.filterNot { it.id == id }, history = (listOf(item) + s.history).take(300)) }
                prefs.edit().putString(KEY_HISTORY, encodeSaved(_state.value.history)).apply()
                persist()
            }
            jobDir(id).deleteRecursively()
            _events.tryEmit(EngineEvent.Saved(item, t.request))
            Notifier.done(app, item)
        } catch (e: Throwable) {
            when {
                h.cancel -> {
                    synchronized(lock) {
                        _state.update { s -> s.copy(tasks = s.tasks.filterNot { it.id == id }) }
                        persist()
                    }
                    jobDir(id).deleteRecursively()
                    _events.tryEmit(EngineEvent.Canceled(t.request))
                }
                h.pause -> synchronized(lock) {
                    setState(id) { it.copy(state = TaskState.PAUSED, phase = TaskPhase.WAITING, speed = null, etaSec = 0) }
                    persist()
                }
                else -> {
                    Log.e(TAG, "download failed", e)
                    recordError(t.request.url, e.message ?: e.stackTraceToString())
                    val msg = friendlyError(e.message, t.platform)
                    synchronized(lock) {
                        setState(id) { it.copy(state = TaskState.FAILED, phase = TaskPhase.WAITING, speed = null, etaSec = 0, error = msg) }
                        persist()
                    }
                    _events.tryEmit(EngineEvent.Failed(msg, t.request))
                    Notifier.failed(app, t.request, msg)
                }
            }
        } finally {
            handles.remove(id)
            pump()
        }
    }

    private fun downloadWithFallback(t: Task, h: Handle, keepPartial: Boolean = true): SavedItem {
        if (t.platform != Platform.YOUTUBE) {
            return try {
                attempt(t, h, fast = false, keepPartial = keepPartial)
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Exception) {
                // Network trouble (e.g. broken IPv6): one more try over IPv4.
                if (h.pause || h.cancel || !isNetworkError(e.message)) throw e
                setPhase(t.id, TaskPhase.RETRYING)
                attempt(t, h, fast = false, keepPartial = true, ipv4 = true)
            }
        }
        // YouTube: fast path (no JS player). An occasional 403 is retried fast once; anything else
        // (or a second failure) falls back to the full, slower extraction.
        var lastError: Exception? = null
        for (i in 0 until 2) {
            try {
                return attempt(t, h, fast = true, keepPartial = keepPartial && i == 0)
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Exception) {
                if (h.pause || h.cancel) throw e
                lastError = e
                Log.w(TAG, "fast YouTube path failed (try ${i + 1})", e)
                if (e.message?.contains("HTTP Error 403") != true) break
                setPhase(t.id, TaskPhase.RETRYING)
            }
        }
        setPhase(t.id, TaskPhase.RETRYING)
        try {
            // Full method; over IPv4 when the fast path hit a network error.
            return attempt(t, h, fast = false, keepPartial = false, ipv4 = isNetworkError(lastError?.message))
        } catch (e: Exception) {
            if (e !is YoutubeDL.CanceledException) lastError?.let { e.addSuppressed(it) }
            throw e
        }
    }

    private fun attempt(t: Task, h: Handle, fast: Boolean, keepPartial: Boolean, ipv4: Boolean = false): SavedItem {
        if (h.pause || h.cancel) throw IllegalStateException("stopped before start")
        val outDir = jobDir(t.id).apply {
            if (!keepPartial) deleteRecursively() // a different method may pick other formats
            mkdirs()
        }
        val req = YoutubeDLRequest(rewriteForDownload(t.request.url))
        buildDownloadOptions(t.request.mode, outDir.absolutePath, settings, youtubeFast = fast, ipv4 = ipv4)
            .forEach { (k, v) -> if (v == null) req.addOption(k) else req.addOption(k, v) }

        var part = 0
        var lastUi = 0L
        val processId = "ihe1b-${t.id}-${processCounter.incrementAndGet()}"
        h.processId = processId
        if (h.pause || h.cancel) throw IllegalStateException("stopped before start")
        YoutubeDL.getInstance().execute(req, processId) { progress, eta, line -> runCatching { // runs on a library thread: never let it throw
            when {
                line.contains("[download] Destination:") -> {
                    part++
                    if (t.request.mode == Mode.VIDEO && part >= 2) setPhase(t.id, TaskPhase.DOWNLOADING_AUDIO)
                }
                line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]") || line.startsWith("[Metadata]") ||
                    line.startsWith("[FixupM") || line.startsWith("[VideoConvertor]") -> setPhase(t.id, TaskPhase.FINISHING)
            }
            val now = System.currentTimeMillis()
            if (progress >= 0f && (now - lastUi > 300 || progress >= 100f)) {
                lastUi = now
                val speed = parseSpeed(line)
                setState(t.id) {
                    if (it.state != TaskState.RUNNING) it else it.copy(
                        phase = if (it.phase == TaskPhase.DOWNLOADING_AUDIO) it.phase else TaskPhase.DOWNLOADING,
                        progress = progress,
                        speed = speed ?: it.speed,
                        etaSec = eta.toInt().coerceAtLeast(0),
                    )
                }
            }
        } }
        setPhase(t.id, TaskPhase.SAVING)
        val files = outDir.listFiles().orEmpty().filter { it.isFile }
        val name = pickOutputFile(files.map { it.name to it.length() }, t.request.mode)
            ?: error("yt-dlp finished but no file was produced")
        val file = File(outDir, name)
        val uri = MediaSaver.saveToDownloads(app, file)
        return SavedItem(file.name, uri.toString(), mimeTypeFor(file.name), System.currentTimeMillis(), source = t.request.url)
    }

    // ---- task-list helpers ------------------------------------------------------------------
    private fun task(id: Long) = _state.value.tasks.firstOrNull { it.id == id }

    private fun setState(id: Long, f: (Task) -> Task) =
        _state.update { s -> s.copy(tasks = s.tasks.map { if (it.id == id) f(it) else it }) }

    private fun setPhase(id: Long, phase: TaskPhase) = setState(id) {
        if (it.state != TaskState.RUNNING) it
        else it.copy(phase = phase, progress = if (phase == TaskPhase.DOWNLOADING_AUDIO) 0f else if (phase == TaskPhase.DOWNLOADING) it.progress else -1f, speed = null)
    }

    private fun persist() = prefs.edit().putString(KEY_TASKS, encodeTasks(_state.value.tasks)).apply()

    private fun jobsRoot() = File(app.cacheDir, "jobs")
    private fun jobDir(id: Long) = File(jobsRoot(), id.toString())

    /** Removes partial files that no saved task owns (and the folder of the old one-at-a-time engine). */
    private fun cleanJobFolders(keep: Set<Long>) {
        File(app.cacheDir, "job").deleteRecursively()
        jobsRoot().listFiles()?.forEach { f -> if (f.name.toLongOrNull() !in keep) f.deleteRecursively() }
    }

    // ---- history ----------------------------------------------------------------------------
    fun removeHistory(item: SavedItem) {
        val next = _state.value.history - item
        prefs.edit().putString(KEY_HISTORY, encodeSaved(next)).apply()
        _state.update { it.copy(history = next) }
    }

    // ---- engine update ------------------------------------------------------------------
    fun updateNow() = scope.launch {
        prefs.edit().remove(KEY_LAST_UPDATE).apply()
        val msg = runCatching { doUpdate() }.fold(
            onSuccess = { if (it) "Engine updated" else "Engine is up to date" },
            onFailure = { recordError("update", it.stackTraceToString()); "Update failed. Check your connection." },
        )
        _events.tryEmit(EngineEvent.Info(msg))
    }

    /** Sites change often; look for a newer yt-dlp in the background every 3 hours (a cheap check). */
    private suspend fun autoUpdateIfStale() {
        if (System.currentTimeMillis() - prefs.getLong(KEY_LAST_UPDATE, 0L) < 3 * 3600 * 1000L) return
        runCatching { doUpdate() }.onFailure { Log.w(TAG, "auto-update skipped", it) }
    }

    /** Returns true when a newer yt-dlp was installed. */
    private suspend fun doUpdate(): Boolean {
        awaitReady()
        // The version check is a single redirect: do it before blocking any work.
        val latest = YtDlpUpdater.latestTag(nightly) ?: error("could not read latest version")
        val current = YtDlpUpdater.installedVersion(app)
        if (current != null && compareVersions(latest, current) <= 0) {
            prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
            return false
        }
        return gate.withLock {
            _state.update { it.copy(updating = true) }
            try {
                while (active.get() > 0) delay(300) // let running work finish first
                val installed = YtDlpUpdater.update(app, nightly)
                prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
                installed != null
            } finally {
                _state.update { it.copy(updating = false, version = version()) }
            }
        }
    }

    private fun version(): String? = YtDlpUpdater.installedVersion(app)

    // ---- diagnostics ----------------------------------------------------------------------
    private fun recordError(context: String, detail: String) {
        val text = "${java.util.Date()}\n$context\n${detail.takeLast(6000)}"
        prefs.edit().putString(KEY_LAST_ERROR, text).apply()
    }

    fun lastError(): String? = prefs.getString(KEY_LAST_ERROR, null)
    fun clearLastError() = prefs.edit().remove(KEY_LAST_ERROR).apply()

    private const val KEY_HISTORY = "history"
    private const val KEY_TASKS = "tasks"
    private const val KEY_LAST_UPDATE = "last_engine_update"
    private const val KEY_QUALITY = "quality"
    private const val KEY_M4A = "audio_m4a"
    private const val KEY_NIGHTLY = "nightly"
    private const val KEY_LAST_ERROR = "last_error"
}
