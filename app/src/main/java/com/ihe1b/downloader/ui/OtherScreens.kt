package com.ihe1b.downloader.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.FavItem
import com.ihe1b.downloader.Mode
import com.ihe1b.downloader.R
import com.ihe1b.downloader.SavedItem
import com.ihe1b.downloader.Task
import com.ihe1b.downloader.TaskState
import com.ihe1b.downloader.UiState
import com.ihe1b.downloader.isActive
import com.ihe1b.downloader.isAudio
import com.ihe1b.downloader.statusLine
import java.text.DateFormat
import java.util.Date

private val ErrorRed = Color(0xFFF87171)

/** Callbacks for the Downloads (download manager) page. */
class DownloadsActions(
    val onOpen: (SavedItem) -> Unit,
    val onRemoveHistory: (SavedItem) -> Unit,
    val onPause: (Long) -> Unit,
    val onResume: (Long) -> Unit,
    val onCancel: (Long) -> Unit,
    val onPauseAll: () -> Unit,
    val onResumeAll: () -> Unit,
)

@Composable
private fun PageTitle(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp).enter(0), horizontalAlignment = Alignment.Start) {
        Text(title, color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text(subtitle, color = C.TextMute, fontSize = 13.sp)
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxWidth().padding(40.dp).enter(1), contentAlignment = Alignment.Center) {
        Text(text, color = C.TextMute, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 24.sp)
    }
}

/** Small section title with an optional trailing control (e.g. "Pause all"). */
@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = C.TextDim, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Small rounded button; [primary] uses the purple gradient. */
@Composable
private fun Pill(text: String, primary: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val look = if (primary) Modifier.background(C.PurpleButton, shape)
    else Modifier.background(C.SurfaceHi, shape).border(1.dp, C.Stroke, shape)
    Box(
        Modifier.pressable(onClick = onClick).clip(shape).then(look).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (primary) C.Text else C.TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Gradient tile with a thumbnail if we have one, otherwise an icon. */
@Composable
private fun Tile(colors: List<Color>, iconRes: Int?, thumb: ImageBitmap? = null) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(colors)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            iconRes != null -> Icon(painterResource(iconRes), null, tint = Color.White, modifier = Modifier.size(26.dp))
            else -> Icon(Icons.Filled.Star, null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
    }
}

/** Row used by both lists: icon tile, title + subtitle, trailing remove button. */
@Composable
private fun ListRow(
    index: Int,
    iconRes: Int?,
    colors: List<Color>,
    title: String,
    sub: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().enter(index).pressable(onClick = onClick).card(18).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(colors, iconRes)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(title, color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
            Text(sub, color = C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Filled.Close, "Remove from list", tint = C.TextMute, modifier = Modifier.size(22.dp).pressable(onClick = onRemove))
    }
}

/** Determinate bar that glides to [progress] (0..100); dimmed when [paused]. */
@Composable
private fun ProgressBar(progress: Float, paused: Boolean) {
    val frac by animateFloatAsState((progress / 100f).coerceIn(0f, 1f), tween(400), label = "progress")
    val fill = if (paused) listOf(C.TextMute, C.TextDim) else listOf(C.PurpleDeep, C.PurpleLight)
    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(C.SurfaceHi, cornerRadius = r)
        if (frac > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(fill, startX = 0f, endX = size.width * frac),
                size = Size(size.width * frac, size.height),
                cornerRadius = r,
            )
        }
    }
}

/** Shimmer that sweeps across the track while the size of the download is unknown. */
@Composable
private fun IndeterminateBar() {
    val t = rememberInfiniteTransition(label = "shimmer")
    val shift by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "shift",
    )
    Canvas(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(C.SurfaceHi, cornerRadius = r)
        val w = size.width * 0.35f
        val x = -w + (size.width + w) * shift
        drawRoundRect(
            brush = Brush.horizontalGradient(listOf(Color.Transparent, C.PurpleLight, Color.Transparent), startX = x, endX = x + w),
            topLeft = Offset(x, 0f),
            size = Size(w, size.height),
            cornerRadius = r,
        )
    }
}

/** One download in the queue: tile, title, status, progress and its buttons. */
@Composable
private fun TaskRow(index: Int, t: Task, thumb: ImageBitmap?, a: DownloadsActions, modifier: Modifier = Modifier) {
    val failed = t.state == TaskState.FAILED
    val audio = t.request.mode == Mode.AUDIO
    Column(modifier.fillMaxWidth().enter(index).card(18).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Tile(
                colors = if (audio) C.TileMp3.first else C.TileMp4.first,
                iconRes = if (audio) R.drawable.ic_music else R.drawable.ic_movie,
                thumb = thumb,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.request.title.ifBlank { t.request.url }, color = C.Text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    statusLine(t), color = if (failed) ErrorRed else C.TextDim, fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!failed) {
            Spacer(Modifier.height(10.dp))
            if (t.progress < 0f && t.state == TaskState.RUNNING) IndeterminateBar()
            else ProgressBar(t.progress, paused = t.state == TaskState.PAUSED)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            when (t.state) {
                TaskState.RUNNING, TaskState.QUEUED -> {
                    Pill("Pause", primary = false) { a.onPause(t.id) }
                    Pill("Cancel", primary = false) { a.onCancel(t.id) }
                }
                TaskState.PAUSED -> {
                    Pill("Resume", primary = true) { a.onResume(t.id) }
                    Pill("Cancel", primary = false) { a.onCancel(t.id) }
                }
                TaskState.FAILED -> {
                    if (com.ihe1b.downloader.canRetry(t.error)) Pill("Retry", primary = true) { a.onResume(t.id) }
                    Pill("Remove", primary = !com.ihe1b.downloader.canRetry(t.error)) { a.onCancel(t.id) }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(s: UiState, a: DownloadsActions) {
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val anyActive = s.tasks.any { it.isActive }
    val anyPaused = s.tasks.any { it.state == TaskState.PAUSED }
    Column(Modifier.fillMaxSize()) {
        PageTitle("Downloads", "Tap to play here, even offline · Saved in Download/IHE1B")
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (s.tasks.isEmpty() && s.history.isEmpty()) {
                item(key = "empty") { EmptyState("No downloads yet.\nGo to Home to start.") }
            }
            if (s.tasks.isNotEmpty()) {
                item(key = "head-tasks") {
                    SectionHeader("In progress", Modifier.enter(1)) {
                        when {
                            anyActive -> Pill("Pause all", primary = false, onClick = a.onPauseAll)
                            anyPaused -> Pill("Resume all", primary = true, onClick = a.onResumeAll)
                        }
                    }
                }
                itemsIndexed(s.tasks, key = { _, t -> "task-${t.id}" }) { i, t ->
                    TaskRow(
                        index = (i + 2).coerceAtMost(6),
                        t = t,
                        thumb = t.request.thumbUrl?.let { s.thumbs[it] },
                        a = a,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (s.history.isNotEmpty()) {
                item(key = "head-done") { SectionHeader("Completed", Modifier.enter(2)) }
                itemsIndexed(s.history, key = { _, it -> "done-${it.uri}" }) { i, item ->
                    ListRow(
                        index = (i + 3).coerceAtMost(8),
                        iconRes = if (item.isAudio()) R.drawable.ic_music else R.drawable.ic_movie,
                        colors = if (item.isAudio()) C.TileMp3.first else C.TileMp4.first,
                        title = item.name,
                        sub = fmt.format(Date(item.time)),
                        onClick = { a.onOpen(item) },
                        onRemove = { a.onRemoveHistory(item) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(s: UiState, onOpen: (FavItem) -> Unit, onRemove: (FavItem) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageTitle("Favorites", "Tap an item to download it")
        if (s.favorites.isEmpty()) EmptyState("No favorites yet.\nTap ★ on a video to save it here.")
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(s.favorites, key = { _, it -> it.url }) { i, f ->
                ListRow(
                    index = (i + 1).coerceAtMost(8),
                    iconRes = null,
                    colors = C.TileFav.first,
                    title = f.title,
                    sub = f.url,
                    onClick = { onOpen(f) },
                    onRemove = { onRemove(f) },
                )
            }
        }
    }
}
