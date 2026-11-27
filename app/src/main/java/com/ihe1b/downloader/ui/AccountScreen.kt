package com.ihe1b.downloader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.R
import com.ihe1b.downloader.UiState

private val Green = Color(0xFF4ADE80)

class AccountActions(
    val onQuality: (Int) -> Unit,
    val onAudioM4a: (Boolean) -> Unit,
    val onNightly: (Boolean) -> Unit,
    val onUpdateEngine: () -> Unit,
    val onPopup: (Boolean) -> Unit,
    val onClipboard: (Boolean) -> Unit,
    val onAddTile: () -> Unit,
    val onCopy: (String) -> Unit,
    val onClearLogs: () -> Unit,
)

@Composable
private fun Section(index: Int, title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().enter(index).card().padding(16.dp), horizontalAlignment = Alignment.Start) {
        Text(title, color = C.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) Text(subtitle, color = C.TextMute, fontSize = 12.sp, textAlign = TextAlign.Start)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** Row of choice chips; the selected one fills with purple. */
@Composable
private fun Choices(options: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start)) {
        options.forEachIndexed { i, (label, on) ->
            val bg by animateColorAsState(if (on) C.Purple else C.SurfaceHi, tween(220), label = "chip")
            Text(
                label, color = Color.White, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.pressable { onPick(i) }.clip(RoundedCornerShape(50)).background(bg)
                    .border(1.dp, if (on) C.PurpleLight else C.Stroke, RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

/** Setting with an on/off switch: title + short explanation at the start, switch at the end. */
@Composable
private fun ToggleRow(title: String, subtitle: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().pressable { onChange(!on) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            Text(title, color = C.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = C.TextMute, fontSize = 12.sp, textAlign = TextAlign.Start, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = on,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White, checkedTrackColor = C.Purple,
                uncheckedThumbColor = C.TextDim, uncheckedTrackColor = C.SurfaceHi, uncheckedBorderColor = C.Stroke,
            ),
        )
    }
}

@Composable
private fun SubTitle(text: String) {
    Text(text, color = C.TextDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun Btn(text: String, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text, color = Color.White.copy(alpha = if (enabled) 1f else 0.5f), fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.pressable(enabled = enabled, onClick = onClick).clip(RoundedCornerShape(50))
            .then(if (filled) Modifier.background(C.PurpleButton) else Modifier.border(1.dp, C.Stroke, RoundedCornerShape(50)))
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}

@Composable
fun AccountScreen(s: UiState, versionName: String, a: AccountActions) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 120.dp)) {
        Column(Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp).enter(0), horizontalAlignment = Alignment.Start) {
            Text("Settings", color = C.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        }
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().enter(1).card().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(R.drawable.ic_logo), null,
                    Modifier.width(84.dp).height(48.dp), contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                    Text("ihe1b Downloader", color = C.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Version $versionName", color = C.TextMute, fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text("Premium · All features free", color = C.Gold, fontSize = 13.sp)
                }
            }

            val qualities = listOf(360 to "360p", 480 to "480p", 720 to "720p", 1080 to "1080p", 0 to "Best")
            Section(2, "Downloads") {
                SubTitle("Video quality")
                Choices(qualities.map { it.second to (s.settings.quality == it.first) }) { a.onQuality(qualities[it].first) }
                Spacer(Modifier.height(14.dp))
                SubTitle("Audio format")
                Choices(listOf("MP3" to !s.settings.audioM4a, "M4A (faster)" to s.settings.audioM4a)) { a.onAudioM4a(it == 1) }
            }

            Section(3, "Quick download") {
                ToggleRow(
                    "Detect copied links in ihe1b",
                    "Offer a copied link when you open the app.",
                    s.clipboardDetect, a.onClipboard,
                )
                ToggleRow(
                    "Share popup",
                    "Share or select a link → small popup instead of the full app.",
                    s.popupEnabled, a.onPopup,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    Btn("Add quick tile", onClick = a.onAddTile)
                }
            }

            Section(4, "Engine (yt-dlp)", "Version ${s.engineVersion ?: "—"}") {
                Choices(listOf("Stable" to !s.nightly, "Nightly" to s.nightly)) { a.onNightly(it == 1) }
                Spacer(Modifier.height(10.dp))
                Btn(if (s.updating) "Updating…" else "Update engine", enabled = s.ready && !s.updating, onClick = a.onUpdateEngine)
            }

            Section(5, "Save location") {
                Text("Download/IHE1B", color = C.TextDim, fontSize = 13.sp, textAlign = TextAlign.Start)
            }

            Section(6, "Error log") {
                val log = listOfNotNull(
                    s.lastCrash?.let { "— Last crash —\n$it" },
                    s.lastError?.let { "— Last error —\n$it" },
                ).joinToString("\n\n")
                if (log.isBlank()) {
                    Text("No errors", color = Green, fontSize = 13.sp)
                } else {
                    Text(
                        log.take(1500), color = C.TextDim, fontSize = 11.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState())
                            .clip(RoundedCornerShape(10.dp)).background(C.Bg).padding(10.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Btn("Clear", filled = false, onClick = a.onClearLogs)
                        Btn("Copy details") {
                            a.onCopy("ihe1b Downloader $versionName · engine ${s.engineVersion ?: "—"}\n\n$log")
                        }
                    }
                }
            }

            Text(
                "Only download content you have the right to download.",
                color = C.TextMute, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().enter(8), textAlign = TextAlign.Center,
            )
        }
    }
}
