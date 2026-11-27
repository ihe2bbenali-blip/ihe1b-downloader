package com.ihe1b.downloader.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.LinkPreview
import com.ihe1b.downloader.Mode
import com.ihe1b.downloader.R
import kotlinx.coroutines.launch

/**
 * Small floating card: "ihe1b — Link detected", [Video · MP4] [Audio · MP3], [Close].
 * Shown over other apps (from copy detection, share, text selection or the tile) and inside ihe1b.
 * Drag down to close. [scrim] dims what is behind (only used inside the app).
 *
 * [link] null + [checking] false = nothing found (offers Paste / Open app).
 */
@Composable
fun QuickPopup(
    link: LinkPreview?,
    thumb: ImageBitmap?,
    audioLabel: String,
    onPick: (Mode) -> Unit,
    onDismiss: () -> Unit,
    checking: Boolean = false,
    scrim: Boolean = false,
    onPaste: (() -> Unit)? = null,
    onOpenApp: (() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val appear = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 450f)) }

    // Animate out first, then run the action (download / close).
    fun close(then: () -> Unit) {
        scope.launch {
            appear.animateTo(0f, tween(160))
            then()
        }
    }

    val card: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = (1f - appear.value) * 160.dp.toPx() + drag.value
                    alpha = appear.value
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (drag.value > 70.dp.toPx()) close(onDismiss) else drag.animateTo(0f, spring(dampingRatio = 0.6f))
                            }
                        },
                    ) { _, dy -> scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(-30f)) } }
                }
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF1A1228), Color(0xFF110C1B))))
                .border(1.dp, C.Purple.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(30.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        checking -> "ihe1b"
                        link == null -> "ihe1b — No link found"
                        else -> "ihe1b — Link detected"
                    },
                    color = C.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                if (link != null && thumb != null) {
                    Image(
                        thumb, null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.size(width = 52.dp, height = 30.dp).clip(RoundedCornerShape(7.dp)),
                    )
                }
            }
            if (link != null) {
                Text(
                    link.title ?: link.platform.label,
                    color = C.TextMute, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
            when {
                checking -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = C.PurpleLight, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
                link == null -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onPaste != null) PopupButton("Paste link", R.drawable.ic_link, C.TileLink.first, Modifier.weight(1f), onPaste)
                    if (onOpenApp != null) PopupButton("Open app", null, listOf(C.SurfaceHi, C.SurfaceHi), Modifier.weight(1f)) { close(onOpenApp) }
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PopupButton("Video · MP4", R.drawable.ic_movie, C.TileMp4.first, Modifier.weight(1f)) { close { onPick(Mode.VIDEO) } }
                    PopupButton("Audio · $audioLabel", R.drawable.ic_music, C.TileMp3.first, Modifier.weight(1f)) { close { onPick(Mode.AUDIO) } }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Close", color = C.TextDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally).pressable { close(onDismiss) }.padding(horizontal = 24.dp, vertical = 6.dp),
            )
        }
    }

    if (scrim) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = appear.value }
                    .background(Color.Black.copy(alpha = 0.35f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { close(onDismiss) },
            )
            card(Modifier.align(Alignment.BottomCenter))
        }
    } else {
        card(Modifier)
    }
}

@Composable
private fun PopupButton(label: String, @DrawableRes icon: Int?, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(50.dp).pressable(onClick = onClick).clip(RoundedCornerShape(15.dp)).background(Brush.horizontalGradient(colors)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), null, tint = Color.White, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
