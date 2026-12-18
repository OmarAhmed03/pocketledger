package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.AppData
import com.pocketledger.data.InstallmentMath
import com.pocketledger.data.LoanMath
import com.pocketledger.data.Period
import com.pocketledger.data.Reminders
import com.pocketledger.data.Reports
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import com.pocketledger.data.Usual
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    repo: Repository,
    lang: String,
    onAdd: () -> Unit,
    onEditTx: (Transaction) -> Unit,
    onSeeAll: () -> Unit,
    onOpenReports: () -> Unit,
    onAddType: (String) -> Unit = { onAdd() },
    // A sentence typed or spoken on Home; source is "nl" or "voice".
    onSentence: (String, String) -> Unit = { _, _ -> onAdd() },
    // Tap on one of the user's usuals (add it) and long-press (edit first).
    onUsual: (Usual) -> Unit = {},
    onUsualEdit: (Usual) -> Unit = {},
) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency

    val totalBalance = remember(data) { Reports.totalBalance(data) }
    val monthSummary = remember(data) { Reports.summary(data.transactions, Period.month()) }
    val spentToday = remember(data) { Usage.spentOn(data) }
    val accounts = remember(data) {
        data.accounts.filter { !it.archived }.sortedBy { it.sortOrder }
            .map { it to Reports.accountBalance(data, it.id) }
    }
    val overallBudget = remember(data) {
        Reports.budgetStatuses(data).firstOrNull { it.budget.categoryId == null }
    }
    val usuals = remember(data) { Usage.usuals(data, limit = 6) }
    val monthPoints = remember(data) { Reports.monthlySeries(data.transactions, 6) }
    val topInsight = remember(data) { Reports.insights(data).firstOrNull() }
    val recent = remember(data) {
        data.liveTx()
            .sortedWith(compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt })
            .take(6)
    }
    val recentByDay = remember(recent) { recent.groupBy { it.dateEpochDay } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = Tokens.spaceL, vertical = Tokens.spaceL),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(lang), style = MaterialTheme.typography.titleLarge)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            S.t("this_month", lang),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f),
                            modifier = Modifier.weight(1f),
                        )
                        // What today has cost so far: the number people check most.
                        Text(
                            "${S.t("spent_today", lang)} · ${fmtMoney(spentToday, currency, lang)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                        )
                    }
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

        item(key = "quick_entry") {
            Spacer(Modifier.height(Tokens.spaceL))
            QuickEntryCard(lang = lang, onSentence = onSentence, onAddType = onAddType)
        }

        if (usuals.isNotEmpty()) {
            item(key = "usuals") {
                SectionHeader(S.t("usuals", lang))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                    verticalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                ) {
                    usuals.forEach { u ->
                        UsualChip(
                            usual = u, data = data, currency = currency, lang = lang,
                            onClick = { onUsual(u) }, onLongClick = { onUsualEdit(u) },
                        )
                    }
                }
                Spacer(Modifier.height(Tokens.spaceS))
                Text(
                    S.t("usuals_hint", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    if (!status.over) {
                        // Turn "what's left" into something usable today.
                        val perDay = Usage.dailyAllowanceCents(status.budget.amountCents, status.spentCents)
                        Spacer(Modifier.height(Tokens.spaceXs))
                        Text(
                            "≈ ${fmtMoney(perDay, currency, lang)} ${S.t("safe_per_day", lang)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (spentToday > perDay) warningColor()
                            else MaterialTheme.colorScheme.onSurface,
                        )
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

        item(key = "bottom_space") { Spacer(Modifier.height(Tokens.spaceXl)) }
    }
}

private fun greeting(lang: String): String = when (LocalTime.now().hour) {
    in 5..11 -> S.t("good_morning", lang)
    in 12..16 -> S.t("good_afternoon", lang)
    else -> S.t("good_evening", lang)
}

/**
 * The fastest way in: type (or say) it like you'd tell a friend, and it opens
 * already understood for a quick check. Income and transfers are one tap away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickEntryCard(
    lang: String,
    onSentence: (String, String) -> Unit,
    onAddType: (String) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    fun submit() {
        val sentence = text.trim()
        if (sentence.isNotEmpty()) {
            onSentence(sentence, "nl")
            text = ""
        }
    }
    AppCard(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(S.t("quick_entry_label", lang)) },
            placeholder = { Text(S.t("quick_entry_hint", lang)) },
            leadingIcon = {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary)
            },
            trailingIcon = {
                IconButton(onClick = { submit() }, enabled = text.isNotBlank()) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = S.t("understand", lang))
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(Tokens.radiusM),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { submit() }),
        )
        Spacer(Modifier.height(Tokens.spaceM))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceS),
        ) {
            VoiceButton(lang) { spoken -> onSentence(spoken, "voice") }
            FilledTonalButton(
                onClick = { onAddType(TxType.INCOME) },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = Tokens.spaceL),
            ) {
                Icon(Icons.Filled.AddCircle, contentDescription = null, tint = incomeColor(),
                    modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(S.t("income", lang), maxLines = 1)
            }
            FilledTonalButton(
                onClick = { onAddType(TxType.TRANSFER) },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = Tokens.spaceL),
            ) {
                Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(S.t("transfer", lang), maxLines = 1)
            }
        }
    }
}

/** One of the user's usuals: tap adds it right away, long-press opens it to edit first. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UsualChip(
    usual: Usual,
    data: AppData,
    currency: String,
    lang: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val category = data.category(usual.categoryId)
    val shape = RoundedCornerShape(Tokens.radiusS)
    val amountText = if (usual.fixedAmount) {
        fmtMoney(if (usual.type == TxType.INCOME) usual.amountCents else -usual.amountCents,
            currency, lang, showSign = usual.type == TxType.INCOME)
    } else {
        category?.name(lang) ?: ""
    }
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .clip(shape)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = S.t("add", lang),
                onLongClickLabel = S.t("edit", lang),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick,
            )
            .semantics { contentDescription = "${usual.label} $amountText" },
    ) {
        Row(
            Modifier.padding(start = Tokens.spaceS, end = Tokens.spaceM, top = Tokens.spaceS, bottom = Tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconAvatar(category?.icon ?: "label", category?.colorHex ?: "#5A6C7D", size = 32)
            Spacer(Modifier.width(Tokens.spaceS))
            Column(Modifier.widthIn(max = 148.dp)) {
                Text(
                    usual.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    amountText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (usual.type == TxType.INCOME) incomeColor()
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
