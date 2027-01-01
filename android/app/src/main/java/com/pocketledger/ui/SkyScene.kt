package com.pocketledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.pocketledger.data.Prayer
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/** Colours of one moment: top of the sky, horizon, distant hills, and the city in front. */
internal data class SkyColors(val top: Color, val horizon: Color, val far: Color, val near: Color)

/**
 * The sky over one day's prayer times, in minutes from midnight, drawn on a
 * 400 x 320 field. Plain arithmetic, so it can be tested without a screen.
 */
internal class Sky(private val times: Map<String, Int>, private val rtl: Boolean) {
    private val fajr = times.getValue(Prayer.FAJR)
    private val dhuhr = times.getValue(Prayer.DHUHR)
    private val maghrib = times.getValue(Prayer.MAGHRIB)
    private val isha = times.getValue(Prayer.ISHA)
    /** Noon is halfway between sunrise and sunset. */
    val sunrise: Int = (2 * dhuhr - maghrib).coerceIn(fajr + 20, dhuhr - 60)
    val first: Int = fajr - 35
    val last: Int = isha + 35

    private val keys: List<Pair<Int, SkyColors>> = listOf(
        0 to NIGHT,
        fajr - 19 to c(0xFF0F1740, 0xFF4A3F7C, 0xFF2B2A5C, 0xFF10143A),
        fajr + 26 to c(0xFF27306B, 0xFFE09A86, 0xFF5A4674, 0xFF1A1C42),
        sunrise + 9 to c(0xFF2F619F, 0xFFFFCB8E, 0xFF7A7593, 0xFF223650),
        (sunrise + dhuhr) / 2 to c(0xFF1C69AD, 0xFFB9E2F2, 0xFF6F9DB3, 0xFF14505A),
        dhuhr + 41 to c(0xFF1767B0, 0xFFBFE6F5, 0xFF73A3B6, 0xFF14505A),
        times.getValue(Prayer.ASR) + 11 to c(0xFF245F9F, 0xFFFFE2A8, 0xFFA08F80, 0xFF22484F),
        maghrib - 42 to c(0xFF3A4F8F, 0xFFFFB56A, 0xFF9A6A5F, 0xFF2D3A4C),
        maghrib + 3 to c(0xFF43306F, 0xFFFF8257, 0xFF84455F, 0xFF2A1D42),
        (maghrib + isha) / 2 + 6 to c(0xFF201F55, 0xFFA04F74, 0xFF452C5C, 0xFF151339),
        isha + 5 to c(0xFF0D1439, 0xFF33306B, 0xFF1F2050, 0xFF0B102F),
        1440 to NIGHT,
    ).sortedBy { it.first }

    fun colors(minute: Float): SkyColors {
        val i = keys.indexOfLast { it.first <= minute }.coerceIn(0, keys.size - 2)
        val (t0, a) = keys[i]; val (t1, b) = keys[i + 1]
        val f = if (t1 == t0) 1f else ((minute - t0) / (t1 - t0)).coerceIn(0f, 1f)
        return SkyColors(lerp(a.top, b.top, f), lerp(a.horizon, b.horizon, f), lerp(a.far, b.far, f), lerp(a.near, b.near, f))
    }

    /** 0 by day, 1 in full night. */
    fun night(minute: Float): Float =
        (if (minute < sunrise) (sunrise - 10 - minute) / 70f else (minute - maghrib - 8) / 70f).coerceIn(0f, 1f)

    /** Time runs the way the page is read: right to left in Arabic. */
    fun at(minute: Float): Offset {
        val f = (minute.coerceIn(first.toFloat(), last.toFloat()) - first) / (last - first)
        val s = sin(PI * (minute - sunrise) / (maghrib - sunrise)).toFloat()
        return Offset(if (rtl) 374 - 348 * f else 26 + 348 * f, 238 - if (s > 0) s * 64 else s * 48)
    }

    companion object {
        private fun c(a: Long, b: Long, c: Long, d: Long) = SkyColors(Color(a), Color(b), Color(c), Color(d))
        private val NIGHT = c(0xFF070C26, 0xFF1A2050, 0xFF131A44, 0xFF080D28)
    }
}

/** The full sweep from dawn plays once each time the app starts; after that it is short. */
private var dawnPlayed = false

/**
 * The minute the sky shows. It glides to [now] when the screen opens and when the
 * clock moves. With animations turned off on the phone it is simply [now].
 */
@Composable
internal fun rememberSkyMinute(sky: Sky, now: Int, animate: Boolean, fromDawn: Boolean = false): State<Float> {
    val start = when {
        !animate -> now
        fromDawn && !dawnPlayed && now > sky.first -> sky.first
        else -> (now - 170).coerceAtLeast(0)
    }
    val minute = remember { Animatable(start.toFloat()) }
    LaunchedEffect(now) {
        if (!animate) minute.snapTo(now.toFloat())
        else minute.animateTo(now.toFloat(), tween(if (fromDawn && !dawnPlayed) 1900 else 1100, easing = FastOutSlowInEasing))
        if (fromDawn) dawnPlayed = true
    }
    return minute.asState()
}

private fun shape(d: String): Path = PathParser().parsePathString(d).toPath()
private fun minaret(x: Int, top: Int) = "M${x - 5} 320V${top + 44}h-3v-5h3V${top + 22}h-2v-4h3v-8q0-5 4-8v-7" +
    "q0 4 0 7q4 3 4 8v8h3v4h-2v17h3v5h-3V320z"

private object City {
    val far = shape("M0 320V262l26-26 24 24 34-40 42 44 30-8h34l20 6h60l30-8 40 6 60-4V320z")
    val near = shape("M0 320V276h14v-8h28v10h22V262h32v18h16v-8h28v6h26v10h30v-4h12V272h102v12h10v-16h26v14h18v-8h36V320z" +
        "M222 274q-7-33 27-45 2-3 2-8h1q0 5 2 8 34 12 27 45z")
    val towers = shape(minaret(208, 188) + minaret(300, 206))
    val palm = shape("M182 292q2-26 0-44 1-1 2 0 3 18 2 44zM183 249q-12-9-20 2 10-4 20-2zM183 249q-4-14-18-11 12 3 18 11z" +
        "M183 249q12-9 20 2-10-4-20-2zM183 249q4-14 18-11-12 3-18 11zM183 249q0-12-4-16 7 3 4 16z")
    val door = shape("M241 320v-22q0-9 10-14 10 5 10 14v22z")
    val moon = shape("M76 128a19 19 0 1 1 0-32a15 15 0 1 0 0 32z")
    val cloudA = shape("M58 186q-12 0-12-9t12-9q3-13 17-11 9-11 21 0 15-1 15 11 11 1 10 9t-11 9z")
    val cloudB = shape("M328 200q-9 0-9-7t9-7q3-10 14-8 8-8 17 1 12 0 12 8 8 1 7 7t-8 6z")
    val windows = listOf(20 to 283, 20 to 294, 32 to 283, 72 to 272, 84 to 290, 118 to 280, 130 to 292, 155 to 284, 348 to 276, 360 to 290, 384 to 284)
        .map { Offset(it.first.toFloat(), it.second.toFloat()) }
    private fun rnd(i: Int, k: Int): Float { val v = sin(i * 12.9898 + k * 78.233) * 43758.5453; return (v - floor(v)).toFloat() }
    /** x, y, radius */
    val stars = List(34) { Triple(rnd(it, 1) * 400, rnd(it, 2) * 200, 0.7f + rnd(it, 3) * 1.2f) }
}

/** Laid over the picture in the dark theme, so it does not glare. */
@Composable
internal fun skyDim(): Color = if (isDarkTheme()) Color(0x52040A0C) else Color.Transparent

/**
 * The living picture: sun and prayers on the day's path, over the city. Decoration only; the words sit on top.
 * In a [tile] the words are as low as the clouds, so the cloud on their side is left out.
 */
@Composable
internal fun SkyScene(sky: Sky, prayers: List<Int>, minute: State<Float>, modifier: Modifier = Modifier, tile: Boolean = false) {
    val dim = skyDim()
    val mirror = LocalLayoutDirection.current == LayoutDirection.Ltr
    val arc = remember(sky) {
        Path().apply {
            var t = sky.first
            sky.at(t.toFloat()).let { moveTo(it.x, it.y) }
            while (t < sky.last) { t = minOf(t + 7, sky.last); sky.at(t.toFloat()).let { lineTo(it.x, it.y) } }
        }
    }
    // How far along the line each sampled minute is, so the solid part ends exactly at the sun.
    val lengths = remember(sky) {
        val out = mutableListOf(0f); var p = sky.at(sky.first.toFloat()); var t = sky.first
        while (t < sky.last) { t = minOf(t + 7, sky.last); val q = sky.at(t.toFloat()); out += out.last() + (q - p).getDistance(); p = q }
        out
    }
    val measure = remember(arc) { PathMeasure().apply { setPath(arc, false) } }
    val passed = remember(arc) { Path() }
    val loop = rememberInfiniteTransition(label = "sky")
    val drift by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(46_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "drift")
    val pulse by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3_800, easing = LinearEasing), RepeatMode.Reverse), label = "pulse")

    Canvas(modifier.clipToBounds()) {
        val t = minute.value
        val c = sky.colors(t); val night = sky.night(t)
        val s = max(size.width / 400f, size.height / 320f)
        drawRect(c.top)
        withTransform({
            translate((size.width - 400 * s) / 2, size.height - 320 * s)
            scale(s, s, Offset.Zero)
        }) {
            drawRect(Brush.verticalGradient(0.4f to c.top, 0.86f to c.horizon, startY = 0f, endY = 320f), Offset.Zero, Size(400f, 320f))
            if (night > 0f) {
                City.stars.forEachIndexed { i, (x, y, r) ->
                    drawCircle(Color.White, r, Offset(x, y), alpha = night * if (i % 4 == 0) 1f - 0.75f * pulse else 1f)
                }
                translate(if (mirror) 268f else 0f) {
                    drawCircle(Color.White, 34f, Offset(66f, 112f), alpha = 0.07f * night)
                    drawPath(City.moon, Color(0xFFFDF3D0), alpha = night)
                }
            }
            drawPath(arc, Color.White, alpha = 0.5f, style = Stroke(1.5f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, 6f))))
            val u = t.coerceIn(sky.first.toFloat(), sky.last.toFloat())
            val k = ((u - sky.first) / 7f).coerceIn(0f, lengths.size - 1f); val i = k.toInt()
            val reach = lengths[i] + (lengths[minOf(i + 1, lengths.size - 1)] - lengths[i]) * (k - i)
            passed.rewind()
            measure.getSegment(0f, reach, passed, true)
            drawPath(passed, Color.White, style = Stroke(2.5f, cap = StrokeCap.Round))
            val sun = sky.at(u)
            // Hidden by then behind the hills; fades rather than blinks out.
            val sunAlpha = (1f - night * 1.6f).coerceIn(0f, 1f)
            if (sunAlpha > 0f) {
                val halo = 44f * (1f + 0.12f * pulse)
                drawCircle(Brush.radialGradient(0f to Color(0xF2FFF3C9), 0.3f to Color(0x73FFE39A), 1f to Color(0x00FFD27A), center = sun, radius = halo), halo, sun, alpha = sunAlpha)
                drawCircle(Color(0xFFFFF6D8), 15f, sun, alpha = sunAlpha)
            }
            if (night < 1f) {
                if (!tile || !mirror) translate(drift * 28f) { drawPath(City.cloudA, Color.White, alpha = 0.55f * (1f - night)) }
                if (!tile || mirror) translate(drift * -20f) { drawPath(City.cloudB, Color.White, alpha = 0.55f * (1f - night)) }
            }
            drawPath(City.far, c.far)
            drawPath(City.near, c.near); drawPath(City.towers, c.near); drawPath(City.palm, c.near)
            drawCircle(c.near, 2.6f, Offset(208f, 181f)); drawCircle(c.near, 2.6f, Offset(300f, 199f))
            if (night > 0f) {
                City.windows.forEach { drawRect(Color(0xFFFFD97A), it, Size(5f, 6f), alpha = night) }
                drawPath(City.door, Color(0xFFFFD97A), alpha = night)
            }
            prayers.forEach { p ->
                val at = sky.at(p.toFloat())
                drawCircle(if (p <= t) Color.White else c.near, 5f, at)
                drawCircle(Color.White, 5f, at, style = Stroke(2.2f))
            }
        }
        drawRect(dim)
    }
}
