package com.ihe1b.downloader

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * All notifications in one place. "Done"/"Failed" notices are posted by the engine itself, so they
 * still appear when the download was started from the floating popup and the app is not open.
 */
object Notifier {
    const val CHANNEL = "downloads"
    const val ONGOING_ID = 1
    const val EXTRA_OPEN_DOWNLOADS = "open_downloads"

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    fun openAppIntent(ctx: Context, downloads: Boolean = true): PendingIntent = PendingIntent.getActivity(
        ctx, if (downloads) 1 else 0,
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_OPEN_DOWNLOADS, downloads),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The foreground-service notification: what is downloading right now. */
    fun ongoing(ctx: Context, tasks: List<Task>): Notification {
        val running = tasks.filter { it.state == TaskState.RUNNING }
        val waiting = tasks.count { it.state == TaskState.QUEUED }
        val first = running.firstOrNull()
        val title = when {
            running.size > 1 -> "Downloading ${running.size} files"
            first != null -> first.request.title.ifBlank { "Downloading" }
            else -> "Waiting to download"
        }
        val text = buildList {
            first?.let { add(statusLine(it)) }
            if (waiting > 0) add("$waiting waiting")
        }.joinToString(" · ")
        val b = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent(ctx))
        val p = first?.progress ?: -1f
        if (running.size == 1 && p in 0f..100f) b.setProgress(100, p.toInt(), false) else b.setProgress(0, 0, true)
        return b.build()
    }

    fun done(ctx: Context, item: SavedItem) = post(ctx, "Download complete", item.name)

    fun failed(ctx: Context, request: DownloadRequest, message: String) =
        post(ctx, "Download failed", "${request.title} — $message")

    private fun post(ctx: Context, title: String, text: String) {
        runCatching {
            nm(ctx).notify(
                (System.nanoTime() % 1_000_000).toInt() + 100,
                NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(openAppIntent(ctx))
                    .setAutoCancel(true)
                    .build(),
            )
        } // no notification permission: the in-app list still shows the result
    }
}
