package com.pocketledger.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Period
import com.pocketledger.data.Reports
import com.pocketledger.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Reports: one scrollable, honest view of where the money went.
 * Every aggregation is remembered against (data, period); sections with no
 * data say so plainly instead of rendering empty charts.
 */
@Composable
fun ReportsScreen(repo: Repository, lang: String) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val locale = remember(lang) { if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG") }
    val today = remember { LocalDate.now() }

    var mode by remember { mutableStateOf("month") } // week | month | year
    var selectedMonth by remember { mutableStateOf(YearMonth.now()) }
    var selectedYear by remember { mutableStateOf(today.year) }
    var monthsCount by remember { mutableStateOf(6) }
    var exporting by remember { mutableStateOf(false) }

    val period = remember(mode, selectedMonth, selectedYear, today) {
        when (mode) {
            "week" -> Period.week(today)
            "year" -> Period.year(selectedYear)
            else -> Period.month(selectedMonth)
        }
    }
    val previousPeriod = remember(mode, period) {
        when (mode) {
            "week" -> Period(period.start.minusWeeks(1), period.end.minusWeeks(1))
            "year" -> Period(period.start.minusYears(1), period.end.minusYears(1))
            else -> Period.month(YearMonth.from(period.start).minusMonths(1))
        }
    }
    val periodLabel = remember(period, mode, locale) {
        when (mode) {
            "month" -> YearMonth.from(period.start)
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
            "year" -> fmtNumber(period.start.year.toDouble(), lang)
            else -> {
                val fmt = DateTimeFormatter.ofPattern("d MMM", locale)
                "${period.start.format(fmt)} – ${period.end.format(fmt)} " +
                    fmtNumber(period.end.year.toDouble(), lang)
            }
        }
    }

    // ---- Aggregations, remembered against data + period ----
    val summary = remember(data, period) { Reports.summary(data.transactions, period) }
    val previousSummary = remember(data, previousPeriod) {
        Reports.summary(data.transactions, previousPeriod)
    }
    val slices = remember(data, period) { Reports.byCategory(data.transactions, period) }
    val daily = remember(data, period) { Reports.dailySeries(data.transactions, period) }
    val topExpenses = remember(data, period) { Reports.topExpenses(data.transactions, period, 5) }
    val topMerchants = remember(data, period) { Reports.topMerchants(data.transactions, period, 5) }
    val barsEndMonth = if (mode == "month") selectedMonth else YearMonth.now()
    val monthPoints = remember(data, monthsCount, barsEndMonth) {
        Reports.monthlySeries(data.transactions, monthsCount, barsEndMonth)
    }
    val currentMonth = remember(today) { YearMonth.from(today) }
    val heatmapPoints = remember(data, currentMonth) {
        Reports.dailySeries(data.transactions, Period.month(currentMonth))
    }
    val budgetMonth = if (mode == "month") selectedMonth else currentMonth
    val budgetStatuses = remember(data, budgetMonth) { Reports.budgetStatuses(data, budgetMonth) }
    val forecast = remember(data, today) { Reports.monthEndForecastCents(data.transactions, today) }
    val currentMonthSummary = remember(data, currentMonth) {
        Reports.summary(data.transactions, Period.month(currentMonth))
    }
    val insights = remember(data, today) { Reports.insights(data, today) }
    val periodEmpty = summary.txCount == 0

    fun runExport(kind: String) {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val intent = withContext(Dispatchers.IO) {
                    when (kind) {
                        "csv" -> exportCsv(context, data, lang)
                        "pdf" -> exportPdfReport(context, data, lang)
                        else -> exportBackup(context, repo.exportJson())
                    }
                }
                shareIntent(context, intent, lang)
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    if (lang == "ar") "التصدير فشل، جرّب تاني" else "Export failed, please try again",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                exporting = false
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Tokens.spaceL, end = Tokens.spaceL,
            top = Tokens.spaceL, bottom = 96.dp,
        ),
    ) {
        // ------------------------------------------------ header + period
        item {
            Text(S.t("reports_title", lang), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(Tokens.spaceXs))
            Text(
                periodLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Tokens.spaceL))
            SegmentedChoice(
                options = listOf(
                    "week" to S.t("week", lang),
                    "month" to S.t("month", lang),
                    "year" to S.t("year", lang),
                ),
                selected = mode,
                onSelect = { mode = it },
                modifier = Modifier.fillMaxWidth(),
            )
            if (mode == "month" || mode == "year") {
                Spacer(Modifier.height(Tokens.spaceS))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val canGoForward = if (mode == "month") selectedMonth < currentMonth
                        else selectedYear < today.year
                    IconButton(
                        onClick = {
                            if (mode == "month") selectedMonth = selectedMonth.minusMonths(1)
                            else selectedYear -= 1
                        },
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = if (lang == "ar") "الفترة اللي فاتت" else "Previous period"
                        },
                    ) {
                        Icon(
                            if (lang == "ar") Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                            contentDescription = null,
                        )
                    }
                    Text(
                        periodLabel,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                    )
                    IconButton(
                        onClick = {
                            if (mode == "month") selectedMonth = selectedMonth.plusMonths(1)
                            else selectedYear += 1
                        },
                        enabled = canGoForward,
                        modifier = Modifier.size(48.dp).semantics {
                            contentDescription = if (lang == "ar") "الفترة اللي جاية" else "Next period"
                        },
                    ) {
                        Icon(
                            if (lang == "ar") Icons.Filled.ChevronLeft else Icons.Filled.ChevronRight,
                            contentDescription = null,
                        )
                    }
                }
            }
        }

        if (periodEmpty) {
            item {
                Spacer(Modifier.height(Tokens.spaceL))
                AppCard(Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Filled.BarChart,
                        title = S.t("no_transactions", lang),
                        subtitle = S.t("no_transactions_sub", lang) + " " +
                            if (lang == "ar")
                                "أو حمّل بيانات تجريبية عشان تشوف التقارير شكلها إيه."
                            else "Or load sample data to see what the reports look like.",
                        actionLabel = if (!data.settings.sampleData) S.t("load_sample", lang) else null,
                        onAction = if (!data.settings.sampleData) ({ repo.loadSampleData() }) else null,
                    )
                }
            }
        } else {
            // ------------------------------------------------ summary
            item {
                SectionHeader(S.t("summary", lang))
                AppCard(Modifier.fillMaxWidth()) {
                    Text(
                        S.t("net", lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MoneyText(
                        summary.netCents, currency, lang,
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (summary.netCents >= 0) incomeColor()
                                else MaterialTheme.colorScheme.error,
                        showSign = summary.netCents > 0,
                    )
                    Spacer(Modifier.height(Tokens.spaceL))
                    Row {
                        SummaryAmount(
                            label = S.t("income", lang),
                            cents = summary.incomeCents,
                            currency = currency, lang = lang,
                            dotColor = incomeColor(),
                            modifier = Modifier.weight(1f),
                        )
                        SummaryAmount(
                            label = S.t("expenses", lang),
                            cents = summary.expenseCents,
                            currency = currency, lang = lang,
                            dotColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceL))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Tokens.spaceM))
                    Row {
                        StatCell(
                            label = S.t("savings_rate", lang),
                            value = percentText(summary.savingsRate, lang),
                            valueColor = when {
                                summary.incomeCents == 0L -> MaterialTheme.colorScheme.onSurface
                                summary.savingsRate >= 0.2 -> incomeColor()
                                summary.savingsRate < 0 -> MaterialTheme.colorScheme.error
                                else -> warningColor()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = S.t("avg_daily", lang),
                            value = fmtMoney(summary.avgDailyExpenseCents, currency, lang),
                            modifier = Modifier.weight(1f),
                        )
                        StatCell(
                            label = S.t("no_spend_days", lang),
                            value = fmtNumber(summary.noSpendDays.toDouble(), lang),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceS))
                    Text(
                        "${fmtNumber(summary.txCount.toDouble(), lang)} ${S.t("transactions_count", lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ------------------------------------------------ by category
            item {
                SectionHeader(S.t("by_category", lang))
                AppCard(Modifier.fillMaxWidth()) {
                    DonutChart(slices, data.categories, lang)
                    if (slices.isNotEmpty()) {
                        Spacer(Modifier.height(Tokens.spaceM))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(Tokens.spaceS))
                        val maxAmount = slices.maxOf { it.amountCents }.coerceAtLeast(1)
                        slices.take(10).forEachIndexed { index, slice ->
                            val cat = data.category(slice.categoryId)
                            val color = parseColor(cat?.colorHex ?: "#5A6C7D")
                            if (index > 0) Spacer(Modifier.height(Tokens.spaceM))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconAvatar(cat?.icon ?: "label", cat?.colorHex ?: "#5A6C7D", size = 40)
                                Spacer(Modifier.width(Tokens.spaceM))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        cat?.name(lang) ?: slice.categoryId,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${fmtNumber(slice.count.toDouble(), lang)} ${S.t("transactions_count", lang)}" +
                                            " · ${percentText(slice.share, lang)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                MoneyText(slice.amountCents, currency, lang)
                            }
                            Spacer(Modifier.height(Tokens.spaceXs))
                            RankBar(
                                fraction = slice.amountCents.toFloat() / maxAmount.toFloat(),
                                color = color,
                            )
                        }
                    }
                }
            }
        }

        // ------------------------------------------------ income vs expense
        item {
            SectionHeader(S.t("income_vs_expense", lang))
            AppCard(Modifier.fillMaxWidth()) {
                SegmentedChoice(
                    options = listOf(
                        "6" to S.t("last_6_months", lang),
                        "12" to S.t("last_12_months", lang),
                    ),
                    selected = monthsCount.toString(),
                    onSelect = { monthsCount = it.toInt() },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Tokens.spaceL))
                MonthBars(monthPoints, lang, currency)
            }
        }

        if (!periodEmpty) {
            // ------------------------------------------------ cumulative
            item {
                SectionHeader(S.t("daily_spend", lang))
                AppCard(Modifier.fillMaxWidth()) {
                    Text(
                        periodLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.spaceS))
                    CumulativeLine(daily, lang, currency)
                }
            }

            // ------------------------------------------------ comparison
            item {
                SectionHeader(
                    when (mode) {
                        "week" -> if (lang == "ar") "مقارنة بالأسبوع اللي فات" else "vs last week"
                        "year" -> if (lang == "ar") "مقارنة بالسنة اللي فاتت" else "vs last year"
                        else -> S.t("comparison", lang)
                    }
                )
                AppCard(Modifier.fillMaxWidth()) {
                    ComparisonRow(
                        label = S.t("income", lang),
                        current = summary.incomeCents,
                        previous = previousSummary.incomeCents,
                        higherIsGood = true, currency = currency, lang = lang,
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    ComparisonRow(
                        label = S.t("expenses", lang),
                        current = summary.expenseCents,
                        previous = previousSummary.expenseCents,
                        higherIsGood = false, currency = currency, lang = lang,
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    ComparisonRow(
                        label = S.t("net", lang),
                        current = summary.netCents,
                        previous = previousSummary.netCents,
                        higherIsGood = true, currency = currency, lang = lang,
                    )
                }
            }

            // ------------------------------------------------ top expenses
            if (topExpenses.isNotEmpty()) {
                item {
                    SectionHeader(S.t("top_expenses", lang))
                    AppCard(Modifier.fillMaxWidth()) {
                        topExpenses.forEachIndexed { index, tx ->
                            val cat = data.category(tx.categoryId)
                            if (index > 0) {
                                Spacer(Modifier.height(Tokens.spaceS))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(Modifier.height(Tokens.spaceS))
                            }
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    fmtNumber((index + 1).toDouble(), lang),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(24.dp),
                                    textAlign = TextAlign.Center,
                                )
                                IconAvatar(cat?.icon ?: "label", cat?.colorHex ?: "#5A6C7D", size = 40)
                                Spacer(Modifier.width(Tokens.spaceM))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        tx.merchant.ifBlank { tx.note }
                                            .ifBlank { cat?.name(lang) ?: "" },
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(cat?.name(lang), dateLabel(tx.date, lang))
                                            .joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                MoneyText(tx.amountCents, currency, lang)
                            }
                        }
                    }
                }
            }

            // ------------------------------------------------ top merchants
            if (topMerchants.isNotEmpty()) {
                item {
                    SectionHeader(S.t("top_merchants", lang))
                    AppCard(Modifier.fillMaxWidth()) {
                        val maxAmount = topMerchants.maxOf { it.amountCents }.coerceAtLeast(1)
                        topMerchants.forEachIndexed { index, merchant ->
                            if (index > 0) Spacer(Modifier.height(Tokens.spaceM))
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        merchant.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${fmtNumber(merchant.count.toDouble(), lang)} ${S.t("transactions_count", lang)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                MoneyText(merchant.amountCents, currency, lang)
                            }
                            Spacer(Modifier.height(Tokens.spaceXs))
                            RankBar(
                                fraction = merchant.amountCents.toFloat() / maxAmount.toFloat(),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // ------------------------------------------------ heatmap (current month)
        item {
            SectionHeader(S.t("heatmap", lang))
            AppCard(Modifier.fillMaxWidth()) {
                Text(
                    currentMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Tokens.spaceS))
                SpendHeatmap(heatmapPoints, lang)
            }
        }

        // ------------------------------------------------ budget vs actual
        item {
            SectionHeader(S.t("budget_vs_actual", lang))
            AppCard(Modifier.fillMaxWidth()) {
                if (budgetMonth != currentMonth) {
                    Text(
                        budgetMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                }
                if (budgetStatuses.isEmpty()) {
                    Text(S.t("no_budget", lang), style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(Tokens.spaceXs))
                    Text(
                        S.t("no_budget_sub", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    budgetStatuses.forEachIndexed { index, status ->
                        val cat = status.budget.categoryId?.let { data.category(it) }
                        if (index > 0) Spacer(Modifier.height(Tokens.spaceL))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (cat != null) {
                                IconAvatar(cat.icon, cat.colorHex, size = 36)
                                Spacer(Modifier.width(Tokens.spaceM))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    cat?.name(lang) ?: S.t("overall", lang),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    "${fmtMoney(status.spentCents, currency, lang)} ${S.t("spent", lang)}" +
                                        " · ${percentText(status.fraction, lang)} ${S.t("of_budget", lang)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val remaining = status.budget.amountCents - status.spentCents
                            Text(
                                if (status.over)
                                    "${fmtMoney(-remaining, currency, lang)} ${S.t("over_budget", lang)}"
                                else
                                    "${fmtMoney(remaining, currency, lang)} ${S.t("left", lang)}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = when {
                                    status.over -> MaterialTheme.colorScheme.error
                                    status.fraction >= 0.85 -> warningColor()
                                    else -> incomeColor()
                                },
                            )
                        }
                        Spacer(Modifier.height(Tokens.spaceS))
                        BudgetProgress(status.fraction, status.over)
                        Spacer(Modifier.height(Tokens.spaceXs))
                        Text(
                            "${S.t("monthly_budget", lang)}: " +
                                fmtMoney(status.budget.amountCents, currency, lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ------------------------------------------------ forecast
        item {
            SectionHeader(S.t("forecast", lang))
            AppCard(Modifier.fillMaxWidth()) {
                Text(
                    currentMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MoneyText(
                    forecast, currency, lang,
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (currentMonthSummary.incomeCents > 0 &&
                        forecast > currentMonthSummary.incomeCents
                    ) warningColor() else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(Tokens.spaceM))
                val daysLeft = (currentMonth.lengthOfMonth() - today.dayOfMonth).coerceAtLeast(0)
                Row {
                    StatCell(
                        label = S.t("spent", lang),
                        value = fmtMoney(currentMonthSummary.expenseCents, currency, lang),
                        modifier = Modifier.weight(1f),
                    )
                    StatCell(
                        label = S.t("avg_daily", lang),
                        value = fmtMoney(currentMonthSummary.avgDailyExpenseCents, currency, lang),
                        modifier = Modifier.weight(1f),
                    )
                    StatCell(
                        label = if (lang == "ar") "أيام باقية" else "Days left",
                        value = fmtNumber(daysLeft.toDouble(), lang),
                        modifier = Modifier.weight(1f),
                    )
                }
                val commitments = Reports.commitmentsCents(
                    data, today, currentMonth.atEndOfMonth())
                if (commitments > 0) {
                    Spacer(Modifier.height(Tokens.spaceM))
                    Text(
                        (if (lang == "ar") "التزامات باقية الشهر ده (أقساط وسداد): "
                         else "Commitments left this month (installments & repayments): ") +
                            fmtMoney(commitments, currency, lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val overallBudget = data.budgets.firstOrNull { it.categoryId == null }
                if (overallBudget != null && overallBudget.amountCents > 0) {
                    Spacer(Modifier.height(Tokens.spaceL))
                    BudgetProgress(
                        forecast.toDouble() / overallBudget.amountCents.toDouble(),
                        forecast > overallBudget.amountCents,
                    )
                    Spacer(Modifier.height(Tokens.spaceXs))
                    Text(
                        "${S.t("monthly_budget", lang)}: " +
                            fmtMoney(overallBudget.amountCents, currency, lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (today.dayOfMonth < 5) {
                    Spacer(Modifier.height(Tokens.spaceM))
                    Text(
                        if (lang == "ar")
                            "لسه بدري في الشهر، فالتوقع ده هيتغير مع كل مصروف."
                        else "It is early in the month, so this estimate will move as you spend.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // ------------------------------------------------ insights
        item {
            SectionHeader(S.t("insights", lang))
            AppCard(Modifier.fillMaxWidth()) {
                if (insights.isEmpty()) {
                    Text(
                        S.t("insights_empty", lang),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    insights.forEachIndexed { index, insight ->
                        if (index > 0) {
                            Spacer(Modifier.height(Tokens.spaceM))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(Tokens.spaceM))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    insightIcon(insight.kind),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(Tokens.spaceM))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (lang == "ar") insight.titleAr else insight.titleEn,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (lang == "ar") insight.detailAr else insight.detailEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            insight.amountCents?.let { amount ->
                                Spacer(Modifier.width(Tokens.spaceS))
                                MoneyText(
                                    amount, currency, lang,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = when {
                                        insight.kind == "savings" && amount >= 0 -> incomeColor()
                                        amount < 0 && insight.kind in setOf("category_change", "mom") ->
                                            incomeColor()
                                        amount > 0 && insight.kind in setOf("category_change", "mom") ->
                                            MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    showSign = insight.kind in setOf("category_change", "mom", "savings"),
                                )
                            }
                        }
                    }
                }
            }
        }

        // ------------------------------------------------ export
        item {
            SectionHeader(S.t("export", lang))
            AppCard(Modifier.fillMaxWidth()) {
                ExportButton(
                    icon = Icons.Filled.Description,
                    label = S.t("export_csv", lang),
                    enabled = !exporting,
                    onClick = { runExport("csv") },
                )
                Spacer(Modifier.height(Tokens.spaceM))
                ExportButton(
                    icon = Icons.Filled.PictureAsPdf,
                    label = S.t("export_pdf", lang),
                    enabled = !exporting,
                    onClick = { runExport("pdf") },
                )
                Spacer(Modifier.height(Tokens.spaceM))
                ExportButton(
                    icon = Icons.Filled.Backup,
                    label = S.t("export_backup", lang),
                    enabled = !exporting,
                    onClick = { runExport("backup") },
                )
                if (exporting) {
                    Spacer(Modifier.height(Tokens.spaceM))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(Tokens.spaceS))
                        Text(
                            S.t("export_done", lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- pieces

private fun percentText(fraction: Double, lang: String): String =
    fmtNumber((fraction * 100).roundToLong().toDouble(), lang) +
        if (lang == "ar") "٪" else "%"

@Composable
private fun SummaryAmount(
    label: String,
    cents: Long,
    currency: String,
    lang: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(Tokens.spaceXs))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceXs))
        MoneyText(cents, currency, lang, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier.padding(end = Tokens.spaceS)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = valueColor,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun RankBar(fraction: Float, color: Color) {
    Box(
        Modifier.fillMaxWidth().height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

@Composable
private fun ComparisonRow(
    label: String,
    current: Long,
    previous: Long,
    higherIsGood: Boolean,
    currency: String,
    lang: String,
) {
    val delta = current - previous
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                if (lang == "ar")
                    "قبل كده ${fmtMoney(previous, currency, lang)}"
                else "Previously ${fmtMoney(previous, currency, lang)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoneyText(current, currency, lang)
        Spacer(Modifier.width(Tokens.spaceM))
        if (previous == 0L) {
            Text(
                "—",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(72.dp),
                textAlign = TextAlign.End,
            )
        } else {
            val pct = abs(delta).toDouble() / abs(previous).toDouble() * 100.0
            val good = (delta > 0) == higherIsGood
            val chipColor = when {
                delta == 0L -> MaterialTheme.colorScheme.onSurfaceVariant
                good -> incomeColor()
                else -> MaterialTheme.colorScheme.error
            }
            Row(
                Modifier.width(72.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                if (delta != 0L) {
                    Icon(
                        if (delta > 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = if (delta > 0)
                            if (lang == "ar") "زاد" else "Up"
                        else if (lang == "ar") "قل" else "Down",
                        tint = chipColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    fmtNumber(pct.roundToLong().toDouble(), lang) +
                        if (lang == "ar") "٪" else "%",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Medium,
                    color = chipColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ExportButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(Tokens.radiusM),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Tokens.spaceM))
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
    }
}

private fun insightIcon(kind: String): ImageVector = when (kind) {
    "category_change" -> Icons.Filled.BarChart
    "unusual" -> Icons.Filled.Warning
    "savings" -> Icons.Filled.Savings
    "forecast" -> Icons.Filled.TrendingUp
    "no_spend" -> Icons.Filled.EventAvailable
    "subscription" -> Icons.Filled.Subscriptions
    "mom" -> Icons.Filled.CompareArrows
    else -> Icons.Filled.Insights
}
