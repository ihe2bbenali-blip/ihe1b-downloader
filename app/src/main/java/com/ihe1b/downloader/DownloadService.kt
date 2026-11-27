package com.ihe1b.downloader

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Keeps the app alive while downloads are waiting or running (leaving the app or locking the phone
 * does not stop them) and shows progress in the notification. The work itself happens in [Engine].
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastNotify = 0L
    private var collecting = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            ServiceCompat.startForeground(
                this, Notifier.ONGOING_ID, Notifier.ongoing(this, Engine.state.value.tasks),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } catch (t: Throwable) {
            // Downloads still run while the app is open; stop cleanly so Android never flags a
            // "service did not start in time" crash.
            Log.w("IHE1B", "could not start foreground", t)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!collecting) {
            collecting = true
            scope.launch {
                Engine.state.collectLatest { s ->
                    if (s.tasks.none { it.isActive }) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastNotify > 700) {
                            lastNotify = now
                            getSystemService(NotificationManager::class.java)
                                .notify(Notifier.ONGOING_ID, Notifier.ongoing(this@DownloadService, s.tasks))
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
            } catch (t: Throwable) {
                Log.w("IHE1B", "service start refused", t)
            }
        }
    }
}
