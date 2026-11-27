package com.ihe1b.downloader.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.DownloadRequest
import com.ihe1b.downloader.LinkPreview
import com.ihe1b.downloader.Mode
import com.ihe1b.downloader.Outcome
import com.ihe1b.downloader.R
import com.ihe1b.downloader.SavedItem
import com.ihe1b.downloader.SearchResult
import com.ihe1b.downloader.Task
import com.ihe1b.downloader.TaskState
import com.ihe1b.downloader.UiState
import com.ihe1b.downloader.activeTasks
import com.ihe1b.downloader.formatDuration
import com.ihe1b.downloader.isAudio
import com.ihe1b.downloader.statusLine
import com.ihe1b.downloader.toRequest

class HomeActions(
    val onQuery: (String) -> Unit,
    val onSearch: () -> Unit,
    val onPaste: () -> Unit,
    val onTile: (Mode) -> Unit,
    val onDownload: (DownloadRequest) -> Unit,
    val onPause: (Long) -> Unit,
    val onResume: (Long) -> Unit,
    val onCancel: (Long) -> Unit,
    val onSeeDownloads: () -> Unit,
    val onFavorites: () -> Unit,
    val onToggleFavorite: (url: String, title: String) -> Unit,
    val onOpen: (SavedItem) -> Unit,
    val onRetry: () -> Unit,
    val onDismissOutcome: () -> Unit,
    val onDetails: () -> Unit,
    val onPremium: () -> Unit,
    val onSettings: () -> Unit,
    /** Tap a search result: play it in the music player (index into the result list). */
    val onPlay: (List<SearchResult>, Int) -> Unit = { _, _ -> },
)

/** Max task cards shown on Home; the rest are on the Downloads tab. */
private const val HOME_TASK_CARDS = 3

/** What the area under the tiles shows. Each variant carries its own data (safe during animations). */
private sealed interface Slot {
    val key: String
    data object Searching : Slot { override val key = "searching" }
    data class Booting(val error: String?) : Slot { override val key = "booting" }
    data class Preview(val p: LinkPreview) : Slot { override val key = "preview:" + p.url }
    data class Results(val list: List<SearchResult>) : Slot { override val key = "results:" + list.firstOrNull()?.id }
    data object Hint : Slot { override val key = "hint" }
}

/** Snapshot of the active-downloads section (kept by rememberLast for the exit animation). */
private data class ActiveSection(val shown: List<Task>, val seeAll: Boolean)

/** Keeps the last non-null value so exit animations never see null. */
@Composable
private fun <T : Any> rememberLast(value: T?): T? {
    val holder = remember { mutableStateOf(value) }
    if (value != null) holder.value = value
    return holder.value
}

@Composable
fun HomeScreen(s: UiState, a: HomeActions, playingUrl: String? = null, music: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 110.dp)) {
        HeroHeader(onPremium = a.onPremium, onSettings = a.onSettings)
        SearchBar(s, a, Modifier.padding(horizontal = 16.dp).enter(4))
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val runningAudio = s.tasks.any { it.state == TaskState.RUNNING && it.request.mode == Mode.AUDIO }
            val runningVideo = s.tasks.any { it.state == TaskState.RUNNING && it.request.mode == Mode.VIDEO }
            ActionTile("Download\nAudio MP3", R.drawable.ic_music, C.TileMp3, 5, runningAudio, Modifier.weight(1f)) { a.onTile(Mode.AUDIO) }
            ActionTile("Download\nVideo MP4", R.drawable.ic_movie, C.TileMp4, 6, runningVideo, Modifier.weight(1f)) { a.onTile(Mode.VIDEO) }
            ActionTile("Paste link", R.drawable.ic_link, C.TileLink, 7, false, Modifier.weight(1f), a.onPaste)
            ActionTile("Liked\nsongs", null, C.TileFav, 8, false, Modifier.weight(1f), a.onFavorites)
        }
        Spacer(Modifier.height(16.dp))

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Active downloads (up to 3 cards) + link to the Downloads tab.
            val active = s.activeTasks
            val seeAll = active.size > HOME_TASK_CARDS ||
                s.tasks.any { it.state == TaskState.PAUSED || it.state == TaskState.FAILED }
            val liveSection = ActiveSection(active.take(HOME_TASK_CARDS), seeAll)
                .takeIf { it.shown.isNotEmpty() || it.seeAll }
            val section = rememberLast(liveSection)
            AnimatedVisibility(
                visible = liveSection != null,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
            ) { if (section != null) ActiveDownloads(section, s, a) }

            // Last result: saved or failed.
            val outcome = rememberLast(s.outcome)
            AnimatedVisibility(
                visible = s.outcome != null,
                enter = fadeIn(tween(220)) + expandVertically(tween(260)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
            ) { if (outcome != null) OutcomeCard(outcome, s.thumbs[outcome.thumbUrl], a) }

            val slot: Slot = when {
                s.searching -> Slot.Searching
                s.preview != null -> Slot.Preview(s.preview)
                s.results.isNotEmpty() -> Slot.Results(s.results)
                !s.ready -> Slot.Booting(s.initError)
                else -> Slot.Hint
            }
            AnimatedContent(
                targetState = slot,
                contentKey = { it.key },
                transitionSpec = { (fadeIn(tween(260)) + scaleIn(tween(260), initialScale = 0.97f)) togetherWith fadeOut(tween(140)) },
                modifier = Modifier.enter(9),
                label = "slot",
            ) { target ->
                when (target) {
                    Slot.Searching -> InfoMessage("Searching…", spinning = true)
                    is Slot.Booting -> InfoMessage(
                        target.error?.let { "Engine failed to start: $it" } ?: "Preparing the engine (first time only)…",
                        spinning = target.error == null,
                    )
                    is Slot.Preview -> {
                        // Title/thumbnail may arrive a moment later: read the live values.
                        val p = s.preview?.takeIf { it.url == target.p.url } ?: target.p
                        PreviewCard(p, s.thumbs[p.thumbUrl], s.favorites.any { it.url == p.url }, s.settings.audioM4a, a)
                    }
                    is Slot.Results -> ResultsList(target.list, s, a, playingUrl)
                    Slot.Hint -> Unit // no "How it works" card
                }
            }
        }
        // ihe1b Music, part of Home (chips, quick access, recently played, songs).
        Spacer(Modifier.height(8.dp))
        music()
    }
}

@Composable
private fun SearchBar(s: UiState, a: HomeActions, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val rim by animateColorAsState(if (focused) C.Purple else C.Stroke, tween(250), label = "rim")
    val focus = LocalFocusManager.current
    Row(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(29.dp))
            .background(C.Surface)
            .border(1.5.dp, rim, RoundedCornerShape(29.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(16.dp))
        Icon(Icons.Filled.Search, null, tint = C.TextDim, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (s.query.isEmpty()) {
                Text("Paste a link or search a song", color = C.TextMute, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = s.query,
                onValueChange = a.onQuery,
                singleLine = true,
                textStyle = TextStyle(color = C.Text, fontSize = 15.sp, textAlign = TextAlign.Start),
                cursorBrush = SolidColor(C.PurpleLight),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); a.onSearch() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        if (s.query.isNotEmpty()) {
            Icon(
                Icons.Filled.Close, "Clear", tint = C.TextMute,
                modifier = Modifier.padding(horizontal = 6.dp).size(20.dp).pressable { a.onQuery("") },
            )
        }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .fillMaxHeight()
                .width(104.dp)
                .pressable(enabled = !s.searching) { focus.clearFocus(); a.onSearch() }
                .clip(RoundedCornerShape(29.dp))
                .background(C.PurpleButton),
            contentAlignment = Alignment.Center,
        ) {
            if (s.searching) CircularProgressIndicator(color = C.Text, strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
            else Text("Search", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ActionTile(
    label: String,
    @DrawableRes icon: Int?,
    style: Pair<List<Color>, Color>,
    index: Int,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    // The tile whose download is running glows softly (animation only runs while active).
    val glow = if (active) {
        val pulse = rememberInfiniteTransition(label = "tile")
        pulse.animateFloat(0.25f, 0.8f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow").value
    } else 0f
    Column(
        modifier
            .enter(index)
            .height(112.dp)
            .pressable(onClick = onClick)
            .drawBehind {
                if (active) drawRoundRect(style.second.copy(alpha = glow * 0.5f), cornerRadius = CornerRadius(24.dp.toPx()))
            }
            .padding(if (active) 2.dp else 0.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.verticalGradient(style.first))
            .border(1.5.dp, style.second.copy(alpha = 0.7f), RoundedCornerShape(20.dp))
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(36.dp))
        else Icon(Icons.Filled.Star, null, tint = Color(0xFFFFF4D6), modifier = Modifier.size(38.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 16.sp)
    }
}

@Composable
private fun Thumb(img: ImageBitmap?, audio: Boolean, duration: Int, modifier: Modifier, showPlay: Boolean = true) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(C.SurfaceHi), contentAlignment = Alignment.Center) {
        if (img != null) Image(img, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(painterResource(if (audio) R.drawable.ic_music else R.drawable.ic_movie), null, tint = C.PurpleLight, modifier = Modifier.size(30.dp))
        if (showPlay && img != null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        val d = formatDuration(duration)
        if (d.isNotEmpty()) {
            Text(
                d, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Star(on: Boolean, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (on) 1.2f else 1f, tween(220), label = "star")
    val color by animateColorAsState(if (on) C.Gold else C.TextMute, tween(220), label = "starColor")
    Icon(
        Icons.Filled.Star, "Favorite", tint = color,
        modifier = Modifier.size(28.dp).pressable(onClick = onClick).graphicsLayer { scaleX = scale; scaleY = scale },
    )
}

private fun audioLabel(m4a: Boolean) = if (m4a) "Audio · M4A" else "Audio · MP3"
private const val VIDEO_LABEL = "Video · MP4"

@Composable
private fun PreviewCard(p: LinkPreview, thumb: ImageBitmap?, isFav: Boolean, m4a: Boolean, a: HomeActions) {
    Column(Modifier.fillMaxWidth().card().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(thumb, false, 0, Modifier.width(132.dp).height(76.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(
                    p.title ?: "${p.platform.label} link", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start,
                )
                Text(p.platform.label, color = C.PurpleLight, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallButton(audioLabel(m4a), R.drawable.ic_music, C.TileMp3.first, Modifier.weight(1f)) { a.onDownload(p.toRequest(Mode.AUDIO)) }
            SmallButton(VIDEO_LABEL, R.drawable.ic_movie, C.TileMp4.first, Modifier.weight(1f)) { a.onDownload(p.toRequest(Mode.VIDEO)) }
        }
    }
}

@Composable
private fun ResultsList(list: List<SearchResult>, s: UiState, a: HomeActions, playingUrl: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Search results · tap to play", color = C.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
        list.forEachIndexed { i, r ->
            val playing = playingUrl != null && playingUrl == r.url
            Column(
                Modifier.fillMaxWidth().enter((i + 1).coerceAtMost(6)).card(18)
                    .then(if (playing) Modifier.border(1.5.dp, C.PurpleLight, RoundedCornerShape(18.dp)) else Modifier)
                    .padding(10.dp),
            ) {
                Row(Modifier.pressable { a.onPlay(list, i) }, verticalAlignment = Alignment.CenterVertically) {
                    Thumb(s.thumbs[r.thumbUrl], false, r.duration, Modifier.width(116.dp).height(66.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                        Text(r.title, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
                        if (r.channel.isNotBlank()) Text(r.channel, color = C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (playing) Text("▶ Playing", color = C.PurpleLight, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val au = com.ihe1b.downloader.downloadStatus(s.tasks, s.history, r.url, Mode.AUDIO)
                    val vi = com.ihe1b.downloader.downloadStatus(s.tasks, s.history, r.url, Mode.VIDEO)
                    SmallButton(com.ihe1b.downloader.downloadLabel(audioLabel(s.settings.audioM4a), "Audio saved ✓", au), R.drawable.ic_music, C.TileMp3.first, Modifier.weight(1f), height = 38) { a.onDownload(r.toRequest(Mode.AUDIO)) }
                    SmallButton(com.ihe1b.downloader.downloadLabel(VIDEO_LABEL, "Video saved ✓", vi), R.drawable.ic_movie, C.TileMp4.first, Modifier.weight(1f), height = 38) { a.onDownload(r.toRequest(Mode.VIDEO)) }
                }
            }
        }
    }
}

@Composable
private fun SmallButton(label: String, @DrawableRes icon: Int, colors: List<Color>, modifier: Modifier, height: Int = 46, onClick: () -> Unit) {
    Row(
        modifier.height(height.dp).pressable(onClick = onClick).clip(RoundedCornerShape(14.dp)).background(Brush.horizontalGradient(colors)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
    }
}

@Composable
private fun ActiveDownloads(section: ActiveSection, s: UiState, a: HomeActions) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        section.shown.forEach { task ->
            // Keyed by id so each card keeps its own progress animation.
            key(task.id) { TaskCard(task, s.thumbs[task.request.thumbUrl], s.updating, a) }
        }
        if (section.seeAll) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Pill("See all downloads", a.onSeeDownloads)
            }
        }
    }
}

@Composable
private fun TaskCard(task: Task, thumb: ImageBitmap?, updating: Boolean, a: HomeActions) {
    val unknown = task.progress !in 0f..100f
    val target = if (unknown) 0f else task.progress / 100f
    val smooth by animateFloatAsState(target, tween(400, easing = FastOutSlowInEasing), label = "progress")
    val shimmer = rememberInfiniteTransition(label = "shimmer")
    val shift by shimmer.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "shift")
    val audio = task.request.mode == Mode.AUDIO
    Column(Modifier.fillMaxWidth().card().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(thumb, audio, 0, Modifier.width(80.dp).height(48.dp), showPlay = false)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                Text(task.request.title, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (updating && task.state == TaskState.QUEUED) "Waiting for engine update…" else statusLine(task),
                    color = C.PurpleLight, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    (if (audio) "🎵 Audio" else "🎬 Video") + " · ${task.platform.label}",
                    color = C.TextMute, fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.SurfaceHi)) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(if (unknown) 1f else smooth.coerceIn(0.02f, 1f))
                    .clip(RoundedCornerShape(4.dp))
                    .drawBehind {
                        val w = size.width
                        drawRect(
                            Brush.linearGradient(
                                listOf(C.PurpleDeep, C.PurpleLight, C.PurpleDeep),
                                start = Offset(w * (shift - 1f), 0f),
                                end = Offset(w * shift + 1f, 0f),
                            ),
                            alpha = if (unknown) 0.55f else 1f,
                        )
                    },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Pill("Pause", { a.onPause(task.id) }, small = true)
            Spacer(Modifier.width(10.dp))
            Pill("Cancel", { a.onCancel(task.id) }, small = true)
        }
    }
}

@Composable
private fun Pill(text: String, onClick: () -> Unit, filled: Boolean = false, small: Boolean = false) {
    Text(
        text, color = C.Text.copy(alpha = if (filled) 1f else 0.85f), fontSize = if (small) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.pressable(onClick = onClick).clip(RoundedCornerShape(50))
            .then(if (filled) Modifier.background(C.PurpleButton) else Modifier.border(1.dp, C.Stroke, RoundedCornerShape(50)))
            .padding(horizontal = if (small) 14.dp else 18.dp, vertical = if (small) 6.dp else 8.dp),
    )
}

@Composable
private fun OutcomeCard(o: Outcome, thumb: ImageBitmap?, a: HomeActions) {
    Column(Modifier.fillMaxWidth().card().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(thumb, o.saved?.isAudio() ?: (o.failure?.request?.mode == Mode.AUDIO), 0, Modifier.width(84.dp).height(50.dp), showPlay = false)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                if (o.saved != null) {
                    Text("Download complete ✓", color = Color(0xFF4ADE80), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(o.saved.name, color = C.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else if (o.failure != null) {
                    Text("Download failed", color = Color(0xFFF87171), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(o.failure.message, color = C.TextDim, fontSize = 13.sp, textAlign = TextAlign.Start)
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Close, "Dismiss", tint = C.TextMute, modifier = Modifier.size(20.dp).pressable(onClick = a.onDismissOutcome))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
            if (o.saved != null) Pill("Open", { a.onOpen(o.saved) }, filled = true)
            if (o.failure != null) {
                // Retry only when it can help (not for private / restricted / removed content).
                if (com.ihe1b.downloader.canRetry(o.failure.message)) {
                    Pill("Retry", a.onRetry, filled = true)
                    Spacer(Modifier.width(8.dp))
                }
                Pill("Details", a.onDetails)
            }
        }
    }
}

@Composable
private fun InfoMessage(text: String, spinning: Boolean) {
    Row(Modifier.fillMaxWidth().card().padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start) {
        if (spinning) {
            CircularProgressIndicator(color = C.PurpleLight, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, color = C.TextDim, fontSize = 14.sp, textAlign = TextAlign.Start, modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun HintCard() {
    Column(Modifier.fillMaxWidth().card().padding(16.dp), horizontalAlignment = Alignment.Start) {
        Text("How it works", color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(
            "1. Paste a link or search a song\n2. Choose MP3 or MP4\n3. Files are saved in Download/IHE1B",
            color = C.TextDim, fontSize = 13.sp, lineHeight = 21.sp, textAlign = TextAlign.Start,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "No login needed: YouTube · TikTok · Instagram · Facebook · X · Pinterest · SoundCloud · Vimeo",
            color = C.TextMute, fontSize = 12.sp, textAlign = TextAlign.Start,
        )
    }
}
