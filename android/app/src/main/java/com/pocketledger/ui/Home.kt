package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.InstallmentMath
import com.pocketledger.data.LoanMath
import com.pocketledger.data.Period
import com.pocketledger.data.Reminders
import com.pocketledger.data.Reports
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import java.time.LocalDate
import kotlin.math.roundToLong

@Composable
fun HomeScreen(
    repo: Repository,
    lang: String,
    onAdd: () -> Unit,
    onEditTx: (Transaction) -> Unit,
    onSeeAll: () -> Unit,
    onOpenReports: () -> Unit,
    onAddType: (String) -> Unit = { onAdd() },
) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency

    val totalBalance = remember(data) { Reports.totalBalance(data) }
    val monthSummary = remember(data) { Reports.summary(data.transactions, Period.month()) }
    val accounts = remember(data) {
        data.accounts.filter { !it.archived }.sortedBy { it.sortOrder }
            .map { it to Reports.accountBalance(data, it.id) }
    }
    val overallBudget = remember(data) {
        Reports.budgetStatuses(data).firstOrNull { it.budget.categoryId == null }
    }
    val monthPoints = remember(data) { Reports.monthlySeries(data.transactions, 6) }
    val topInsight = remember(data) { Reports.insights(data).firstOrNull() }
    val recent = remember(data) {
        data.liveTx()
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt })
            .take(8)
    }
    val recentByDay = remember(recent) { recent.groupBy { it.dateEpochDay } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Tokens.spaceL, vertical = Tokens.spaceL),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(S.t("app_name", lang), style = MaterialTheme.typography.titleLarge)
                    Text(
                        dateLabel(LocalDate.now(), lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onOpenReports) {
                    Icon(
                        Icons.Filled.Insights,
                        contentDescription = S.t("reports", lang),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(Tokens.spaceL))
        }

        item(key = "hero") {
            Surface(
                shape = RoundedCornerShape(Tokens.radiusL),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Tokens.spaceXl)) {
                    Text(
                        S.t("total_balance", lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                    )
                    Spacer(Modifier.height(Tokens.spaceXs))
                    MoneyText(
                        totalBalance, currency, lang,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.height(Tokens.spaceL))
                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f))
                    Spacer(Modifier.height(Tokens.spaceM))
                    Text(
                        S.t("this_month", lang),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                    )
                    Spacer(Modifier.height(Tokens.spaceS))
                    Row(Modifier.fillMaxWidth()) {
                        MonthFigure(
                            label = S.t("income", lang),
                            cents = monthSummary.incomeCents,
                            currency = currency, lang = lang,
                            modifier = Modifier.weight(1f),
                        )
                        MonthFigure(
                            label = S.t("expenses", lang),
                            cents = monthSummary.expenseCents,
                            currency = currency, lang = lang,
                            modifier = Modifier.weight(1f),
                        )
                        MonthFigure(
                            label = S.t("net", lang),
                            cents = monthSummary.netCents,
                            currency = currency, lang = lang,
                            showSign = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (accounts.isNotEmpty()) {
            item(key = "accounts") {
                SectionHeader(S.t("accounts", lang))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                    items(accounts, key = { it.first.id }) { (account, balance) ->
                        Surface(
                            shape = RoundedCornerShape(Tokens.radiusL),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .width(152.dp)
                                .semantics {
                                    contentDescription =
                                        "${account.name} ${fmtMoney(balance, currency, lang)}"
                                },
                        ) {
                            Column(Modifier.padding(Tokens.spaceM)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconAvatar(account.icon, account.colorHex, size = 36)
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    Text(
                                        account.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.height(Tokens.spaceM))
                                MoneyText(
                                    balance, currency, lang,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                }
            }
        }


        if (data.loans.isNotEmpty() || data.installmentPlans.isNotEmpty()) {
            item(key = "commitments") {
                val owedToMe = LoanMath.owedToMeCents(data.loans, data.repayments)
                val iOwe = LoanMath.iOweCents(data.loans, data.repayments)
                val monthStart = LocalDate.now().withDayOfMonth(1)
                val dueMonth = InstallmentMath.dueBetweenCents(
                    data.installmentPlans, monthStart, monthStart.plusMonths(1).minusDays(1))
                val due = Reminders.summarize(data)
                SectionHeader(if (lang == "ar") "سلف وأقساط" else "Loans & installments")
                AppCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        listOf(
                            S.t("owed_to_me", lang) to owedToMe,
                            S.t("i_owe", lang) to iOwe,
                            (if (lang == "ar") "أقساط الشهر" else "Installments due") to dueMonth,
                        ).forEach { (label, cents) ->
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                MoneyText(cents, currency, lang,
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (due.overdueCount > 0) {
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            if (lang == "ar") "⚠ ${due.overdueCount} سداد متأخر"
                            else "⚠ ${due.overdueCount} overdue payment(s)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error)
                    } else if (due.dueSoonCount > 0) {
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            if (lang == "ar") "${due.dueSoonCount} سداد قرب معاده الأسبوع ده"
                            else "${due.dueSoonCount} payment(s) due within a week",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item(key = "quick_add") {
            SectionHeader(S.t("quick_add", lang))
            Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                QuickAddButton(
                    icon = Icons.Filled.RemoveCircle,
                    label = S.t("expense", lang),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                ) { onAddType(TxType.EXPENSE) }
                QuickAddButton(
                    icon = Icons.Filled.AddCircle,
                    label = S.t("income", lang),
                    tint = incomeColor(),
                    modifier = Modifier.weight(1f),
                ) { onAddType(TxType.INCOME) }
                QuickAddButton(
                    icon = Icons.Filled.SwapHoriz,
                    label = S.t("transfer", lang),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f),
                ) { onAddType(TxType.TRANSFER) }
            }
        }

        if (overallBudget != null) {
            item(key = "budget") {
                SectionHeader(S.t("monthly_budget", lang))
                AppCard(Modifier.fillMaxWidth()) {
                    val status = overallBudget
                    val remaining = status.budget.amountCents - status.spentCents
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${fmtMoney(status.spentCents, currency, lang)} ${S.t("spent", lang)}",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                "${S.t("of_budget", lang)} ${fmtMoney(status.budget.amountCents, currency, lang)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "${fmtNumber((status.fraction * 100).roundToLong().toDouble(), lang)}%",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (status.over) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceM))
                    BudgetProgress(status.fraction, status.over)
                    Spacer(Modifier.height(Tokens.spaceS))
                    Text(
                        if (status.over) {
                            "${S.t("over_budget", lang)} · ${fmtMoney(-remaining, currency, lang)}"
                        } else {
                            "${fmtMoney(remaining, currency, lang)} ${S.t("left", lang)}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.over) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "chart") {
            SectionHeader(
                S.t("last_6_months", lang),
                actionLabel = S.t("reports", lang),
                onAction = onOpenReports,
            )
            AppCard(Modifier.fillMaxWidth()) {
                MonthBars(
                    points = monthPoints,
                    lang = lang,
                    currency = currency,
                    modifier = Modifier.fillMaxWidth().height(168.dp),
                )
            }
        }

        if (topInsight != null) {
            item(key = "insight") {
                SectionHeader(S.t("insights", lang))
                AppCard(Modifier.fillMaxWidth(), onClick = onOpenReports) {
                    Row(verticalAlignment = Alignment.Top) {
                        IconAvatar("star", "#8A6D1F", size = 44)
                        Spacer(Modifier.width(Tokens.spaceM))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (lang == "ar") topInsight.titleAr else topInsight.titleEn,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Spacer(Modifier.height(Tokens.spaceXs))
                            Text(
                                if (lang == "ar") topInsight.detailAr else topInsight.detailEn,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            topInsight.amountCents?.let { amount ->
                                Spacer(Modifier.height(Tokens.spaceS))
                                MoneyText(
                                    amount, currency, lang,
                                    style = MaterialTheme.typography.titleMedium,
                                    showSign = true,
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "recent") {
            SectionHeader(
                S.t("recent", lang),
                actionLabel = if (recent.isNotEmpty()) S.t("see_all", lang) else null,
                onAction = if (recent.isNotEmpty()) onSeeAll else null,
            )
            if (recent.isEmpty()) {
                AppCard(Modifier.fillMaxWidth()) {
                    EmptyState(
                        icon = Icons.Filled.ReceiptLong,
                        title = S.t("no_transactions", lang),
                        subtitle = S.t("no_transactions_sub", lang),
                        actionLabel = S.t("add_expense", lang),
                        onAction = onAdd,
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(Tokens.radiusL),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(vertical = Tokens.spaceS)) {
                        recentByDay.entries.forEachIndexed { groupIndex, (epochDay, txs) ->
                            Text(
                                dateLabel(LocalDate.ofEpochDay(epochDay), lang),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    start = Tokens.spaceL, end = Tokens.spaceL,
                                    top = if (groupIndex == 0) Tokens.spaceS else Tokens.spaceM,
                                    bottom = Tokens.spaceXs,
                                ),
                            )
                            txs.forEachIndexed { index, tx ->
                                TxRow(tx, data, lang, onClick = { onEditTx(tx) })
                                if (index < txs.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp, end = Tokens.spaceL),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(Tokens.spaceXl))
        }
    }
}

@Composable
private fun MonthFigure(
    label: String,
    cents: Long,
    currency: String,
    lang: String,
    modifier: Modifier = Modifier,
    showSign: Boolean = false,
) {
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Column(modifier) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = onPrimary.copy(alpha = 0.78f),
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            fmtMoney(cents, currency, lang, showSign = showSign, compact = true),
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = onPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickAddButton(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(Tokens.radiusL),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(76.dp),
    ) {
        Column(
            Modifier.fillMaxSize().padding(Tokens.spaceS),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(Tokens.spaceXs))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
