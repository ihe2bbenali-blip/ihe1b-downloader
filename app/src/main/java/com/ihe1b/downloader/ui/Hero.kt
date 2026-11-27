package com.ihe1b.downloader.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ihe1b.downloader.R
import kotlin.math.PI
import kotlin.math.sin

/** Header (logo, Premium, settings) over the animated hero art and headline. */
@Composable
fun HeroHeader(onPremium: () -> Unit, onSettings: () -> Unit) {
    val loop = rememberInfiniteTransition(label = "hero")
    val breathe by loop.animateFloat(1f, 1.035f, infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    val glow by loop.animateFloat(0.15f, 0.45f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    val drift by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "drift")
    val bob by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(2300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")

    Box(Modifier.fillMaxWidth().height(318.dp)) {
        // --- Art (right side): breathing image + neon pulse + rising sparks, faded into the background.
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.56f)
                .fillMaxHeight()
                .enter(1),
        ) {
            Image(
                painter = painterResource(R.drawable.hero_art),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { scaleX = breathe; scaleY = breathe; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.6f, 0.4f) }
                    .drawWithContent {
                        drawContent()
                        // Neon pulse over the triangle (top-left of the art).
                        drawCircle(
                            Brush.radialGradient(
                                listOf(C.Purple.copy(alpha = glow), Color.Transparent),
                                center = Offset(size.width * 0.22f, size.height * 0.28f),
                                radius = size.width * 0.45f,
                            ),
                            radius = size.width * 0.45f,
                            center = Offset(size.width * 0.22f, size.height * 0.28f),
                            blendMode = BlendMode.Screen,
                        )
                        // Fade into the page on the left and bottom.
                        drawRect(Brush.horizontalGradient(0f to C.Bg, 0.28f to Color.Transparent))
                        drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to C.Bg))
                    },
            )
            Canvas(Modifier.fillMaxSize()) {
                // 14 sparks rising slowly; positions are fixed per index, only phase moves.
                for (i in 0 until 14) {
                    val seed = (i * 37 % 100) / 100f
                    val phase = (drift + i / 14f) % 1f
                    val x = size.width * (0.15f + 0.8f * seed) + sin((phase + seed) * 2 * PI).toFloat() * 8f
                    val y = size.height * (1f - phase)
                    val a = sin(phase * PI).toFloat() * 0.8f
                    drawCircle(C.PurpleLight.copy(alpha = a), radius = 1.5f + 2f * seed, center = Offset(x, y))
                }
            }
        }

        Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 14.dp, top = 6.dp)) {
            // --- Header row
            Row(Modifier.fillMaxWidth().enter(0), verticalAlignment = Alignment.CenterVertically) {
                // The logo PNG is wider than tall: fix the height and let the width follow.
                Image(painterResource(R.drawable.ic_logo), null, Modifier.height(46.dp), contentScale = ContentScale.Fit)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("ihe1b", color = C.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
                    Text("Download · Watch · Enjoy", color = C.TextDim, fontSize = 12.sp)
                }
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier
                        .pressable(onClick = onPremium)
                        .border(1.5.dp, C.Gold, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("👑", fontSize = 15.sp)
                    Spacer(Modifier.width(4.dp))
                    Text("Premium", color = C.Gold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    Icons.Filled.Settings, "Settings", tint = C.Text,
                    modifier = Modifier.size(30.dp).pressable(onClick = onSettings),
                )
            }

            Spacer(Modifier.height(34.dp))

            // --- Headline (left side, start-aligned)
            Column(Modifier.fillMaxWidth(0.7f), horizontalAlignment = Alignment.Start) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = C.PurpleLight)) { append("Download ") }
                        append("anything\n")
                        withStyle(SpanStyle(color = C.PurpleLight)) { append("from ") }
                        append("any platform")
                    },
                    modifier = Modifier.enter(2),
                    color = C.Text, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold,
                    lineHeight = 38.sp, textAlign = TextAlign.Start,
                )
                DrawnUnderline(Modifier.padding(start = 4.dp).width(130.dp).height(12.dp))
                Spacer(Modifier.height(10.dp))
                Row(Modifier.enter(3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start) {
                    Text("Songs · Videos · High quality", color = C.TextDim, fontSize = 13.sp)
                    Spacer(Modifier.width(4.dp))
                    // Rocket floats next to the subtitle, at the seam between text and art.
                    Image(
                        painter = painterResource(R.drawable.hero_rocket),
                        contentDescription = null,
                        modifier = Modifier
                            .size(44.dp)
                            .graphicsLayer {
                                translationY = bob * 5.dp.toPx()
                                translationX = -bob * 2.dp.toPx()
                                rotationZ = bob * 4f
                            },
                    )
                }
            }
        }
    }
}

/** Purple brush-stroke underline that draws itself once. */
@Composable
private fun DrawnUnderline(modifier: Modifier) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(450); p.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val path = Path().apply {
            moveTo(0f, size.height * 0.85f)
            quadraticTo(size.width * 0.5f, size.height * 0.05f, size.width, size.height * 0.2f)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * p.value, part, true)
        drawPath(
            part,
            Brush.horizontalGradient(listOf(C.PurpleDeep, C.PurpleLight)),
            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}
