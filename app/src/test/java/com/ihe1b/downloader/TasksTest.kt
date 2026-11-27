package com.ihe1b.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TasksTest {
    private fun req(url: String = "https://youtu.be/x", mode: Mode = Mode.VIDEO) = DownloadRequest(url, "Song", null, mode)
    private fun task(id: Long, state: TaskState, mode: Mode = Mode.VIDEO) = Task(id, req(mode = mode), Platform.YOUTUBE, state)

    @Test fun parsesSpeedFromYtDlpLines() {
        assertEquals("3.4 MB/s", parseSpeed("[download]  45.3% of ~  41.60MiB at    3.36MiB/s ETA 00:07 (frag 12/40)"))
        assertEquals("950 KB/s", parseSpeed("[download]  10.0% of 4.35MiB at  950.12KiB/s ETA 00:04"))
        assertEquals("1.8 MB/s", parseSpeed("[download] 100% of 39.99MiB at 1.84MiB/s"))
        assertNull(parseSpeed("[download]  10.0% of 4.35MiB at Unknown B/s ETA Unknown"))
        assertNull(parseSpeed("[Merger] Merging formats"))
        // seen on the PC when resuming a paused download: already-downloaded fragments report zero speed
        assertNull(parseSpeed("[download]   3.8% of ~  34.73MiB at      0.00B/s ETA Unknown (frag 3/53)"))
    }

    @Test fun statusLines() {
        val t = task(1, TaskState.RUNNING).copy(phase = TaskPhase.DOWNLOADING, progress = 45f, speed = "3.4 MB/s", etaSec = 12)
        assertEquals("45% · 3.4 MB/s · 0:12 left", statusLine(t))
        assertEquals("Audio 10%", statusLine(t.copy(phase = TaskPhase.DOWNLOADING_AUDIO, progress = 10f, speed = null, etaSec = 0)))
        assertEquals("Paused · 45%", statusLine(t.copy(state = TaskState.PAUSED)))
        assertEquals("Waiting", statusLine(t.copy(state = TaskState.QUEUED)))
        assertEquals("No internet connection", statusLine(t.copy(state = TaskState.FAILED, error = "No internet connection")))
        assertEquals("Converting…", statusLine(task(2, TaskState.RUNNING, Mode.AUDIO).copy(phase = TaskPhase.FINISHING)))
        assertEquals("Starting…", statusLine(task(3, TaskState.RUNNING)))
    }

    @Test fun tasksSurviveRestartAsPaused() {
        val list = listOf(
            task(1, TaskState.RUNNING).copy(progress = 30f),
            task(2, TaskState.QUEUED, Mode.AUDIO),
            task(3, TaskState.PAUSED),
            task(4, TaskState.FAILED).copy(error = "Unsupported link"),
        )
        val back = decodeTasks(encodeTasks(list))
        assertEquals(4, back.size)
        assertEquals(listOf(TaskState.PAUSED, TaskState.PAUSED, TaskState.PAUSED, TaskState.FAILED), back.map { it.state })
        assertEquals(30f, back[0].progress)
        assertEquals(Mode.AUDIO, back[1].request.mode)
        assertEquals("Unsupported link", back[3].error)
        assertEquals(emptyList<Task>(), decodeTasks(null))
        assertEquals(emptyList<Task>(), decodeTasks("garbage\nmore garbage"))
    }

    @Test fun startsAtMostThreeAtOnce() {
        val list = (1L..6L).map { task(it, TaskState.QUEUED) }
        assertEquals(listOf(1L, 2L, 3L), tasksToStart(list))
        val twoRunning = list.mapIndexed { i, t -> if (i < 2) t.copy(state = TaskState.RUNNING) else t }
        assertEquals(listOf(3L), tasksToStart(twoRunning))
        val paused = list.map { it.copy(state = TaskState.PAUSED) }
        assertTrue(tasksToStart(paused).isEmpty())
    }
}
