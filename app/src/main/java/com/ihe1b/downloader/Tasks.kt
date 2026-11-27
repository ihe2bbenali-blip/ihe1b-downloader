package com.ihe1b.downloader

/**
 * Download-manager model (pure Kotlin, unit-tested): one [Task] per download in the queue.
 * The engine keeps them in [EngineState.tasks]; finished downloads move to the history.
 */

data class DownloadRequest(val url: String, val title: String, val thumbUrl: String?, val mode: Mode)

enum class TaskState { QUEUED, RUNNING, PAUSED, FAILED }

/** What a running task is doing right now (drives the short status line). */
enum class TaskPhase { WAITING, STARTING, DOWNLOADING, DOWNLOADING_AUDIO, FINISHING, SAVING, RETRYING, UPDATING }

data class Task(
    val id: Long,
    val request: DownloadRequest,
    val platform: Platform,
    val state: TaskState = TaskState.QUEUED,
    val phase: TaskPhase = TaskPhase.WAITING,
    val progress: Float = -1f, // 0..100, negative = unknown
    val speed: String? = null, // e.g. "3.4 MB/s"
    val etaSec: Int = 0,
    val error: String? = null,
)

val Task.isActive get() = state == TaskState.QUEUED || state == TaskState.RUNNING

/** Where a link stands for one format: not downloaded, in the download list, or already saved. */
sealed interface DlStatus {
    data object None : DlStatus
    data class InList(val task: Task) : DlStatus
    data class Saved(val item: SavedItem) : DlStatus
}

/** Same link (tracking params ignored) and same format (audio/video). */
fun downloadStatus(tasks: List<Task>, history: List<SavedItem>, url: String, mode: Mode): DlStatus {
    val key = normalizeLink(url)
    tasks.firstOrNull { it.request.mode == mode && normalizeLink(it.request.url) == key }?.let { return DlStatus.InList(it) }
    history.firstOrNull { it.source.isNotEmpty() && normalizeLink(it.source) == key && it.mime.startsWith("audio") == (mode == Mode.AUDIO) }
        ?.let { return DlStatus.Saved(it) }
    return DlStatus.None
}

/** Button text for a download button, e.g. "Downloading 45%" or "Audio saved ✓". */
fun downloadLabel(base: String, savedLabel: String, st: DlStatus): String = when (st) {
    DlStatus.None -> base
    is DlStatus.Saved -> savedLabel
    is DlStatus.InList -> when (st.task.state) {
        TaskState.FAILED -> "Retry"
        TaskState.PAUSED -> "Paused"
        TaskState.QUEUED -> "Waiting…"
        TaskState.RUNNING -> if (st.task.progress in 0f..100f) "${st.task.progress.toInt()}%" else "Downloading…"
    }
}

/** Max downloads at the same time. Each one is its own yt-dlp process. */
const val MAX_PARALLEL_DOWNLOADS = 3

private val speedRegex = Regex("""\bat\s+~?\s*([\d.]+)\s*([KMGT]?)i?B/s""")

/** Speed from a yt-dlp progress line ("… at 3.36MiB/s ETA 00:07"), as "3.4 MB/s"; null if unknown. */
fun parseSpeed(line: String): String? {
    val m = speedRegex.find(line) ?: return null
    val value = m.groupValues[1].toDoubleOrNull()?.takeIf { it > 0.0 } ?: return null // resumed fragments report 0.00B/s
    val unit = m.groupValues[2]
    val text = if (value >= 100 || unit.isEmpty()) "%.0f".format(java.util.Locale.US, value) else "%.1f".format(java.util.Locale.US, value)
    return "$text ${unit}B/s"
}

/** Short English status line for a task, e.g. "45% · 3.4 MB/s · 0:12 left". */
fun statusLine(t: Task): String {
    val pct = if (t.progress in 0f..100f) "${t.progress.toInt()}%" else null
    return when (t.state) {
        TaskState.QUEUED -> "Waiting"
        TaskState.PAUSED -> listOfNotNull("Paused", pct).joinToString(" · ")
        TaskState.FAILED -> t.error ?: "Failed"
        TaskState.RUNNING -> when (t.phase) {
            TaskPhase.WAITING, TaskPhase.STARTING -> "Starting…"
            TaskPhase.UPDATING -> "Updating engine…"
            TaskPhase.RETRYING -> "Retrying…"
            TaskPhase.FINISHING -> if (t.request.mode == Mode.AUDIO) "Converting…" else "Finishing…"
            TaskPhase.SAVING -> "Saving…"
            TaskPhase.DOWNLOADING, TaskPhase.DOWNLOADING_AUDIO -> {
                val parts = mutableListOf<String>()
                val head = if (t.phase == TaskPhase.DOWNLOADING_AUDIO) "Audio" else null
                listOfNotNull(head, pct ?: "Downloading").joinToString(" ").let { parts += it }
                t.speed?.let { parts += it }
                if (t.etaSec > 0) parts += "${formatDuration(t.etaSec)} left"
                parts.joinToString(" · ")
            }
        }
    }
}

// ---- persistence (so paused / waiting downloads survive the app being closed) -------------------

private const val F = '\u001F'

private fun clean(s: String?) = s.orEmpty().replace(F, ' ').replace('\n', ' ')

fun encodeTasks(tasks: List<Task>): String = tasks.joinToString("\n") { t ->
    listOf(
        t.id.toString(), clean(t.request.url), clean(t.request.title), clean(t.request.thumbUrl),
        t.request.mode.name, t.state.name, t.progress.toString(), clean(t.error),
    ).joinToString(F.toString())
}

/**
 * Restores saved tasks. Anything that was running or waiting when the app closed comes back as
 * PAUSED, so nothing starts using data by itself; the user taps Resume.
 */
fun decodeTasks(text: String?): List<Task> = text.orEmpty().lines().mapNotNull { line ->
    val p = line.split(F)
    if (p.size != 8) return@mapNotNull null
    val id = p[0].toLongOrNull() ?: return@mapNotNull null
    val mode = runCatching { Mode.valueOf(p[4]) }.getOrNull() ?: return@mapNotNull null
    val saved = runCatching { TaskState.valueOf(p[5]) }.getOrNull() ?: return@mapNotNull null
    val url = p[1].takeIf { it.isNotBlank() } ?: return@mapNotNull null
    Task(
        id = id,
        request = DownloadRequest(url, p[2], p[3].takeIf { it.isNotBlank() }, mode),
        platform = platformOf(url),
        state = if (saved == TaskState.FAILED) TaskState.FAILED else TaskState.PAUSED,
        progress = p[6].toFloatOrNull() ?: -1f,
        error = p[7].takeIf { it.isNotBlank() },
    )
}.distinctBy { it.id }

/** Ids of QUEUED tasks to start now, oldest first, without going over [max] running downloads. */
fun tasksToStart(tasks: List<Task>, max: Int = MAX_PARALLEL_DOWNLOADS): List<Long> {
    val free = max - tasks.count { it.state == TaskState.RUNNING }
    if (free <= 0) return emptyList()
    return tasks.filter { it.state == TaskState.QUEUED }.take(free).map { it.id }
}
