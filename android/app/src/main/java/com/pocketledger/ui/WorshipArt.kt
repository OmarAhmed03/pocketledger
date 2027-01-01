package com.pocketledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Digits
import com.pocketledger.data.PrayerStatus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private fun shape(d: String): Path = PathParser().parsePathString(d).toPath()

private object Lamp {
    val arch = shape("M3 92V40C3 20 20 14 30 3C40 14 57 20 57 40V92z")
    val body = shape("M25 38h10l-2 6q8 5 6 15-2 9-9 9t-9-9q-2-10 6-15z")
    val flame = shape("M30 64q-6-3-5-9 1-4 5-9 4 5 5 9 1 6-5 9z")
    val core = shape("M30 63q-3-2-2.5-5 .5-2 2.5-5 2 3 2.5 5 .5 3-2.5 5z")
}

/** One slow flicker shared by every lamp. */
@Composable
internal fun rememberFlicker(): State<Float> = rememberInfiniteTransition(label = "flame")
    .animateFloat(0f, 1f, infiniteRepeatable(tween(1_700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "flicker")

/**
 * A prayer as a lamp in its niche. Logging it lights the lamp and sets it
 * swinging; a late one burns lower. The words below say the same thing.
 */
@Composable
internal fun PrayerLamp(
    name: String, time: String, label: String?, status: String?, passed: Boolean, open: Boolean,
    swingAll: Boolean, index: Int, flicker: State<Float>, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    val strength = when (status) { null -> 0f; PrayerStatus.LATE, PrayerStatus.QADAA -> 0.55f; else -> 1f }
    val light by animateFloatAsState(strength, spring(0.6f, Spring.StiffnessLow), label = "light")
    val swing = remember { Animatable(0f) }
    var seen by remember { mutableStateOf(status) }
    var seenAll by remember { mutableStateOf(swingAll) }
    LaunchedEffect(status, swingAll) {
        val lit = status != null && status != seen; val all = swingAll && !seenAll
        seen = status; seenAll = swingAll
        if (lit || all) {
            if (!lit) delay(250L + index * 130L)
            swing.animateTo(0f, keyframes {
                durationMillis = 2_200
                13f at 310 using FastOutSlowInEasing; -9f at 750 using FastOutSlowInEasing
                5f at 1_190 using FastOutSlowInEasing; -2f at 1_670 using FastOutSlowInEasing
            })
        }
    }
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(if (open) Color(0x24FFFFFF) else Color.Transparent)
            .then(if (passed) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.padding(horizontal = 4.dp).widthIn(max = 66.dp).fillMaxWidth().aspectRatio(60f / 92f)) {
            val edge = if (passed) 0.9f else 0.45f
            scale(size.width / 60f, Offset.Zero) {
                drawPath(Lamp.arch, Color.White, alpha = 0.08f)
                val l = light.coerceIn(0f, 1.15f)
                if (l > 0.01f) clipPath(Lamp.arch) {
                    val r = 14f + 32f * l
                    drawCircle(Brush.radialGradient(0f to Color(0xFFFFF0B8), 0.35f to Color(0xCCFFC94A), 1f to Color(0x00FF9D2E),
                        center = Offset(30f, 56f), radius = r), r, Offset(30f, 56f), alpha = l.coerceAtMost(1f))
                }
                drawPath(Lamp.arch, Color.White, alpha = if (passed) 0.5f else 0.24f, style = Stroke(1.5f))
                rotate(swing.value, Offset(30f, 8f)) {
                    drawLine(Color.White, Offset(30f, 6f), Offset(30f, 38f), 1f, alpha = 0.7f)
                    drawPath(Lamp.body, Color.White, alpha = 0.15f)
                    drawPath(Lamp.body, Color.White, alpha = edge, style = Stroke(1.4f))
                    if (l > 0.01f) {
                        val f = flicker.value
                        scale(l * (1f - 0.1f * f), l * (1f + 0.08f * f), Offset(30f, 64f)) {
                            drawPath(Lamp.flame, Color(0xFFFFD24D)); drawPath(Lamp.core, Color(0xFFFFF8DC))
                        }
                    }
                }
            }
        }
        Text(name, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, textAlign = TextAlign.Center)
        Text(time, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
        Text(label ?: " ", style = MaterialTheme.typography.labelMedium, color = Color(0xFFFFE09A), maxLines = 1, textAlign = TextAlign.Center)
    }
}

/**
 * A string of beads that turns by one with every count. The bead under the
 * pointer is the one just counted.
 */
@Composable
internal fun Misbaha(count: Int, goal: Int, total: Int, modifier: Modifier = Modifier, center: @Composable BoxScope.() -> Unit) {
    val ripple = remember { Animatable(1f) }
    var seen by remember { mutableIntStateOf(total) }
    LaunchedEffect(total) {
        if (total > seen) { ripple.snapTo(0f); ripple.animateTo(1f, tween(750, easing = LinearOutSlowInEasing)) }
        seen = total
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        // A new phrase is a new string: it starts in place instead of spinning back.
        key(goal, total - count) {
            val turn = animateFloatAsState(-(count - 1).coerceAtLeast(0) * 360f / goal, spring(0.72f, Spring.StiffnessMediumLow), label = "beads")
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2; val bead = r * 0.068f; val ring = r - bead * 2.4f
                drawCircle(Color.White, ring, alpha = 0.24f, style = Stroke(2.dp.toPx()))
                rotate(turn.value) {
                    for (i in 0 until goal) {
                        val a = -PI / 2 + i * 2 * PI / goal
                        drawCircle(if (i < count) BeadGold else Color(0xFF3F7F72), bead,
                            this.center + Offset((ring * cos(a)).toFloat(), (ring * sin(a)).toFloat()))
                    }
                }
                val tip = this.center.y - ring - bead * 1.3f; val w = bead * 0.65f
                drawPath(Path().apply { moveTo(this@Canvas.center.x, tip); lineTo(this@Canvas.center.x + w, tip - w * 1.2f); lineTo(this@Canvas.center.x - w, tip - w * 1.2f); close() }, Color.White)
                val p = ripple.value
                if (p < 1f) drawCircle(BeadGold, r * (0.4f + 0.5f * p), alpha = 0.8f * (1f - p), style = Stroke(2.dp.toPx()))
            }
        }
        // The number lands with each count.
        Box(Modifier.graphicsLayer {
            val p = (ripple.value * 2.6f).coerceAtMost(1f); val z = 0.88f + 0.12f * p
            scaleX = z; scaleY = z; translationY = (1f - p) * 10.dp.toPx()
        }, contentAlignment = Alignment.Center, content = center)
    }
}

private val Paper = Color(0xFFFFF8E6)
private val PaperFold = Color(0xFFE9DAB4)
private val Ink = Color(0xFF4B3A18)

/** One page of the open mushaf: a frame, lines standing in for text, and the page number. */
@Composable
private fun MushafPage(page: Int, left: Boolean, lang: String, modifier: Modifier) {
    val corner = if (left) RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp) else RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)
    val fold = listOf(Paper, Paper, Paper, Paper, PaperFold)
    Box(modifier.background(Brush.horizontalGradient(if (left) fold else fold.reversed()), corner)) {
        if (page in 1..com.pocketledger.data.Quran.PAGES) {
            Canvas(Modifier.fillMaxSize().padding(start = 11.dp, end = 11.dp, top = 13.dp, bottom = 24.dp)) {
                drawRoundRect(Color(0xFFB58A2E), cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                val inset = 9.dp.toPx(); val step = (size.height - inset * 2) / 10
                for (i in 0..10) drawLine(Ink, Offset(if (i == 10) size.width * 0.45f else inset, inset + i * step),
                    Offset(size.width - inset, inset + i * step), 3.dp.toPx(), StrokeCap.Round, alpha = 0.3f)
            }
            CappedTextScale(1f) {
                Text(Digits.of(page, lang), style = MaterialTheme.typography.labelSmall, color = Ink,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
            }
        }
    }
}

/** An open mushaf at the next page to read. A page read turns over; the day's share drops the ribbon. */
@Composable
internal fun Mushaf(nextPage: Int, done: Boolean, lang: String, modifier: Modifier = Modifier) {
    var from by remember { mutableIntStateOf(nextPage) }
    val turn = remember { Animatable(1f) }
    // The page [turn] belongs to; until the effect starts, the turn is at its beginning.
    var turned by remember { mutableIntStateOf(nextPage) }
    fun progress() = if (turned == nextPage) turn.value else 0f
    LaunchedEffect(nextPage) {
        if (nextPage - from in 1..4) {
            from = nextPage - 1
            turn.snapTo(0f); turned = nextPage
            turn.animateTo(1f, tween(900, easing = CubicBezierEasing(0.45f, 0.05f, 0.3f, 1f)))
        }
        from = nextPage
    }
    val ribbon by animateFloatAsState(if (done) 1f else 0f, spring(0.55f, Spring.StiffnessLow), label = "ribbon")
    // from != nextPage only between the tap and the end of the turn.
    val turning = nextPage == from + 1
    // A mushaf opens the same way in every language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(1.36f).background(Color(0xFF7B3F1D), RoundedCornerShape(12.dp)).padding(8.dp)) {
            MushafPage(nextPage + 1, true, lang, Modifier.align(Alignment.CenterStart).fillMaxWidth(0.5f).fillMaxHeight())
            MushafPage(if (turning) from else nextPage, false, lang, Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.5f).fillMaxHeight())
            if (turning) Box(
                Modifier.align(Alignment.CenterStart).fillMaxWidth(0.5f).fillMaxHeight().graphicsLayer {
                    rotationY = progress() * 180f; transformOrigin = TransformOrigin(1f, 0.5f); cameraDistance = 14f * density
                },
            ) {
                // Seen from behind after the halfway point, so that side is drawn mirrored.
                val behind = progress() > 0.5f
                MushafPage(if (behind) nextPage else from + 1, !behind, lang,
                    Modifier.fillMaxSize().graphicsLayer { scaleX = if (behind) -1f else 1f })
            }
            if (ribbon > 0.01f) Canvas(Modifier.fillMaxSize()) {
                val w = 16.dp.toPx(); val x = (size.width - w) / 2; val h = size.height * ribbon.coerceAtMost(1f)
                drawPath(Path().apply { moveTo(x, 0f); lineTo(x + w, 0f); lineTo(x + w, h); lineTo(x + w / 2, h - w / 2); lineTo(x, h); close() }, Color(0xFFD9322E))
            }
        }
    }
}

private val NicheShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 16, bottomStartPercent = 16)

/** How much of a juz is read, as a small niche that fills with light. */
@Composable
internal fun JuzNiche(number: Int, filled: Float, lang: String, modifier: Modifier = Modifier) {
    val level by animateFloatAsState(filled, tween(500), label = "juz")
    val gold = lampGold(); val empty = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.aspectRatio(0.82f), contentAlignment = Alignment.Center) {
        // Thirty of these share a screen. Each is painted in its shape, because cutting
        // every one out with a rounded clip is slow and crashes the emulator's graphics.
        Box(Modifier.fillMaxSize().drawWithCache {
            val niche = NicheShape.createOutline(size, layoutDirection, this)
            onDrawBehind {
                drawOutline(niche, empty)
                if (level > 0f) clipRect(top = size.height * (1f - level)) { drawOutline(niche, gold) }
            }
        })
        CappedTextScale(1.15f) {
            Text(Digits.of(number, lang), style = MaterialTheme.typography.labelMedium,
                color = if (filled >= 1f) OnGold else MaterialTheme.colorScheme.onSurface)
        }
    }
}
