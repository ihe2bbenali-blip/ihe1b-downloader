package com.ihe1b.downloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import java.io.File

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashRecorder()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(Notifier.CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW),
        )
        Engine.init(this)
        com.ihe1b.downloader.music.MusicStore.init(this)
        com.ihe1b.downloader.music.YouTubeAccount.init(this)
    }

    /** Saves the stack trace of any crash so the next launch can show it (Settings > Error log). */
    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { crashFile(this).writeText("${java.util.Date()}\n${thread.name}\n${error.stackTraceToString()}") }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        fun crashFile(app: Application) = File(app.filesDir, "last_crash.txt")
    }
}
