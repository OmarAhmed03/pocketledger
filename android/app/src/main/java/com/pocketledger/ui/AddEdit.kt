package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.NaturalLanguageParser
import com.pocketledger.data.Categorizer
import com.pocketledger.data.Recurring
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToLong

private data class Draft(
    val type: String,
    val amountCents: Long,
    val categoryId: String,
    val accountId: String,
    val note: String,
    val dateEpochDay: Long,
    val confidence: Double,
    val source: String,
    val included: Boolean = true,
)

private fun centsToText(cents: Long): String =
    if (cents % 100L == 0L) (cents / 100).toString()
    else String.format(Locale.US, "%.2f", cents / 100.0)

private fun parseAmountCents(text: String): Long? {
    val normalized = Categorizer.normalize(text).replace(" ", "").replace(",", ".")
    val value = normalized.toDoubleOrNull() ?: return null
    if (value <= 0) return null
    return (value * 100).roundToLong()
}

private fun sanitizeAmountInput(raw: String): String {
    val out = StringBuilder()
    var separatorSeen = false
    var decimals = 0
    for (c in raw) {
        when {
            c.isDigit() || c in "٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹" -> {
                if (separatorSeen) {
                    if (decimals >= 2) continue
                    decimals++
                }
                out.append(c)
            }
            (c == '.' || c == ',') && !separatorSeen && out.isNotEmpty() -> {
                separatorSeen = true
                out.append(c)
            }
        }
        if (out.length >= 14) break
    }
    return out.toString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditScreen(
    repo: Repository,
    lang: String,
    existing: Transaction?,
    initialType: String = TxType.EXPENSE,
    onDone: () -> Unit,
    onDelete: ((Transaction) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val haptics = LocalHapticFeedback.current

    val accounts = remember(data) {
        data.accounts.filter { !it.archived }.sortedBy { it.sortOrder }
    }
    val defaultAccountId = accounts.firstOrNull()?.id ?: "acc_cash"
    val defaultToAccountId = accounts.firstOrNull { it.id != (existing?.accountId ?: defaultAccountId) }?.id
        ?: defaultAccountId

    var mode by rememberSaveable { mutableStateOf("manual") }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: initialType) }
    var amountText by rememberSaveable {
        mutableStateOf(existing?.let { centsToText(it.amountCents) } ?: "")
    }
    var categoryId by rememberSaveable {
        mutableStateOf(
            existing?.categoryId ?: when (initialType) {
                TxType.INCOME -> "cat_other_income"
                else -> "cat_other"
            },
        )
    }
    var categoryTouched by rememberSaveable { mutableStateOf(existing != null) }
    var showAllCategories by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf(existing?.accountId ?: defaultAccountId) }
    var toAccountId by rememberSaveable { mutableStateOf(existing?.toAccountId ?: defaultToAccountId) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var merchant by rememberSaveable { mutableStateOf(existing?.merchant ?: "") }
    var dateEpochDay by rememberSaveable {
        mutableStateOf(existing?.dateEpochDay ?: LocalDate.now().toEpochDay())
    }
    var makeRecurring by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable { mutableStateOf(existing?.source ?: "manual") }
    var sentence by rememberSaveable { mutableStateOf("") }
    var errorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }
    var openMenu by remember { mutableStateOf<String?>(null) }

    val amountFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (existing == null) runCatching { amountFocus.requestFocus() }
    }

    val categoriesForType = remember(data, type) {
        data.categories.filter { !it.archived && it.type == type }.sortedBy { it.sortOrder }
    }

    val suggestion = remember(note, merchant, type, data.learned, data.categories) {
        if (type == TxType.TRANSFER) null
        else Categorizer.suggest("$merchant $note", type, data.learned, data.categories)
    }
    // Auto-apply a confident suggestion until the user picks a category themselves.
    LaunchedEffect(suggestion?.categoryId, suggestion?.confidence, type) {
        if (!categoryTouched && suggestion != null && suggestion.confidence >= 0.85) {
            categoryId = suggestion.categoryId
        }
    }

    fun defaultCategoryFor(t: String): String =
        data.categories.firstOrNull { it.type == t && it.id.contains("other") }?.id
            ?: data.categories.firstOrNull { it.type == t }?.id
            ?: "cat_other"

    fun changeType(newType: String) {
        if (newType == type) return
        type = newType
        errorKey = null
        if (newType != TxType.TRANSFER) {
            categoryTouched = false
            showAllCategories = false
            categoryId = defaultCategoryFor(newType)
        }
    }

    fun parseSentence(text: String = sentence) {
        val parsed = NaturalLanguageParser.parse(text, data.learned, data.categories)
        drafts = parsed.map { p ->
            Draft(
                type = p.type,
                amountCents = p.amountCents,
                categoryId = p.categoryId,
                accountId = accountId,
                note = p.note,
                dateEpochDay = runCatching { LocalDate.parse(p.date).toEpochDay() }
                    .getOrElse { LocalDate.now().toEpochDay() },
                confidence = p.confidence,
                source = if (source == "voice") "voice" else p.source,
            )
        }
        errorKey = if (parsed.isEmpty()) "no_results" else null
    }

    fun saveManual() {
        val cents = parseAmountCents(amountText) ?: run {
            errorKey = "enter_amount"
            return
        }
        when {
            type == TxType.TRANSFER && accountId == toAccountId -> {
                errorKey = "same_account"; return
            }
            type != TxType.TRANSFER && data.category(categoryId) == null -> {
                errorKey = "pick_category"; return
            }
        }
        val tx = (existing ?: Transaction(amountCents = cents)).copy(
            type = type,
            amountCents = cents,
            categoryId = if (type == TxType.TRANSFER) existing?.categoryId ?: "cat_other" else categoryId,
            accountId = accountId,
            toAccountId = if (type == TxType.TRANSFER) toAccountId else null,
            note = note.trim(),
            merchant = merchant.trim(),
            dateEpochDay = dateEpochDay,
            source = source,
        )
        if (existing == null) repo.addTransaction(tx) else repo.updateTransaction(tx)
        if (type != TxType.TRANSFER) repo.learn(note, merchant, categoryId)
        if (makeRecurring && existing == null) {
            repo.upsertRecurring(
                Recurring(
                    type = type,
                    amountCents = cents,
                    categoryId = tx.categoryId,
                    accountId = accountId,
                    note = note.trim().ifBlank { merchant.trim() },
                    frequency = "monthly",
                    nextDueEpochDay = LocalDate.ofEpochDay(dateEpochDay).plusMonths(1).toEpochDay(),
                ),
            )
        }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onDone()
    }

    fun confirmDrafts() {
        val included = drafts.filter { it.included }
        if (included.isEmpty()) { errorKey = "no_results"; return }
        repo.addTransactions(
            included.map { d ->
                Transaction(
                    type = d.type,
                    amountCents = d.amountCents,
                    categoryId = d.categoryId,
                    accountId = d.accountId,
                    note = d.note,
                    merchant = d.note,
                    dateEpochDay = d.dateEpochDay,
                    source = d.source,
                )
            },
        )
        included.forEach { repo.learn(it.note, it.note, it.categoryId) }
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        onDone()
    }

    val title = when {
        mode == "nl" -> S.t("type_sentence", lang)
        existing != null -> S.t("edit", lang)
        type == TxType.INCOME -> S.t("add_income", lang)
        type == TxType.TRANSFER -> S.t("add_transfer", lang)
        else -> S.t("add_expense", lang)
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceS, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { (onClose ?: onDone)() }) {
                    Icon(Icons.Filled.Close, contentDescription = S.t("cancel", lang))
                }
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .padding(horizontal = Tokens.spaceL),
            ) {
                if (existing == null) {
                    SegmentedChoice(
                        options = listOf(
                            "manual" to S.t("manual", lang),
                            "nl" to S.t("type_sentence", lang),
                        ),
                        selected = mode,
                        onSelect = { mode = it; errorKey = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VoiceButton(lang) { text ->
                            sentence = text
                            source = "voice"
                            mode = "nl"
                            parseSentence(text)
                        }
                        ReceiptButton(lang) { parsed ->
                            mode = "manual"
                            type = TxType.EXPENSE
                            source = "receipt"
                            parsed.amountCents?.let { amountText = centsToText(it) }
                            if (parsed.merchant.isNotBlank()) merchant = parsed.merchant
                            parsed.dateEpochDay?.let { dateEpochDay = it }
                            errorKey = null
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceL))
                }

                if (mode == "nl" && existing == null) {
                    OutlinedTextField(
                        value = sentence,
                        onValueChange = { sentence = it; errorKey = null },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                        label = { Text(S.t("type_sentence", lang)) },
                        placeholder = { Text(S.t("sentence_hint", lang)) },
                        shape = RoundedCornerShape(Tokens.radiusM),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    Button(
                        onClick = { parseSentence() },
                        enabled = sentence.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(Tokens.radiusM),
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, Modifier.size(20.dp))
                        Spacer(Modifier.width(Tokens.spaceS))
                        Text(S.t("understand", lang))
                    }

                    if (drafts.isNotEmpty()) {
                        SectionHeader(S.t("preview", lang))
                        drafts.forEachIndexed { index, draft ->
                            DraftCard(
                                draft = draft,
                                lang = lang,
                                currency = currency,
                                categories = data.categories.filter {
                                    !it.archived && it.type == draft.type
                                }.sortedBy { it.sortOrder },
                                accounts = accounts,
                                categoryName = data.category(draft.categoryId)?.name(lang)
                                    ?: draft.categoryId,
                                categoryIcon = data.category(draft.categoryId)?.icon ?: "label",
                                accountName = data.account(draft.accountId)?.name ?: draft.accountId,
                                openMenu = openMenu,
                                menuKeyPrefix = "draft-$index",
                                onMenuChange = { openMenu = it },
                                onChange = { updated ->
                                    drafts = drafts.mapIndexed { i, d ->
                                        if (i == index) updated else d
                                    }
                                },
                                onRemove = {
                                    drafts = drafts.filterIndexed { i, _ -> i != index }
                                },
                                onToggleType = {
                                    val newType = if (draft.type == TxType.INCOME) {
                                        TxType.EXPENSE
                                    } else {
                                        TxType.INCOME
                                    }
                                    drafts = drafts.mapIndexed { i, d ->
                                        if (i == index) {
                                            d.copy(
                                                type = newType,
                                                categoryId = defaultCategoryFor(newType),
                                            )
                                        } else d
                                    }
                                },
                            )
                            Spacer(Modifier.height(Tokens.spaceM))
                        }
                    }
                } else {
                    // ---- Manual form ----
                    SegmentedChoice(
                        options = listOf(
                            TxType.EXPENSE to S.t("expense", lang),
                            TxType.INCOME to S.t("income", lang),
                            TxType.TRANSFER to S.t("transfer", lang),
                        ),
                        selected = type,
                        onSelect = { changeType(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Tokens.spaceL))

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = {
                            amountText = sanitizeAmountInput(it)
                            errorKey = null
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(amountFocus),
                        label = { Text(S.t("amount", lang)) },
                        prefix = {
                            Text(
                                currency,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        textStyle = MaterialTheme.typography.displaySmall.copy(
                            textAlign = TextAlign.Center,
                            fontFeatureSettings = "tnum",
                        ),
                        singleLine = true,
                        shape = RoundedCornerShape(Tokens.radiusL),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    Spacer(Modifier.height(Tokens.spaceS))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(
                            Tokens.spaceS, Alignment.CenterHorizontally,
                        ),
                    ) {
                        items(listOf(50L, 100L, 200L, 500L), key = { it }) { preset ->
                            AssistChip(
                                onClick = {
                                    val current = parseAmountCents(amountText) ?: 0L
                                    amountText = centsToText(current + preset * 100)
                                    errorKey = null
                                },
                                label = { Text("+${fmtNumber(preset.toDouble(), lang)}") },
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceL))

                    OutlinedTextField(
                        value = merchant,
                        onValueChange = { merchant = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("${S.t("merchant", lang)} (${S.t("optional", lang)})") },
                        placeholder = { Text(S.t("merchant_hint", lang)) },
                        leadingIcon = { Icon(Icons.Filled.Store, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(Tokens.radiusM),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("${S.t("note", lang)} (${S.t("optional", lang)})") },
                        placeholder = { Text(S.t("note_hint", lang)) },
                        leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(Tokens.radiusM),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                    )
                    Spacer(Modifier.height(Tokens.spaceL))

                    if (type != TxType.TRANSFER) {
                        Text(S.t("category", lang), style = MaterialTheme.typography.titleMedium)
                        if (suggestion != null) {
                            val suggestedCategory = data.category(suggestion.categoryId)
                            if (suggestedCategory != null) {
                                Spacer(Modifier.height(Tokens.spaceS))
                                FilterChip(
                                    selected = categoryId == suggestion.categoryId,
                                    onClick = {
                                        categoryId = suggestion.categoryId
                                        categoryTouched = true
                                    },
                                    label = {
                                        Text(
                                            "${S.t("suggested", lang)}: " +
                                                "${suggestedCategory.name(lang)} · " +
                                                "${fmtNumber((suggestion.confidence * 100).roundToLong().toDouble(), lang)}%",
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            Modifier.size(18.dp),
                                        )
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(Tokens.spaceM))
                        val visibleCategories = when {
                            showAllCategories || categoriesForType.size <= 8 -> categoriesForType
                            categoriesForType.take(8).any { it.id == categoryId } ->
                                categoriesForType.take(8)
                            else -> {
                                val selected = categoriesForType.firstOrNull { it.id == categoryId }
                                if (selected != null) categoriesForType.take(7) + selected
                                else categoriesForType.take(8)
                            }
                        }
                        visibleCategories.chunked(4).forEach { rowCategories ->
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                            ) {
                                rowCategories.forEach { category ->
                                    val isSelected = category.id == categoryId
                                    Column(
                                        modifier = Modifier.weight(1f)
                                            .clip(RoundedCornerShape(Tokens.radiusM))
                                            .background(
                                                if (isSelected) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surface
                                                },
                                            )
                                            .then(
                                                if (isSelected) {
                                                    Modifier.border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.primary,
                                                        RoundedCornerShape(Tokens.radiusM),
                                                    )
                                                } else {
                                                    Modifier.border(
                                                        1.dp,
                                                        MaterialTheme.colorScheme.outlineVariant,
                                                        RoundedCornerShape(Tokens.radiusM),
                                                    )
                                                },
                                            )
                                            .clickable {
                                                categoryId = category.id
                                                categoryTouched = true
                                                errorKey = null
                                            }
                                            .semantics {
                                                contentDescription = category.name(lang)
                                                selected = isSelected
                                            }
                                            .padding(
                                                vertical = Tokens.spaceM,
                                                horizontal = Tokens.spaceXs,
                                            ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        IconAvatar(category.icon, category.colorHex, size = 44)
                                        Spacer(Modifier.height(Tokens.spaceXs))
                                        Text(
                                            category.name(lang),
                                            style = MaterialTheme.typography.labelSmall,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.heightIn(min = 28.dp),
                                        )
                                    }
                                }
                                repeat(4 - rowCategories.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                            Spacer(Modifier.height(Tokens.spaceS))
                        }
                        if (!showAllCategories && categoriesForType.size > 8) {
                            TextButton(onClick = { showAllCategories = true }) {
                                Text(S.t("see_all", lang))
                            }
                        }
                        Spacer(Modifier.height(Tokens.spaceM))
                    }

                    // Accounts
                    if (type == TxType.TRANSFER) {
                        Text(S.t("from_account", lang), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.spaceS))
                        AccountChips(
                            accounts = accounts,
                            selectedId = accountId,
                            onSelect = { picked ->
                                if (picked == toAccountId) toAccountId = accountId
                                accountId = picked
                                errorKey = null
                            },
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            IconButton(
                                onClick = {
                                    val tmp = accountId
                                    accountId = toAccountId
                                    toAccountId = tmp
                                },
                            ) {
                                Icon(
                                    Icons.Filled.SwapHoriz,
                                    contentDescription = S.t("transfer", lang),
                                )
                            }
                        }
                        Text(S.t("to_account", lang), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.spaceS))
                        AccountChips(
                            accounts = accounts,
                            selectedId = toAccountId,
                            onSelect = { picked ->
                                if (picked == accountId) accountId = toAccountId
                                toAccountId = picked
                                errorKey = null
                            },
                        )
                    } else {
                        Text(S.t("account", lang), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.spaceS))
                        AccountChips(
                            accounts = accounts,
                            selectedId = accountId,
                            onSelect = { accountId = it },
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceL))

                    // Date
                    Text(S.t("date", lang), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Tokens.spaceS))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(Tokens.radiusM),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                Icons.Filled.CalendarMonth,
                                contentDescription = null,
                                Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(dateLabel(LocalDate.ofEpochDay(dateEpochDay), lang))
                        }
                        FilterChip(
                            selected = dateEpochDay == LocalDate.now().toEpochDay(),
                            onClick = { dateEpochDay = LocalDate.now().toEpochDay() },
                            label = { Text(S.t("today", lang)) },
                        )
                        FilterChip(
                            selected = dateEpochDay == LocalDate.now().minusDays(1).toEpochDay(),
                            onClick = {
                                dateEpochDay = LocalDate.now().minusDays(1).toEpochDay()
                            },
                            label = { Text(S.t("yesterday", lang)) },
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceL))

                    if (existing == null) {
                        Surface(
                            shape = RoundedCornerShape(Tokens.radiusM),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(
                                    horizontal = Tokens.spaceL, vertical = Tokens.spaceM,
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Filled.Repeat,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.width(Tokens.spaceM))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        S.t("make_recurring", lang),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        "${S.t("every", lang)} ${S.t("monthly", lang)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = makeRecurring,
                                    onCheckedChange = { makeRecurring = it },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceXl))
                }
            }

            // Bottom action bar
            Surface(color = MaterialTheme.colorScheme.surface) {
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                        .padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM),
                ) {
                    if (errorKey != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(
                                S.t(errorKey!!, lang),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(Tokens.spaceM))
                    }
                    if (mode == "nl" && existing == null) {
                        val includedCount = drafts.count { it.included }
                        Button(
                            onClick = { confirmDrafts() },
                            enabled = includedCount > 0,
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            shape = RoundedCornerShape(Tokens.radiusM),
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(
                                if (includedCount > 0) {
                                    "${S.t("confirm", lang)} (${fmtNumber(includedCount.toDouble(), lang)})"
                                } else {
                                    S.t("confirm", lang)
                                },
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                            if (existing != null) {
                                OutlinedButton(
                                    onClick = {
                                        if (onDelete != null) {
                                            onDelete(existing)
                                        } else {
                                            repo.deleteTransaction(existing.id)
                                            onDone()
                                        }
                                    },
                                    modifier = Modifier.height(56.dp),
                                    shape = RoundedCornerShape(Tokens.radiusM),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    Text(
                                        S.t("delete", lang),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Button(
                                onClick = { saveManual() },
                                modifier = Modifier.weight(1f).height(56.dp),
                                shape = RoundedCornerShape(Tokens.radiusM),
                            ) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(Tokens.spaceS))
                                Text(S.t("save", lang))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(dateEpochDay)
                .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            dateEpochDay = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                        }
                        showDatePicker = false
                    },
                ) { Text(S.t("done", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(S.t("cancel", lang))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun AccountChips(
    accounts: List<com.pocketledger.data.Account>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        items(accounts, key = { it.id }) { account ->
            FilterChip(
                selected = account.id == selectedId,
                onClick = { onSelect(account.id) },
                label = { Text(account.name, maxLines = 1) },
                leadingIcon = {
                    Icon(iconFor(account.icon), contentDescription = null, Modifier.size(18.dp))
                },
            )
        }
    }
}

@Composable
private fun DraftCard(
    draft: Draft,
    lang: String,
    currency: String,
    categories: List<com.pocketledger.data.Category>,
    accounts: List<com.pocketledger.data.Account>,
    categoryName: String,
    categoryIcon: String,
    accountName: String,
    openMenu: String?,
    menuKeyPrefix: String,
    onMenuChange: (String?) -> Unit,
    onChange: (Draft) -> Unit,
    onRemove: () -> Unit,
    onToggleType: () -> Unit,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = draft.included,
                onCheckedChange = { onChange(draft.copy(included = it)) },
            )
            Column(Modifier.weight(1f)) {
                MoneyText(
                    if (draft.type == TxType.INCOME) draft.amountCents else -draft.amountCents,
                    currency, lang,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (draft.type == TxType.INCOME) incomeColor()
                    else MaterialTheme.colorScheme.onSurface,
                    showSign = draft.type == TxType.INCOME,
                )
                Text(
                    draft.note.ifBlank { categoryName },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${dateLabel(LocalDate.ofEpochDay(draft.dateEpochDay), lang)} · " +
                        "${fmtNumber((draft.confidence * 100).roundToLong().toDouble(), lang)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = S.t("delete", lang),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Tokens.spaceS))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(Tokens.spaceS))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            item(key = "type") {
                FilterChip(
                    selected = draft.type == TxType.INCOME,
                    onClick = onToggleType,
                    label = {
                        Text(
                            if (draft.type == TxType.INCOME) S.t("income", lang)
                            else S.t("expense", lang),
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, Modifier.size(18.dp))
                    },
                )
            }
            item(key = "category") {
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { onMenuChange("$menuKeyPrefix-cat") },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(categoryName, maxLines = 1)
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = S.t("category", lang),
                                    Modifier.size(18.dp),
                                )
                            }
                        },
                        leadingIcon = {
                            Icon(iconFor(categoryIcon), contentDescription = null, Modifier.size(18.dp))
                        },
                    )
                    DropdownMenu(
                        expanded = openMenu == "$menuKeyPrefix-cat",
                        onDismissRequest = { onMenuChange(null) },
                    ) {
                        categories.forEach { category ->
                            DropdownMenuItem(
                                text = { Text(category.name(lang)) },
                                onClick = {
                                    onChange(draft.copy(categoryId = category.id))
                                    onMenuChange(null)
                                },
                                leadingIcon = {
                                    Icon(iconFor(category.icon), contentDescription = null)
                                },
                                trailingIcon = if (draft.categoryId == category.id) {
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
                        selected = false,
                        onClick = { onMenuChange("$menuKeyPrefix-acc") },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(accountName, maxLines = 1)
                                Icon(
                                    Icons.Filled.ArrowDropDown,
                                    contentDescription = S.t("account", lang),
                                    Modifier.size(18.dp),
                                )
                            }
                        },
                    )
                    DropdownMenu(
                        expanded = openMenu == "$menuKeyPrefix-acc",
                        onDismissRequest = { onMenuChange(null) },
                    ) {
                        accounts.forEach { account ->
                            DropdownMenuItem(
                                text = { Text(account.name) },
                                onClick = {
                                    onChange(draft.copy(accountId = account.id))
                                    onMenuChange(null)
                                },
                                leadingIcon = {
                                    Icon(iconFor(account.icon), contentDescription = null)
                                },
                                trailingIcon = if (draft.accountId == account.id) {
                                    { Icon(Icons.Filled.Check, contentDescription = null) }
                                } else null,
                            )
                        }
                    }
                }
            }
        }
    }
}
