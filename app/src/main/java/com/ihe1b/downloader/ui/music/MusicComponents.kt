package com.ihe1b.downloader.ui.music

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.Net
import com.ihe1b.downloader.R
import com.ihe1b.downloader.formatDuration
import com.ihe1b.downloader.music.ItemKind
import com.ihe1b.downloader.music.ListState
import com.ihe1b.downloader.music.LocalPlaylist
import com.ihe1b.downloader.music.MusicItem
import com.ihe1b.downloader.ui.C
import com.ihe1b.downloader.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---- images (small memory cache, never crashes on a bad picture) ----------------------------------

private val imageCache = LruCache<String, ImageBitmap>(80)

@Composable
fun NetImage(url: String?, modifier: Modifier, round: Boolean = false, placeholderIcon: Int = R.drawable.ic_music) {
    val img by produceState<ImageBitmap?>(imageCache.get(url.orEmpty()), url) {
        if (url != null && value == null) {
            value = withContext(Dispatchers.IO) { Net.bitmap(url, 360)?.asImageBitmap() }?.also { imageCache.put(url, it) }
        }
    }
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    Box(modifier.clip(shape).background(C.SurfaceHi), contentAlignment = Alignment.Center) {
        val i = img
        if (i != null) Image(i, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(painterResource(placeholderIcon), null, tint = C.TextMute, modifier = Modifier.size(22.dp))
    }
}

// ---- section header, chips, states ---------------------------------------------------------------

@Composable
fun SectionTitle(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) Text(action, color = C.PurpleLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.pressable(onClick = onAction).padding(6.dp))
    }
}

@Composable
fun ChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label, color = if (selected) Color.Black else C.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.pressable(onClick = onClick).clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White else C.SurfaceHi)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
fun SmallPill(label: String, primary: Boolean = false, onClick: () -> Unit) {
    Text(
        label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.pressable(onClick = onClick).clip(RoundedCornerShape(50))
            .then(if (primary) Modifier.background(C.PurpleButton) else Modifier.border(1.dp, C.Stroke, RoundedCornerShape(50)))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Loading / error / empty states shown under a list. */
@Composable
fun ListFooter(state: ListState, emptyText: String, onRetry: () -> Unit, onMore: () -> Unit, onReconnect: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
        when {
            state.loading -> CircularProgressIndicator(color = C.PurpleLight, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(state.error, color = Color(0xFFF87171), fontSize = 14.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                // Access expired / revoked: Retry can't help, the user must reconnect (pick an account).
                if (onReconnect != null && state.error.contains("reconnect", ignoreCase = true)) SmallPill("Reconnect", primary = true, onClick = onReconnect)
                else SmallPill("Retry", primary = true, onClick = onRetry)
            }
            state.loaded && state.items.isEmpty() -> Text(emptyText, color = C.TextMute, fontSize = 14.sp, textAlign = TextAlign.Center)
            state.canLoadMore -> SmallPill("Load more", onClick = onMore)
        }
    }
}

// ---- item row with actions ---------------------------------------------------------------------

class ItemActions(
    val onPlay: (MusicItem) -> Unit,
    val onOpen: (MusicItem) -> Unit,
    val onQueue: (MusicItem) -> Unit,
    val onLike: (MusicItem) -> Unit,
    val isLiked: (String) -> Boolean,
    val onAddToPlaylist: (MusicItem) -> Unit,
    val onDownloadAudio: (MusicItem) -> Unit,
    val onDownloadVideo: (MusicItem) -> Unit,
)

/** One song / video / channel / playlist. Extra rows (remove, move, cover…) can be added via [extra]. */
@Composable
fun ItemRow(
    item: MusicItem,
    a: ItemActions,
    playing: Boolean = false,
    onClick: () -> Unit,
    extra: List<Pair<String, () -> Unit>> = emptyList(),
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val round = item.kind == ItemKind.CHANNEL
        val w: Dp = if (item.kind == ItemKind.VIDEO || item.kind == ItemKind.PLAYLIST) 96.dp else 54.dp
        Box {
            NetImage(item.thumb, Modifier.size(width = w, height = 54.dp), round = round, placeholderIcon = if (item.kind == ItemKind.LOCAL) R.drawable.ic_music else R.drawable.ic_movie)
            val d = formatDuration(item.duration)
            if (d.isNotEmpty()) Text(
                d, color = Color.White, fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 4.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = if (playing) C.PurpleLight else C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = when (item.kind) {
                ItemKind.CHANNEL -> "Channel"
                ItemKind.PLAYLIST -> listOf("Playlist", item.channel).filter { it.isNotBlank() }.joinToString(" · ")
                else -> item.channel
            }
            if (sub.isNotBlank()) Text(sub, color = C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item.playable) Icon(Icons.Filled.PlayArrow, "Play", tint = C.TextDim, modifier = Modifier.size(34.dp).pressable { a.onPlay(item) }.padding(5.dp))
        Box {
            Icon(Icons.Filled.MoreVert, "More", tint = C.TextDim, modifier = Modifier.size(34.dp).pressable { menu = true }.padding(5.dp))
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(C.SurfaceHi)) {
                fun entry(label: String, f: () -> Unit) = @Composable { DropdownMenuItem(text = { Text(label, color = C.Text) }, onClick = { menu = false; f() }) }
                val entries = buildList<@Composable () -> Unit> {
                    if (item.playable) add(entry("Play next in queue") { a.onQueue(item) })
                    if (item.playable) add(entry(if (a.isLiked(item.id)) "Remove from liked" else "Like") { a.onLike(item) })
                    if (item.playable) add(entry("Add to playlist") { a.onAddToPlaylist(item) })
                    if (item.kind == ItemKind.VIDEO) {
                        add(entry("Download audio") { a.onDownloadAudio(item) })
                        add(entry("Download video") { a.onDownloadVideo(item) })
                        if (item.channelUrl != null) add(entry("Go to channel") { a.onOpen(MusicItem(item.channelUrl.substringAfterLast('/'), ItemKind.CHANNEL, item.channel.ifBlank { "Channel" }, item.channel, item.channelUrl)) })
                    }
                    extra.forEach { (label, f) -> add(entry(label, f)) }
                }
                entries.forEach { it() }
            }
        }
    }
}

@Composable
fun ItemList(items: List<MusicItem>, a: ItemActions, currentId: String?, footer: @Composable () -> Unit = {}, header: @Composable () -> Unit = {}) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 200.dp)) {
        item { header() }
        items(items, key = { it.kind.name + it.id }) { item ->
            ItemRow(item, a, playing = item.id == currentId, onClick = {
                if (item.playable) a.onPlay(item) else a.onOpen(item)
            })
        }
        item { footer() }
    }
}

// ---- add to playlist -----------------------------------------------------------------------------

@Composable
fun AddToPlaylistDialog(item: MusicItem, playlists: List<LocalPlaylist>, onPick: (Long) -> Unit, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text("Add to playlist", color = C.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.title, color = C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                playlists.forEach { p ->
                    Text(
                        "${p.name}  ·  ${p.items.size}", color = C.Text, fontSize = 15.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onPick(p.id) }.background(C.SurfaceHi).padding(12.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("New playlist", color = C.TextDim, fontSize = 13.sp)
                BasicTextField(
                    value = name, onValueChange = { name = it.take(60) }, singleLine = true,
                    textStyle = TextStyle(color = C.Text, fontSize = 15.sp), cursorBrush = SolidColor(C.PurpleLight),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.Bg).border(1.dp, C.Stroke, RoundedCornerShape(10.dp)).padding(12.dp),
                    decorationBox = { inner -> if (name.isEmpty()) Text("Playlist name", color = C.TextMute, fontSize = 15.sp); inner() },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("Create", color = C.PurpleLight) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.TextDim) } },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(title, color = C.Text) },
        text = { Text(text, color = C.TextDim) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm, color = Color(0xFFF87171)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.TextDim) } },
    )
}

@Composable
fun NameDialog(title: String, initial: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(title, color = C.Text) },
        text = {
            BasicTextField(
                value = name, onValueChange = { name = it.take(60) }, singleLine = true,
                textStyle = TextStyle(color = C.Text, fontSize = 15.sp), cursorBrush = SolidColor(C.PurpleLight),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.Bg).border(1.dp, C.Stroke, RoundedCornerShape(10.dp)).padding(12.dp),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("Save", color = C.PurpleLight) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.TextDim) } },
    )
}
