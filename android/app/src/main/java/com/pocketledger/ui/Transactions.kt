package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Categorizer
import com.pocketledger.data.Period
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TransactionsScreen(
    repo: Repository,
    lang: String,
    onEditTx: (Transaction) -> Unit,
    onAdd: () -> Unit,
    onImportSms: (() -> Unit)? = null,
    onDeleted: ((Transaction) -> Unit)? = null,
) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency

    var query by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableStateOf("all") }
    var accountFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var periodFilter by rememberSaveable { mutableStateOf("all") }

    var accountMenu by remember { mutableStateOf(false) }
    var categoryMenu by remember { mutableStateOf(false) }
    var periodMenu by remember { mutableStateOf(false) }

    val localSnackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun handleDelete(tx: Transaction) {
        if (onDeleted != null) {
            onDeleted(tx)
        } else {
            repo.deleteTransaction(tx.id)
            scope.launch {
                localSnackbar.currentSnackbarData?.dismiss()
                val result = localSnackbar.showSnackbar(
                    message = S.t("deleted_tx", lang),
                    actionLabel = S.t("undo", lang),
                    withDismissAction = true,
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) repo.restoreTransaction(tx.id)
            }
        }
    }

    val accounts = remember(data) {
        data.accounts.filter { !it.archived }.sortedBy { it.sortOrder }
    }
    val categories = remember(data) {
        data.categories.filter { !it.archived }
            .sortedWith(compareBy({ it.type }, { it.sortOrder }))
    }
    val live = remember(data) { data.liveTx() }

    val filtered = remember(data, query, typeFilter, accountFilter, categoryFilter, periodFilter) {
        val period = when (periodFilter) {
            "month" -> Period.month()
            "last_month" -> Period.month(YearMonth.now().minusMonths(1))
            "week" -> Period.week()
            "year" -> Period.year()
            else -> null
        }
        // Normalized so "قهوه" finds "قهوة", Arabic digits find Latin ones, etc.
        val q = Categorizer.normalize(query)
        fun matches(text: String?) = text != null && Categorizer.normalize(text).contains(q)
        live.filter { tx ->
            (typeFilter == "all" || tx.type == typeFilter) &&
                (accountFilter == null || tx.accountId == accountFilter || tx.toAccountId == accountFilter) &&
                (categoryFilter == null || tx.categoryId == categoryFilter) &&
                (period == null || period.contains(tx.date)) &&
                (q.isEmpty() ||
                    matches(tx.note) ||
                    matches(tx.merchant) ||
                    matches(data.category(tx.categoryId)?.nameEn) ||
                    matches(data.category(tx.categoryId)?.nameAr) ||
                    matches(data.account(tx.accountId)?.name) ||
                    fmtMoney(tx.amountCents, currency, lang).lowercase().contains(q) ||
                    (tx.amountCents / 100).toString().contains(q))
        }.sortedWith(
            compareByDescending<Transaction> { it.dateEpochDay }.thenByDescending { it.createdAt },
        )
    }
    val grouped = remember(filtered) { filtered.groupBy { it.dateEpochDay } }
    val filteredOut = remember(filtered) { filtered.filter { it.type == TxType.EXPENSE }.sumOf { it.reportCents } }
    val filteredIn = remember(filtered) { filtered.filter { it.type == TxType.INCOME }.sumOf { it.reportCents } }
    val filtersActive = query.isNotBlank() || typeFilter != "all" || accountFilter != null ||
        categoryFilter != null || periodFilter != "all"

    fun clearFilters() {
        query = ""
        typeFilter = "all"
        accountFilter = null
        categoryFilter = null
        periodFilter = "all"
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    S.t("transactions", lang),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                if (onImportSms != null) {
                    IconButton(onClick = onImportSms) {
                        Icon(
                            Icons.Filled.Sms,
                            contentDescription = S.t("sms_import", lang),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL),
                placeholder = { Text(S.t("search", lang)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = S.t("clear_filters", lang))
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(Tokens.radiusM),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )

            Spacer(Modifier.height(Tokens.spaceM))

            LazyRow(
                contentPadding = PaddingValues(horizontal = Tokens.spaceL),
                horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            ) {
                val typeOptions = listOf(
                    "all" to S.t("all", lang),
                    TxType.EXPENSE to S.t("expense", lang),
                    TxType.INCOME to S.t("income", lang),
                    TxType.TRANSFER to S.t("transfer", lang),
                )
                items(typeOptions, key = { it.first }) { (value, label) ->
                    FilterChip(
                        selected = typeFilter == value,
                        onClick = { typeFilter = value },
                        label = { Text(label) },
                        leadingIcon = if (typeFilter == value) {
                            { Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp)) }
                        } else null,
                    )
                }
                item(key = "period") {
                    Box {
                        val periodLabel = when (periodFilter) {
                            "month" -> S.t("this_month", lang)
                            "last_month" -> S.t("last_month", lang)
                            "week" -> S.t("week", lang)
                            "year" -> S.t("year", lang)
                            else -> S.t("all", lang)
                        }
                        FilterChip(
                            selected = periodFilter != "all",
                            onClick = { periodMenu = true },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(periodLabel)
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = null,
                                        Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                        DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                            listOf(
                                "all" to S.t("all", lang),
                                "week" to S.t("week", lang),
                                "month" to S.t("this_month", lang),
                                "last_month" to S.t("last_month", lang),
                                "year" to S.t("year", lang),
                            ).forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = { periodFilter = value; periodMenu = false },
                                    trailingIcon = if (periodFilter == value) {
                                        { Icon(Icons.Filled.Check, contentDescription = null) }
                                    } else null,
                                )
                            }
                        }
                    }
                }
                item(key = "account") {
                    Box {
                        FilterChip(
                            selected = accountFilter != null,
                            onClick = { accountMenu = true },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        data.account(accountFilter)?.name ?: S.t("accounts", lang),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = null,
                                        Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                        DropdownMenu(expanded = accountMenu, onDismissRequest = { accountMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(S.t("all", lang)) },
                                onClick = { accountFilter = null; accountMenu = false },
                                trailingIcon = if (accountFilter == null) {
                                    { Icon(Icons.Filled.Check, contentDescription = null) }
                                } else null,
                            )
                            accounts.forEach { account ->
                                DropdownMenuItem(
                                    text = { Text(account.name) },
                                    onClick = { accountFilter = account.id; accountMenu = false },
                                    leadingIcon = {
                                        Icon(iconFor(account.icon), contentDescription = null)
                                    },
                                    trailingIcon = if (accountFilter == account.id) {
                                        { Icon(Icons.Filled.Check, contentDescription = null) }
                                    } else null,
                                )
                            }
                        }
                    }
                }
                item(key = "category") {
                    Box {
                        FilterChip(
                            selected = categoryFilter != null,
                            onClick = { categoryMenu = true },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        data.category(categoryFilter)?.name(lang)
                                            ?: S.t("categories", lang),
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        Icons.Filled.ArrowDropDown,
                                        contentDescription = null,
                                        Modifier.size(18.dp),
                                    )
                                }
                            },
                        )
                        DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(S.t("all", lang)) },
                                onClick = { categoryFilter = null; categoryMenu = false },
                                trailingIcon = if (categoryFilter == null) {
                                    { Icon(Icons.Filled.Check, contentDescription = null) }
                                } else null,
                            )
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category.name(lang)) },
                                    onClick = { categoryFilter = category.id; categoryMenu = false },
                                    leadingIcon = {
                                        Icon(iconFor(category.icon), contentDescription = null)
                                    },
                                    trailingIcon = if (categoryFilter == category.id) {
                                        { Icon(Icons.Filled.Check, contentDescription = null) }
                                    } else null,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${fmtNumber(filtered.size.toDouble(), lang)} ${S.t("transactions_count", lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Totals for exactly what is shown: "how much on taxis last month?"
                    if (filtered.isNotEmpty() && (filteredOut > 0 || filteredIn > 0)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (filteredOut > 0) {
                                MoneyText(
                                    -filteredOut, currency, lang,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            if (filteredOut > 0 && filteredIn > 0) {
                                Spacer(Modifier.size(Tokens.spaceM))
                            }
                            if (filteredIn > 0) {
                                MoneyText(
                                    filteredIn, currency, lang,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = incomeColor(), showSign = true,
                                )
                            }
                        }
                    }
                }
                if (filtersActive) {
                    TextButton(onClick = { clearFilters() }) {
                        Text(S.t("clear_filters", lang))
                    }
                }
            }

            when {
                live.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Filled.ReceiptLong,
                            title = S.t("no_transactions", lang),
                            subtitle = S.t("no_transactions_sub", lang),
                            actionLabel = S.t("add_expense", lang),
                            onAction = onAdd,
                        )
                    }
                }
                filtered.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            icon = Icons.Filled.Search,
                            title = S.t("no_results", lang),
                            subtitle = S.t("no_results_sub", lang),
                            actionLabel = S.t("clear_filters", lang),
                            onAction = { clearFilters() },
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = Tokens.spaceL, end = Tokens.spaceL,
                            top = Tokens.spaceXs, bottom = Tokens.spaceXl,
                        ),
                        verticalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                    ) {
                        grouped.forEach { (epochDay, txs) ->
                            stickyHeader(key = "day-$epochDay") {
                                val dayNet = txs.sumOf { tx ->
                                    when (tx.type) {
                                        TxType.INCOME -> tx.amountCents
                                        TxType.EXPENSE -> -tx.amountCents
                                        else -> 0L
                                    }
                                }
                                Surface(color = MaterialTheme.colorScheme.background) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(
                                            top = Tokens.spaceM, bottom = Tokens.spaceS,
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            dateLabel(LocalDate.ofEpochDay(epochDay), lang),
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f),
                                        )
                                        MoneyText(
                                            dayNet, currency, lang,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (dayNet > 0) incomeColor()
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            showSign = true,
                                        )
                                    }
                                }
                            }
                            items(txs, key = { it.id }) { tx ->
                                val dismissState = rememberSwipeToDismissBoxState(
                                    confirmValueChange = { value ->
                                        if (value != SwipeToDismissBoxValue.Settled) {
                                            handleDelete(tx)
                                            true
                                        } else {
                                            false
                                        }
                                    },
                                )
                                SwipeToDismissBox(
                                    state = dismissState,
                                    backgroundContent = {
                                        val align = if (
                                            dismissState.dismissDirection ==
                                            SwipeToDismissBoxValue.StartToEnd
                                        ) Alignment.CenterStart else Alignment.CenterEnd
                                        Box(
                                            Modifier.fillMaxSize()
                                                .clip(RoundedCornerShape(Tokens.radiusM))
                                                .background(MaterialTheme.colorScheme.errorContainer)
                                                .padding(horizontal = Tokens.spaceL),
                                            contentAlignment = align,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = S.t("delete", lang),
                                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                                )
                                                Spacer(Modifier.size(Tokens.spaceS))
                                                Text(
                                                    S.t("delete", lang),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                                )
                                            }
                                        }
                                    },
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(Tokens.radiusM),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp, MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        TxRow(tx, data, lang, onClick = { onEditTx(tx) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (onDeleted == null) {
            SnackbarHost(
                hostState = localSnackbar,
                modifier = Modifier.align(Alignment.BottomCenter).padding(Tokens.spaceL),
            )
        }
    }
}
