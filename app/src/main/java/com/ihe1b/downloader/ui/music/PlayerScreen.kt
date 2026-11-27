package com.ihe1b.downloader.ui.music

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.ihe1b.downloader.Mode
import com.ihe1b.downloader.R
import com.ihe1b.downloader.formatDuration
import com.ihe1b.downloader.music.ItemKind
import com.ihe1b.downloader.music.MusicPlayer
import com.ihe1b.downloader.music.PlayerUi
import com.ihe1b.downloader.ui.C
import com.ihe1b.downloader.ui.pressable

private fun ms(v: Long) = formatDuration((v / 1000).toInt()).ifEmpty { "0:00" }

/** Small bar above the bottom navigation while something is loaded. Tap to open the player. */
@Composable
fun MiniPlayer(p: PlayerUi, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val item = p.current ?: return
    Column(
        modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF241638), Color(0xFF15111F)))).clickable(onClick = onOpen),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            NetImage(item.artwork, Modifier.size(44.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, color = C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p.error != null) p.error else item.channel, color = if (p.error != null) Color(0xFFF87171) else C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (p.buffering) CircularProgressIndicator(color = C.PurpleLight, strokeWidth = 2.dp, modifier = Modifier.size(22.dp).padding(2.dp))
            PlayPause(p.playing, 40) { MusicPlayer.toggle() }
            Icon(painterResource(R.drawable.ic_skip_next), "Next", tint = C.Text, modifier = Modifier.size(38.dp).pressable { MusicPlayer.next() }.padding(7.dp))
        }
        val frac = if (p.durationMs > 0) (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(2.dp).background(C.Stroke)) { Box(Modifier.fillMaxWidth(frac).height(2.dp).background(C.PurpleLight)) }
    }
}

@Composable
private fun PlayPause(playing: Boolean, size: Int, onClick: () -> Unit) {
    Icon(
        if (playing) painterResource(R.drawable.ic_pause) else androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.PlayArrow),
        if (playing) "Pause" else "Play", tint = C.Text, modifier = Modifier.size(size.dp).pressable(onClick = onClick).padding((size / 6).dp),
    )
}

/** Full player: artwork or video, seek bar, controls, queue, like, add to playlist, download, sleep timer. */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    p: PlayerUi,
    liked: Boolean,
    onClose: () -> Unit,
    onLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: (Mode) -> Unit,
    audioStatus: com.ihe1b.downloader.DlStatus = com.ihe1b.downloader.DlStatus.None,
    videoStatus: com.ihe1b.downloader.DlStatus = com.ihe1b.downloader.DlStatus.None,
) {
    val ctx = LocalContext.current
    val item = p.current
    var seeking by remember { mutableStateOf(false) }
    var seekValue by remember { mutableFloatStateOf(0f) }
    var sleepMenu by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }

    // Fullscreen video: landscape while open, back to normal when leaving.
    DisposableEffect(fullscreen) {
        val act = ctx as? Activity
        if (fullscreen) act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (fullscreen) act?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    if (fullscreen && (p.videoMode || item?.kind == ItemKind.LOCAL)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { PlayerView(it).apply { player = MusicPlayer.player(it); useController = true } }, modifier = Modifier.fillMaxSize())
            Icon(Icons.Filled.Close, "Exit fullscreen", tint = Color.White, modifier = Modifier.statusBarsPadding().padding(8.dp).size(40.dp).pressable { fullscreen = false }.padding(8.dp))
        }
        return
    }

    Column(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2A0E4F), Color.Black, Color.Black)))
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.KeyboardArrowDown, "Close player", tint = C.Text, modifier = Modifier.size(44.dp).pressable(onClick = onClose).padding(8.dp))
            Spacer(Modifier.weight(1f))
            if (item?.kind == ItemKind.VIDEO) {
                Row(Modifier.clip(RoundedCornerShape(50)).background(C.SurfaceHi)) {
                    listOf(false to "Song", true to "Video").forEach { (v, label) ->
                        Text(
                            label, color = if (p.videoMode == v) Color.Black else C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (p.videoMode == v) Color.White else Color.Transparent)
                                .pressable { MusicPlayer.setVideoMode(ctx, v) }.padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box {
                Text(
                    if (p.sleepEndsAt != null) "Sleep ✓" else "Sleep", color = if (p.sleepEndsAt != null) C.PurpleLight else C.TextDim, fontSize = 13.sp,
                    modifier = Modifier.pressable { sleepMenu = true }.padding(10.dp),
                )
                DropdownMenu(expanded = sleepMenu, onDismissRequest = { sleepMenu = false }, modifier = Modifier.background(C.SurfaceHi)) {
                    listOf(15, 30, 45, 60).forEach { m ->
                        DropdownMenuItem(text = { Text("Stop in $m min", color = C.Text) }, onClick = { sleepMenu = false; MusicPlayer.sleepIn(m) })
                    }
                    if (p.sleepEndsAt != null) DropdownMenuItem(text = { Text("Turn off timer", color = C.Text) }, onClick = { sleepMenu = false; MusicPlayer.sleepIn(null) })
                }
            }
        }

        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                // A downloaded video file plays with its picture.
                val showVideo = p.videoMode || (item?.kind == ItemKind.LOCAL && item.channel == "Video file")
                Box(Modifier.padding(horizontal = 24.dp, vertical = 12.dp).fillMaxWidth().aspectRatio(if (showVideo) 16f / 9f else 1f).clip(RoundedCornerShape(18.dp)).background(C.Surface), contentAlignment = Alignment.Center) {
                    if (showVideo) {
                        AndroidView(factory = { PlayerView(it).apply { player = MusicPlayer.player(it); useController = false } }, modifier = Modifier.fillMaxSize())
                        Text("Fullscreen", color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.6f)).pressable { fullscreen = true }.padding(horizontal = 10.dp, vertical = 5.dp))
                    } else {
                        NetImage(item?.artwork, Modifier.fillMaxSize(), placeholderIcon = R.drawable.ic_music)
                    }
                    if (p.loadingVideo || (p.buffering && !p.playing)) CircularProgressIndicator(color = C.PurpleLight)
                }
            }
            item {
                Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item?.title ?: "", color = C.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item?.channel ?: "", color = C.TextDim, fontSize = 14.sp, maxLines = 1)
                    }
                    if (item != null && item.kind != ItemKind.LOCAL) Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Like",
                        tint = if (liked) C.PurpleLight else C.TextDim, modifier = Modifier.size(42.dp).pressable(onClick = onLike).padding(8.dp),
                    )
                }
                p.error?.let { Text(it, color = Color(0xFFF87171), fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) }
            }
            item {
                val dur = p.durationMs.coerceAtLeast(1)
                Slider(
                    value = if (seeking) seekValue else (p.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    onValueChange = { seeking = true; seekValue = it },
                    onValueChangeFinished = { MusicPlayer.seekTo((seekValue * dur).toLong()); seeking = false },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = C.PurpleLight, inactiveTrackColor = C.Stroke),
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
                Row(Modifier.padding(horizontal = 24.dp)) {
                    Text(ms(p.positionMs), color = C.TextMute, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(ms(p.durationMs), color = C.TextMute, fontSize = 12.sp)
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_shuffle), "Shuffle", tint = if (p.shuffle) C.PurpleLight else C.TextDim, modifier = Modifier.size(44.dp).pressable { MusicPlayer.setShuffle(!p.shuffle) }.padding(10.dp))
                    Icon(painterResource(R.drawable.ic_skip_previous), "Previous", tint = C.Text, modifier = Modifier.size(52.dp).pressable { MusicPlayer.previous() }.padding(10.dp))
                    Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                        Icon(
                            if (p.playing) painterResource(R.drawable.ic_pause) else androidx.compose.ui.graphics.vector.rememberVectorPainter(Icons.Filled.PlayArrow),
                            if (p.playing) "Pause" else "Play", tint = Color.Black, modifier = Modifier.size(72.dp).pressable { MusicPlayer.toggle() }.padding(18.dp),
                        )
                    }
                    Icon(painterResource(R.drawable.ic_skip_next), "Next", tint = C.Text, modifier = Modifier.size(52.dp).pressable { MusicPlayer.next() }.padding(10.dp))
                    Icon(
                        painterResource(if (p.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat), "Repeat",
                        tint = if (p.repeat != Player.REPEAT_MODE_OFF) C.PurpleLight else C.TextDim, modifier = Modifier.size(44.dp).pressable { MusicPlayer.cycleRepeat() }.padding(10.dp),
                    )
                }
            }
            if (item != null && item.kind == ItemKind.VIDEO) item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallPill("Add to playlist", onClick = onAddToPlaylist)
                    SmallPill(
                        com.ihe1b.downloader.downloadLabel("Download audio", "Audio ✓", audioStatus).let { if (audioStatus is com.ihe1b.downloader.DlStatus.InList && it.endsWith("%")) "Audio $it" else it },
                        primary = audioStatus is com.ihe1b.downloader.DlStatus.Saved,
                    ) { onDownload(Mode.AUDIO) }
                    SmallPill(
                        com.ihe1b.downloader.downloadLabel("Video", "Video ✓", videoStatus).let { if (videoStatus is com.ihe1b.downloader.DlStatus.InList && it.endsWith("%")) "Video $it" else it },
                        primary = videoStatus is com.ihe1b.downloader.DlStatus.Saved,
                    ) { onDownload(Mode.VIDEO) }
                }
            }
            if (p.queue.size > 1) {
                item { Text("Up next", color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 6.dp)) }
                itemsIndexed(p.queue, key = { i, it -> "$i-${it.id}" }) { i, q ->
                    Row(Modifier.fillMaxWidth().clickable { MusicPlayer.skipTo(i) }.padding(horizontal = 24.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        NetImage(q.thumb ?: q.artwork, Modifier.size(width = 64.dp, height = 40.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(q.title, color = if (i == p.index) C.PurpleLight else C.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (q.channel.isNotBlank()) Text(q.channel, color = C.TextMute, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }
            }
            item {
                Text(
                    "Plays in the background and with the screen off. Use the notification or lock screen to control it.",
                    color = C.TextMute, fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
    }
}
