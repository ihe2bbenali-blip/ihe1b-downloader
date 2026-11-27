package com.ihe1b.downloader.music

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ihe1b.downloader.MainActivity

/**
 * Background playback: owns the MediaSession for [MusicPlayer]'s player, so Android shows the media
 * notification and lock-screen controls (play/pause, next, previous) and keeps music playing when
 * the user leaves the app or turns the screen off. Audio focus, calls and unplugged headphones are
 * handled by the player itself.
 */
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 3,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(EXTRA_OPEN_MUSIC, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val s = MediaSession.Builder(this, MusicPlayer.player(this)).setSessionActivity(open).build()
        session = s
        // The app talks to the player directly (no MediaController), so onGetSession is never called:
        // register the session ourselves, otherwise Media3 never shows the media notification.
        addSession(s)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away: keep playing if music is on, otherwise stop the service. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        session?.release()
        session = null
        MusicPlayer.release()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_MUSIC = "open_music"
    }
}
