package com.ihe1b.downloader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

object C {
    val Bg = Color(0xFF020006)
    val Surface = Color(0xFF15111F)
    val SurfaceHi = Color(0xFF1E1830)
    val Stroke = Color(0xFF2E2742)
    val Purple = Color(0xFF8B3DFF)
    val PurpleLight = Color(0xFFB57CFF)
    val PurpleDeep = Color(0xFF5B1FD1)
    val Gold = Color(0xFFF5B70A)
    val Text = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFB9B3C9)
    val TextMute = Color(0xFF7D7690)

    val PurpleButton = Brush.horizontalGradient(listOf(Color(0xFF6D28D9), Color(0xFF9B4DFF)))

    // Action tiles (top -> bottom gradients and a lighter rim), as in the mockup.
    val TileMp3 = listOf(Color(0xFFE0186C), Color(0xFF6E0A35)) to Color(0xFFFF4D93)
    val TileMp4 = listOf(Color(0xFF1E5BE8), Color(0xFF0A2468)) to Color(0xFF4D86FF)
    val TileLink = listOf(Color(0xFF7A2CF0), Color(0xFF3A0E8C)) to Color(0xFF9F63FF)
    val TileFav = listOf(Color(0xFFE6A800), Color(0xFF7A4E00)) to Color(0xFFFFD447)
}

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Purple,
            onPrimary = C.Text,
            background = C.Bg,
            surface = C.Surface,
            onSurface = C.Text,
        ),
        content = content,
    )
}
