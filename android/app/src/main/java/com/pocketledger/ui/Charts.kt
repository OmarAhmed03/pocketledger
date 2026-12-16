package com.pocketledger.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Category
import com.pocketledger.data.CategorySlice
import com.pocketledger.data.DayPoint
import com.pocketledger.data.MonthPoint
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Hand-drawn charts. Design rules: no gradients, no chartjunk, one job per
 * chart, labels in Compose (crisp, RTL-aware) around a Canvas plot area,
 * tap-to-select with a readout, sequential single-hue heatmap so intensity
 * reads without relying on red/green discrimination. Time runs in the
 * reading direction (mirrored in RTL).
 */

// ---------------------------------------------------------------- helpers

@Composable
private fun chartProgress(key: Any?): Float {
    var started by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { started = true }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "chartProgress",
    )
    return progress
}

private fun localeFor(lang: String): Locale =
    if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG")

private fun percentLabel(share: Double, lang: String): String =
    fmtNumber(share * 100.0, lang) + if (lang == "ar") "٪" else "%"

/** Round an axis maximum up to a 1 / 2 / 2.5 / 5 / 10 step so gridlines land on readable values. */
private fun niceCeilCents(value: Long): Long {
    if (value <= 0L) return 100L
    val magnitude = 10.0.pow(ceil(log10(value.toDouble())) - 1.0)
    val normalized = value / magnitude
    val step = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 2.5 -> 2.5
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    return (step * magnitude).toLong().coerceAtLeast(100L)
}

@Composable
private fun ChartEmpty(modifier: Modifier = Modifier, lang: String, heightDp: Int = 168) {
    Box(
        modifier.fillMaxWidth().height(heightDp.dp)
            .clip(RoundedCornerShape(Tokens.radiusM))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(Tokens.spaceL),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                S.t("no_transactions", lang),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Tokens.spaceXs))
            Text(
                S.t("insights_empty", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color) {
    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
}

// ---------------------------------------------------------------- donut

private data class ArcSpec(
    val slice: CategorySlice,
    val name: String,
    val color: Color,
    val startFraction: Float,
    val sweepFraction: Float,
)

@Composable
fun DonutChart(
    slices: List<CategorySlice>,
    categories: List<Category>,
    lang: String,
    modifier: Modifier = Modifier,
) {
    val total = slices.sumOf { it.amountCents }
    if (slices.isEmpty() || total <= 0L) {
        ChartEmpty(modifier, lang, heightDp = 208)
        return
    }

    // Cap at 8 segments: top 7 plus an aggregated remainder, so small
    // categories stay legible instead of turning into slivers.
    val displaySlices = remember(slices) {
        if (slices.size <= 8) slices else {
            val rest = slices.drop(7)
            slices.take(7) + CategorySlice(
                categoryId = "__other__",
                amountCents = rest.sumOf { it.amountCents },
                share = rest.sumOf { it.share },
                count = rest.sumOf { it.count },
            )
        }
    }
    val specs = remember(displaySlices, categories, lang) {
        var acc = 0f
        displaySlices.map { slice ->
            val cat = categories.firstOrNull { it.id == slice.categoryId }
            val sweep = (slice.amountCents.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            ArcSpec(
                slice = slice,
                name = cat?.name(lang) ?: if (lang == "ar") "أخرى" else "Other",
                color = parseColor(cat?.colorHex ?: "#5A6C7D"),
                startFraction = acc,
                sweepFraction = sweep,
            ).also { acc += sweep }
        }
    }

    var selectedId by remember(slices) { mutableStateOf<String?>(null) }
    val selected = specs.firstOrNull { it.slice.categoryId == selectedId }
    val progress = chartProgress(slices)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current
    val ringStroke = remember(density) { with(density) { Stroke(width = 30.dp.toPx()) } }
    val ringStrokeSelected = remember(density) { with(density) { Stroke(width = 38.dp.toPx()) } }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    val description = remember(specs, lang) {
        val top = specs.maxByOrNull { it.slice.amountCents }
        if (top == null) "" else if (lang == "ar")
            "رسم دائري. أكبر فئة ${top.name} بنسبة ${percentLabel(top.slice.share, lang)}"
        else "Donut chart. Largest category ${top.name} at ${percentLabel(top.slice.share, lang)}"
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth >= 540.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DonutCanvas(
                    specs, selectedId, selected, total, lang, progress, rtl,
                    description, trackColor, ringStroke, ringStrokeSelected,
                ) { selectedId = it }
                Spacer(Modifier.width(Tokens.spaceXl))
                Box(Modifier.weight(1f)) { DonutLegend(specs, selectedId, lang) { selectedId = it } }
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                DonutCanvas(
                    specs, selectedId, selected, total, lang, progress, rtl,
                    description, trackColor, ringStroke, ringStrokeSelected,
                ) { selectedId = it }
                Spacer(Modifier.height(Tokens.spaceM))
                DonutLegend(specs, selectedId, lang) { selectedId = it }
            }
        }
    }
}

@Composable
private fun DonutCanvas(
    specs: List<ArcSpec>,
    selectedId: String?,
    selected: ArcSpec?,
    total: Long,
    lang: String,
    progress: Float,
    rtl: Boolean,
    description: String,
    trackColor: Color,
    ringStroke: Stroke,
    ringStrokeSelected: Stroke,
    onSelect: (String?) -> Unit,
) {
    Box(Modifier.size(208.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(specs, rtl) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dist = hypot(offset.x - cx, offset.y - cy)
                        val ringRadius = minOf(size.width, size.height) / 2f - 19.dp.toPx()
                        if (dist < ringRadius - 30.dp.toPx() || dist > ringRadius + 30.dp.toPx()) {
                            onSelect(null)
                            return@detectTapGestures
                        }
                        var degrees = Math.toDegrees(
                            atan2((offset.y - cy).toDouble(), (offset.x - cx).toDouble())
                        ).toFloat() + 90f // 0 at top
                        if (rtl) degrees = -degrees
                        val fraction = ((degrees % 360f) + 360f) % 360f / 360f
                        val hit = specs.firstOrNull {
                            fraction >= it.startFraction &&
                                fraction < it.startFraction + it.sweepFraction
                        } ?: specs.last()
                        onSelect(
                            if (selectedId == hit.slice.categoryId) null else hit.slice.categoryId
                        )
                    }
                }
        ) {
            val inset = 19.dp.toPx()
            val arcSize = Size(minOf(size.width, size.height) - inset * 2f, minOf(size.width, size.height) - inset * 2f)
            val topLeft = Offset((size.width - arcSize.width) / 2f, (size.height - arcSize.height) / 2f)
            drawArc(trackColor, -90f, 360f, useCenter = false, topLeft = topLeft, size = arcSize, style = ringStroke)
            val direction = if (rtl) -1f else 1f
            for (spec in specs) {
                val isSelected = spec.slice.categoryId == selectedId
                val gap = if (spec.sweepFraction > 0.02f) 1.6f else 0f
                val sweep = (spec.sweepFraction * 360f * progress - gap).coerceAtLeast(0f)
                if (sweep <= 0f) continue
                val start = -90f + direction * (spec.startFraction * 360f * progress + gap / 2f)
                drawArc(
                    color = if (selectedId == null || isSelected) spec.color
                            else spec.color.copy(alpha = 0.32f),
                    startAngle = start,
                    sweepAngle = direction * sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = if (isSelected) ringStrokeSelected else ringStroke,
                )
            }
        }
        Column(
            Modifier.width(124.dp).padding(horizontal = Tokens.spaceXs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                selected?.name ?: if (lang == "ar") "الإجمالي" else "Total",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            )
            Text(
                fmtNumber((selected?.slice?.amountCents ?: total) / 100.0, lang),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                maxLines = 1, textAlign = TextAlign.Center,
            )
            if (selected != null) {
                Text(
                    percentLabel(selected.slice.share, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DonutLegend(
    specs: List<ArcSpec>,
    selectedId: String?,
    lang: String,
    onSelect: (String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (spec in specs) {
            val isSelected = spec.slice.categoryId == selectedId
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(Tokens.radiusS))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.surfaceVariant
                        else Color.Transparent
                    )
                    .clickable {
                        onSelect(if (isSelected) null else spec.slice.categoryId)
                    }
                    .semantics {
                        selected = isSelected
                        contentDescription =
                            "${spec.name}, ${fmtNumber(spec.slice.amountCents / 100.0, lang)}, " +
                                percentLabel(spec.slice.share, lang)
                    }
                    .padding(horizontal = Tokens.spaceS, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LegendDot(spec.color)
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    spec.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    fmtNumber(spec.slice.amountCents / 100.0, lang),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    percentLabel(spec.slice.share, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(52.dp),
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}


// ---------------------------------------------------------------- month bars

@Composable
fun MonthBars(
    points: List<MonthPoint>,
    lang: String,
    currency: String,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty() || points.all { it.incomeCents == 0L && it.expenseCents == 0L }) {
        ChartEmpty(modifier, lang)
        return
    }
    val locale = remember(lang) { localeFor(lang) }
    val maxCents = remember(points) {
        niceCeilCents(points.maxOf { maxOf(it.incomeCents, it.expenseCents) })
    }
    val monthShort = remember(points, locale) {
        val fmt = DateTimeFormatter.ofPattern("MMM", locale)
        points.map { it.month.format(fmt) }
    }
    val monthFull = remember(points, locale) {
        val fmt = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
        points.map { it.month.format(fmt) }
    }
    var selectedIndex by remember(points) { mutableStateOf(points.lastIndex) }
    val selected = points[selectedIndex.coerceIn(0, points.lastIndex)]
    val progress = chartProgress(points)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val income = incomeColor()
    val expenseColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val highlightColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier.fillMaxWidth()) {
        // Readout for the selected month; fixed height so the plot never jumps.
        Column(Modifier.heightIn(min = 46.dp)) {
            Text(monthFull[selectedIndex.coerceIn(0, points.lastIndex)],
                style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(Tokens.spaceL),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(income)
                    Spacer(Modifier.width(Tokens.spaceXs))
                    Text(
                        "${S.t("income", lang)} ${fmtMoney(selected.incomeCents, currency, lang)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(expenseColor)
                    Spacer(Modifier.width(Tokens.spaceXs))
                    Text(
                        "${S.t("expenses", lang)} ${fmtMoney(selected.expenseCents, currency, lang)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row {
            // Y axis labels in Compose for crisp, localised text.
            Column(
                Modifier.width(58.dp).height(180.dp).padding(end = Tokens.spaceS),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                for (fraction in listOf(1.0, 0.5, 0.0)) {
                    Text(
                        fmtMoney((maxCents * fraction).toLong(), currency, lang, compact = true),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(
                    Modifier.fillMaxWidth().height(180.dp)
                        .semantics {
                            contentDescription = if (lang == "ar")
                                "أعمدة الدخل والمصاريف الشهرية. ${monthFull[selectedIndex.coerceIn(0, points.lastIndex)]}"
                            else "Monthly income and expense bars. ${monthFull[selectedIndex.coerceIn(0, points.lastIndex)]}"
                        }
                        .pointerInput(points, rtl) {
                            detectTapGestures { offset ->
                                val colW = size.width.toFloat() / points.size
                                val visual = (offset.x / colW).toInt().coerceIn(0, points.lastIndex)
                                selectedIndex = if (rtl) points.lastIndex - visual else visual
                            }
                        }
                ) {
                    val topPad = 8.dp.toPx()
                    val baseline = size.height - 1.dp.toPx()
                    val plotH = baseline - topPad
                    val colW = size.width / points.size
                    val gap = 3.dp.toPx()
                    val groupW = minOf(colW * 0.64f, 52.dp.toPx())
                    val barW = (groupW - gap) / 2f
                    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                    fun visualX(logicalIndex: Int): Float {
                        val visual = if (rtl) points.lastIndex - logicalIndex else logicalIndex
                        return visual * colW
                    }
                    // Selected column wash.
                    drawRoundRect(
                        color = highlightColor.copy(alpha = 0.55f),
                        topLeft = Offset(visualX(selectedIndex.coerceIn(0, points.lastIndex)) + 2.dp.toPx(), 0f),
                        size = Size(colW - 4.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                    )
                    // Gridlines at 0 / 50 / 100%.
                    for (step in 0..2) {
                        val fraction = step / 2f
                        val y = baseline - plotH * fraction
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }
                    for ((index, point) in points.withIndex()) {
                        val groupX = visualX(index) + (colW - groupW) / 2f
                        // Income sits on the reading-start side of the pair.
                        val incomeX = if (rtl) groupX + barW + gap else groupX
                        val expenseX = if (rtl) groupX else groupX + barW + gap
                        val incomeH = plotH * (point.incomeCents.toFloat() / maxCents) * progress
                        val expenseH = plotH * (point.expenseCents.toFloat() / maxCents) * progress
                        if (incomeH > 0f) {
                            drawRoundRect(income, Offset(incomeX, baseline - incomeH),
                                Size(barW, incomeH), corner)
                            // Square off the bottom corners against the baseline.
                            drawRect(income, Offset(incomeX, baseline - minOf(4.dp.toPx(), incomeH)),
                                Size(barW, minOf(4.dp.toPx(), incomeH)))
                        }
                        if (expenseH > 0f) {
                            drawRoundRect(expenseColor, Offset(expenseX, baseline - expenseH),
                                Size(barW, expenseH), corner)
                            drawRect(expenseColor, Offset(expenseX, baseline - minOf(4.dp.toPx(), expenseH)),
                                Size(barW, minOf(4.dp.toPx(), expenseH)))
                        }
                    }
                }
                Spacer(Modifier.height(Tokens.spaceXs))
                Row(Modifier.fillMaxWidth()) {
                    for ((index, label) in monthShort.withIndex()) {
                        // Thin out labels on a 12-month view; always keep the last.
                        val show = points.size <= 6 || index % 2 == 0 || index == points.lastIndex
                        Text(
                            if (show) label else "",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (index == selectedIndex) FontWeight.SemiBold
                                         else FontWeight.Normal,
                            color = if (index == selectedIndex) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- cumulative line

@Composable
fun CumulativeLine(
    points: List<DayPoint>,
    lang: String,
    currency: String,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty() || points.all { it.cumulativeCents == 0L }) {
        ChartEmpty(modifier, lang)
        return
    }
    val locale = remember(lang) { localeFor(lang) }
    val maxCents = remember(points) { niceCeilCents(points.maxOf { it.cumulativeCents }) }
    val dateFmt = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }
    val xLabels = remember(points, dateFmt) {
        listOf(
            points.first().date.format(dateFmt),
            points[points.size / 2].date.format(dateFmt),
            points.last().date.format(dateFmt),
        )
    }
    var selectedIndex by remember(points) { mutableStateOf(points.lastIndex) }
    val selected = points[selectedIndex.coerceIn(0, points.lastIndex)]
    val progress = chartProgress(points)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val guideColor = MaterialTheme.colorScheme.outline
    // Reused across frames; reset and rebuilt in draw, never reallocated.
    val areaPath = remember { Path() }

    Column(modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(min = 46.dp)) {
            Text(
                "${S.t("cumulative", lang)} · ${selected.date.format(dateFmt)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "${fmtMoney(selected.cumulativeCents, currency, lang)}" +
                    "  ·  ${S.t("expenses", lang)} ${fmtMoney(selected.expenseCents, currency, lang)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row {
            Column(
                Modifier.width(58.dp).height(180.dp).padding(end = Tokens.spaceS),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                for (fraction in listOf(1.0, 0.5, 0.0)) {
                    Text(
                        fmtMoney((maxCents * fraction).toLong(), currency, lang, compact = true),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(
                    Modifier.fillMaxWidth().height(180.dp)
                        .semantics {
                            contentDescription = if (lang == "ar")
                                "خط الصرف التراكمي. الإجمالي ${fmtMoney(points.last().cumulativeCents, currency, lang)}"
                            else "Cumulative spending line. Total ${fmtMoney(points.last().cumulativeCents, currency, lang)}"
                        }
                        .pointerInput(points, rtl) {
                            detectTapGestures { offset ->
                                val pad = 6.dp.toPx()
                                val usable = (size.width - pad * 2f).coerceAtLeast(1f)
                                var fraction = ((offset.x - pad) / usable).coerceIn(0f, 1f)
                                if (rtl) fraction = 1f - fraction
                                selectedIndex = if (points.size == 1) 0
                                    else (fraction * points.lastIndex).roundToInt()
                                        .coerceIn(0, points.lastIndex)
                            }
                        }
                ) {
                    val padX = 6.dp.toPx()
                    val topPad = 10.dp.toPx()
                    val baseline = size.height - 6.dp.toPx()
                    val plotH = baseline - topPad
                    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)

                    fun xFor(index: Int): Float {
                        val fraction = if (points.size == 1) 0.5f
                            else index.toFloat() / points.lastIndex.toFloat()
                        val logical = padX + fraction * plotW
                        return if (rtl) size.width - logical else logical
                    }
                    fun yFor(cents: Long): Float =
                        baseline - plotH * (cents.toFloat() / maxCents.toFloat())

                    for (step in 0..2) {
                        val fraction = step / 2f
                        val y = baseline - plotH * fraction
                        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    }

                    // Reveal left-to-right (right-to-left in RTL) on first composition.
                    val revealLeft = if (rtl) size.width * (1f - progress) else 0f
                    val revealRight = if (rtl) size.width else size.width * progress
                    clipRect(left = revealLeft, top = 0f, right = revealRight, bottom = size.height) {
                        areaPath.reset()
                        areaPath.moveTo(xFor(0), baseline)
                        for ((index, point) in points.withIndex()) {
                            areaPath.lineTo(xFor(index), yFor(point.cumulativeCents))
                        }
                        areaPath.lineTo(xFor(points.lastIndex), baseline)
                        areaPath.close()
                        drawPath(areaPath, lineColor.copy(alpha = 0.09f))
                        if (points.size == 1) {
                            drawCircle(lineColor, 4.dp.toPx(),
                                Offset(xFor(0), yFor(points[0].cumulativeCents)))
                        } else {
                            for (index in 0 until points.lastIndex) {
                                drawLine(
                                    color = lineColor,
                                    start = Offset(xFor(index), yFor(points[index].cumulativeCents)),
                                    end = Offset(xFor(index + 1), yFor(points[index + 1].cumulativeCents)),
                                    strokeWidth = 2.5.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }

                    val sel = selectedIndex.coerceIn(0, points.lastIndex)
                    val selX = xFor(sel)
                    val selY = yFor(points[sel].cumulativeCents)
                    drawLine(guideColor.copy(alpha = 0.7f * progress),
                        Offset(selX, topPad), Offset(selX, baseline), strokeWidth = 1.dp.toPx())
                    drawCircle(lineColor.copy(alpha = progress), 5.dp.toPx(), Offset(selX, selY))
                    drawCircle(Color.White.copy(alpha = progress), 2.2.dp.toPx(), Offset(selX, selY))
                }
                Spacer(Modifier.height(Tokens.spaceXs))
                Row(Modifier.fillMaxWidth()) {
                    Text(xLabels[0], style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f), maxLines = 1)
                    Text(xLabels[1], style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1)
                    Text(xLabels[2], style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.End, maxLines = 1)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- heatmap

@Composable
fun SpendHeatmap(
    points: List<DayPoint>,
    lang: String,
    modifier: Modifier = Modifier,
) {
    if (points.isEmpty()) {
        ChartEmpty(modifier, lang)
        return
    }
    val locale = remember(lang) { localeFor(lang) }
    val today = remember { LocalDate.now() }
    val sorted = remember(points) { points.sortedBy { it.date } }
    val firstOffset = remember(sorted) { sorted.first().date.dayOfWeek.value - 1 } // Monday = 0
    val weeks = remember(sorted, firstOffset) { (firstOffset + sorted.size + 6) / 7 }
    // Quartile thresholds of non-zero days, so one rent payment does not
    // wash every ordinary day down to the palest shade.
    val thresholds = remember(sorted) {
        val nonzero = sorted.map { it.expenseCents }.filter { it > 0 }.sorted()
        if (nonzero.isEmpty()) longArrayOf(0, 0, 0) else longArrayOf(
            nonzero[nonzero.size / 4],
            nonzero[nonzero.size / 2],
            nonzero[(nonzero.size * 3) / 4],
        )
    }
    val weekdayLabels = remember(locale) {
        (1..7).map { DayOfWeek.of(it).getDisplayName(TextStyle.SHORT, locale) }
    }
    val dayLabels = remember(sorted, lang) { sorted.map { fmtNumber(it.date.dayOfMonth.toDouble(), lang) } }
    val dateFmt = remember(locale) { DateTimeFormatter.ofPattern("EEE, d MMM", locale) }

    var selectedDate by remember(sorted) {
        mutableStateOf(
            sorted.firstOrNull { it.date == today }?.date
                ?: sorted.maxByOrNull { it.expenseCents }?.date
                ?: sorted.first().date
        )
    }
    val selected = sorted.firstOrNull { it.date == selectedDate } ?: sorted.first()
    val progress = chartProgress(sorted)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val density = LocalDensity.current

    val baseColor = MaterialTheme.colorScheme.tertiary
    val zeroColor = MaterialTheme.colorScheme.surfaceVariant
    val outlineColor = MaterialTheme.colorScheme.onSurface
    val dayTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val dayTextOnStrong = MaterialTheme.colorScheme.onTertiary
    val levelAlphas = remember { floatArrayOf(0.18f, 0.38f, 0.62f, 0.92f) }
    val dayPaint = remember(density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = with(density) { 12.dp.toPx() }
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        }
    }
    val selectedStroke = remember(density) { with(density) { Stroke(width = 2.dp.toPx()) } }

    fun levelFor(cents: Long): Int = when {
        cents <= 0L -> 0
        cents <= thresholds[0] -> 1
        cents <= thresholds[1] -> 2
        cents <= thresholds[2] -> 3
        else -> 4
    }

    Column(modifier.fillMaxWidth()) {
        Column(Modifier.heightIn(min = 46.dp)) {
            Text(selected.date.format(dateFmt), style = MaterialTheme.typography.titleSmall)
            Text(
                if (selected.expenseCents > 0)
                    "${S.t("expenses", lang)} ${fmtNumber(selected.expenseCents / 100.0, lang)}"
                else if (lang == "ar") "يوم من غير مصاريف" else "No spending",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row(Modifier.fillMaxWidth()) {
            for (label in weekdayLabels) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(Tokens.spaceXs))
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(7f / weeks.coerceAtLeast(1).toFloat())
                .semantics {
                    contentDescription = if (lang == "ar")
                        "تقويم الصرف اليومي. ${selected.date.format(dateFmt)}"
                    else "Daily spending calendar. ${selected.date.format(dateFmt)}"
                }
                .pointerInput(sorted, rtl, weeks) {
                    detectTapGestures { offset ->
                        val gap = 4.dp.toPx()
                        val cellW = (size.width - gap * 6f) / 7f
                        val cellH = (size.height - gap * (weeks - 1).coerceAtLeast(0)) / weeks
                        val visualCol = (offset.x / (cellW + gap)).toInt().coerceIn(0, 6)
                        val row = (offset.y / (cellH + gap)).toInt().coerceIn(0, weeks - 1)
                        val col = if (rtl) 6 - visualCol else visualCol
                        val index = row * 7 + col - firstOffset
                        if (index in sorted.indices) selectedDate = sorted[index].date
                    }
                }
        ) {
            val gap = 4.dp.toPx()
            val cellW = (size.width - gap * 6f) / 7f
            val cellH = (size.height - gap * (weeks - 1).coerceAtLeast(0)) / weeks
            val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
            for ((index, point) in sorted.withIndex()) {
                val slot = firstOffset + index
                val logicalCol = slot % 7
                val row = slot / 7
                val visualCol = if (rtl) 6 - logicalCol else logicalCol
                val x = visualCol * (cellW + gap)
                val y = row * (cellH + gap)
                val isFuture = point.date.isAfter(today)
                val level = levelFor(point.expenseCents)
                val fill = when {
                    isFuture -> zeroColor.copy(alpha = 0.35f * progress)
                    level == 0 -> zeroColor.copy(alpha = progress)
                    else -> baseColor.copy(alpha = levelAlphas[level - 1] * progress)
                }
                drawRoundRect(fill, Offset(x, y), Size(cellW, cellH), corner)
                if (point.date == selectedDate) {
                    drawRoundRect(
                        color = outlineColor,
                        topLeft = Offset(x + 1.dp.toPx(), y + 1.dp.toPx()),
                        size = Size(cellW - 2.dp.toPx(), cellH - 2.dp.toPx()),
                        cornerRadius = corner,
                        style = selectedStroke,
                    )
                }
                dayPaint.color = android.graphics.Color.argb(
                    ((if (isFuture) 0.45f else 1f) * progress * 255).toInt().coerceIn(0, 255),
                    ((if (level >= 3 && !isFuture) dayTextOnStrong else dayTextColor).red * 255).toInt(),
                    ((if (level >= 3 && !isFuture) dayTextOnStrong else dayTextColor).green * 255).toInt(),
                    ((if (level >= 3 && !isFuture) dayTextOnStrong else dayTextColor).blue * 255).toInt(),
                )
                val baseline = y + cellH / 2f - (dayPaint.descent() + dayPaint.ascent()) / 2f
                drawContext.canvas.nativeCanvas.drawText(
                    dayLabels[index], x + cellW / 2f, baseline, dayPaint
                )
            }
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (lang == "ar") "أقل" else "Less",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Tokens.spaceS))
            Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(zeroColor))
            for (alpha in levelAlphas) {
                Spacer(Modifier.width(Tokens.spaceXs))
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp))
                    .background(baseColor.copy(alpha = alpha)))
            }
            Spacer(Modifier.width(Tokens.spaceS))
            Text(if (lang == "ar") "أكتر" else "More",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
