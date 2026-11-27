package com.ihe1b.downloader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.R
import com.ihe1b.downloader.Tab

private data class NavItem(val tab: Tab, val label: String)

private val items = listOf(
    NavItem(Tab.HOME, "Home"),
    NavItem(Tab.DOWNLOADS, "Downloads"),
    NavItem(Tab.SETTINGS, "Settings"),
)

@Composable
private fun iconFor(tab: Tab): Painter = when (tab) {
    Tab.HOME -> rememberVectorPainter(Icons.Filled.Home)
    Tab.DOWNLOADS -> painterResource(R.drawable.ic_download)
    Tab.SETTINGS -> rememberVectorPainter(Icons.Filled.Settings)
}

/** Floating bottom bar; the purple indicator slides to the selected tab. */
@Composable
fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(C.Surface.copy(alpha = 0.96f))
            .border(1.dp, C.Stroke, RoundedCornerShape(26.dp)),
    ) {
        val cell = maxWidth / items.size
        val index = items.indexOfFirst { it.tab == selected }
        val x by animateDpAsState(cell * index, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow), label = "indicator")
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = x + cell * 0.2f)
                .width(cell * 0.6f)
                .height(4.dp)
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                .background(Brush.horizontalGradient(listOf(C.PurpleDeep, C.PurpleLight))),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight()) {
            items.forEach { item ->
                val on = item.tab == selected
                val color by animateColorAsState(if (on) C.PurpleLight else C.TextDim, tween(250), label = "c")
                val lift by animateFloatAsState(if (on) 1.12f else 1f, spring(dampingRatio = 0.5f), label = "lift")
                Column(
                    Modifier.weight(1f).fillMaxHeight().pressable { onSelect(item.tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Icon(
                        iconFor(item.tab), item.label, tint = color,
                        modifier = Modifier.size(28.dp).graphicsLayer { scaleX = lift; scaleY = lift },
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.label, color = color, fontSize = 12.sp, maxLines = 1,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}
