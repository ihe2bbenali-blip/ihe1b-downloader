package com.ihe1b.downloader.music

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUi(
    val current: MusicItem? = null,
    val queue: List<MusicItem> = emptyList(),
    val index: Int = 0,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val videoMode: Boolean = false,
    val loadingVideo: Boolean = false,
    val error: String? = null,
    val sleepEndsAt: Long? = null,
)

/**
 * The music player for the whole app (one ExoPlayer, used by the screens and by [MusicService],
 * which shows the media notification and lock-screen controls and keeps playing with the screen
 * off). Must be used from the main thread.
 *
 * YouTube items are queued as "ihe1b://yt/<id>"; their audio link is fetched by the engine only when
 * that item is about to play, so long queues start instantly. Video mode merges a video stream and
 * an audio stream for the current item.
 */
@OptIn(UnstableApi::class)
object MusicPlayer {
    private const val TAG = "IHE1B"
    private const val EXTRA_VIDEO_URL = "video_url"
    private const val EXTRA_AUDIO_URL = "audio_url"
    private const val EXTRA_UA = "ua"

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui

    private var exo: ExoPlayer? = null
    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var sleepJob: Job? = null
    private var retriedFor: String? = null

    fun player(ctx: Context): ExoPlayer {
        exo?.let { return it }
        app = ctx.applicationContext
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
        val upstream = DefaultDataSource.Factory(app, http)
        // ihe1b://yt/<id> -> real audio link, fetched on the loader thread right before playing.
        val resolving = ResolvingDataSource.Factory(upstream) { spec ->
            val uri = spec.uri
            if (uri.scheme == "ihe1b" && uri.host == "yt") {
                val id = uri.lastPathSegment ?: throw IllegalStateException("bad id")
                val s = YtCatalog.resolveBlocking(id, video = false)
                val headers = s.userAgent?.let { mapOf("User-Agent" to it) } ?: emptyMap()
                spec.buildUpon().setUri(Uri.parse(s.audioUrl)).setHttpRequestHeaders(headers).build()
            } else spec
        }
        val defaultFactory = DefaultMediaSourceFactory(resolving)
        val factory = object : MediaSource.Factory {
            override fun setDrmSessionManagerProvider(p: DrmSessionManagerProvider) = apply { defaultFactory.setDrmSessionManagerProvider(p) }
            override fun setLoadErrorHandlingPolicy(p: LoadErrorHandlingPolicy) = apply { defaultFactory.setLoadErrorHandlingPolicy(p) }
            override fun getSupportedTypes(): IntArray = defaultFactory.supportedTypes
            override fun createMediaSource(item: MediaItem): MediaSource {
                val extras = item.requestMetadata.extras
                val v = extras?.getString(EXTRA_VIDEO_URL)
                val a = extras?.getString(EXTRA_AUDIO_URL)
                if (v != null && a != null) {
                    // Video mode: video-only + audio-only streams played together.
                    val ua = extras.getString(EXTRA_UA)
                    val f = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).apply { ua?.let { setUserAgent(it) } }
                    val progressive = ProgressiveMediaSource.Factory(f)
                    return MergingMediaSource(
                        progressive.createMediaSource(MediaItem.fromUri(v)),
                        progressive.createMediaSource(MediaItem.fromUri(a)),
                    )
                }
                return defaultFactory.createMediaSource(item)
            }
        }
        val p = ExoPlayer.Builder(app)
            .setMediaSourceFactory(factory)
            // Start after 1 s of audio instead of 2.5 s (music streams are small; rebuffers are rare).
            .setLoadControl(androidx.media3.exoplayer.DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 50_000, 1_000, 2_000).build())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true) // audio focus: pauses for calls / other apps
            .setHandleAudioBecomingNoisy(true) // headphones unplugged -> pause
            .setWakeMode(C.WAKE_MODE_NETWORK) // keep playing with the screen off
            .build()
        p.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = sync()
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                current()?.let { MusicStore.addHistory(it) }
                // Fetch the next song's link now, so "next" (or auto-advance) starts without waiting.
                val next = p.nextMediaItemIndex.takeIf { it >= 0 }?.let { _ui.value.queue.getOrNull(it) }
                if (next?.kind == ItemKind.VIDEO) YtCatalog.prefetch(listOf(next.id))
                _ui.update { it.copy(error = null) }
                sync()
            }
            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "playback error", error)
                val item = current()
                // A stale YouTube link: refresh it once and continue from the same spot.
                if (item != null && item.kind == ItemKind.VIDEO && retriedFor != item.id) {
                    retriedFor = item.id
                    YtCatalog.forget(item.id)
                    val pos = p.currentPosition
                    p.prepare(); p.seekTo(pos); p.play()
                    return
                }
                _ui.update { it.copy(error = "Can't play this one. Try another.", buffering = false) }
            }
        })
        exo = p
        return p
    }

    private fun current(): MusicItem? = _ui.value.queue.getOrNull(exo?.currentMediaItemIndex ?: -1)

    private fun toMediaItem(item: MusicItem): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.channel.ifBlank { null })
            .setArtworkUri(item.artwork?.let { Uri.parse(it) })
            .build()
        val uri = if (item.kind == ItemKind.LOCAL) Uri.parse(item.id) else Uri.parse("ihe1b://yt/${item.id}")
        return MediaItem.Builder().setMediaId(item.kind.name + ":" + item.id).setUri(uri).setMediaMetadata(meta).build()
    }

    /** Plays [items] starting at [start]. Only videos and downloaded files are playable. */
    fun play(ctx: Context, items: List<MusicItem>, start: Int = 0, shuffle: Boolean = false) {
        val playable = items.filter { it.playable }
        if (playable.isEmpty()) return
        val first = items.getOrNull(start)?.let { s -> playable.indexOfFirst { it.id == s.id } }?.coerceAtLeast(0) ?: 0
        val p = player(ctx)
        retriedFor = null
        _ui.update { it.copy(queue = playable, index = first, videoMode = false, error = null) }
        p.shuffleModeEnabled = shuffle
        p.setMediaItems(playable.map { toMediaItem(it) }, first, 0L)
        p.prepare()
        p.play()
        ensureService(ctx)
        startTicker()
    }

    fun addToQueue(ctx: Context, item: MusicItem) {
        if (!item.playable) return
        val p = player(ctx)
        if (_ui.value.queue.isEmpty()) { play(ctx, listOf(item)); return }
        p.addMediaItem(toMediaItem(item))
        _ui.update { it.copy(queue = it.queue + item) }
    }

    fun toggle() { exo?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun next() { exo?.seekToNextMediaItem() }
    fun previous() { exo?.seekToPrevious() }
    fun seekTo(ms: Long) { exo?.seekTo(ms) }
    fun skipTo(index: Int) { exo?.let { if (index in 0 until it.mediaItemCount) { it.seekTo(index, 0); it.play() } } }
    fun setShuffle(on: Boolean) { exo?.shuffleModeEnabled = on; sync() }
    fun cycleRepeat() {
        exo?.let { it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } }
        sync()
    }

    /** Stops playback and clears the queue (the notification goes away). */
    fun stop() {
        exo?.let { it.stop(); it.clearMediaItems() }
        sleepJob?.cancel()
        _ui.value = PlayerUi()
    }

    /** Switches the current YouTube item between audio and video (keeps the position). */
    fun setVideoMode(ctx: Context, on: Boolean) {
        val p = player(ctx)
        val item = current() ?: return
        if (item.kind != ItemKind.VIDEO || on == _ui.value.videoMode) return
        val index = p.currentMediaItemIndex
        val pos = p.currentPosition
        if (!on) {
            p.replaceMediaItem(index, toMediaItem(item)); p.seekTo(index, pos)
            _ui.update { it.copy(videoMode = false) }
            return
        }
        _ui.update { it.copy(loadingVideo = true, error = null) }
        scope.launch {
            val streams = runCatching { withContext(Dispatchers.IO) { YtCatalog.resolveBlocking(item.id, video = true) } }.getOrNull()
            if (streams?.videoUrl == null || current()?.id != item.id) {
                _ui.update { it.copy(loadingVideo = false, error = if (streams == null) "Video isn't available. Audio keeps playing." else it.error) }
                return@launch
            }
            val extras = Bundle().apply {
                putString(EXTRA_VIDEO_URL, streams.videoUrl); putString(EXTRA_AUDIO_URL, streams.audioUrl); putString(EXTRA_UA, streams.userAgent)
            }
            // A different URI is required: with the same URI, Media3 treats the new item as an update of
            // the playing one, keeps the audio-only source, and the video never appears.
            val videoItem = toMediaItem(item).buildUpon()
                .setUri(Uri.parse("ihe1b://ytvideo/${item.id}"))
                .setMediaId("VIDEO_MODE:" + item.id)
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(extras).build()).build()
            val i = p.currentMediaItemIndex
            val position = p.currentPosition
            p.replaceMediaItem(i, videoItem)
            p.seekTo(i, position)
            _ui.update { it.copy(videoMode = true, loadingVideo = false) }
        }
    }

    // ---- sleep timer ----
    fun sleepIn(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) { _ui.update { it.copy(sleepEndsAt = null) }; return }
        val end = System.currentTimeMillis() + minutes * 60_000L
        _ui.update { it.copy(sleepEndsAt = end) }
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            exo?.pause()
            _ui.update { it.copy(sleepEndsAt = null) }
        }
    }

    // ---- state ----
    private fun sync() {
        val p = exo ?: return
        main.post {
            _ui.update {
                it.copy(
                    index = p.currentMediaItemIndex,
                    current = it.queue.getOrNull(p.currentMediaItemIndex),
                    playing = p.isPlaying,
                    buffering = p.playbackState == Player.STATE_BUFFERING,
                    positionMs = p.currentPosition.coerceAtLeast(0),
                    durationMs = p.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0,
                    shuffle = p.shuffleModeEnabled,
                    repeat = p.repeatMode,
                )
            }
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                if (exo?.isPlaying == true) sync()
                delay(500)
            }
        }
    }

    /**
     * Plain startService (playback always starts from a screen, so the app is in the foreground).
     * Media3 then moves the service to the foreground itself as soon as the player is playing; a
     * startForegroundService here could time out while the first song is still being fetched.
     */
    private fun ensureService(ctx: Context) {
        runCatching { ctx.startService(Intent(ctx, MusicService::class.java)) }
            .onFailure { Log.w(TAG, "music service not started", it) }
    }

    /** Called by [MusicService] when it is destroyed: free the player. */
    internal fun release() {
        ticker?.cancel(); sleepJob?.cancel()
        exo?.release()
        exo = null
        _ui.value = PlayerUi()
    }
}
