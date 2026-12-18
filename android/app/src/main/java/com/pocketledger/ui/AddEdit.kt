package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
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
import com.pocketledger.data.AiAction
import com.pocketledger.data.AiContext
import com.pocketledger.data.AiKeys
import com.pocketledger.data.AiKind
import com.pocketledger.data.AiParseResult
import com.pocketledger.data.AiProvider
import com.pocketledger.data.Categorizer
import com.pocketledger.data.CloudAi
import com.pocketledger.data.InstallmentMath
import com.pocketledger.data.InstallmentPlan
import com.pocketledger.data.Loan
import com.pocketledger.data.LoanDirection
import com.pocketledger.data.LoanMath
import com.pocketledger.data.Person
import com.pocketledger.data.Repayment
import com.pocketledger.data.Recurring
import com.pocketledger.data.Repository
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import com.pocketledger.data.Usual
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.launch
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
    val action: AiAction? = null,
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
    // "manual" or "nl"; null opens the mode this user reaches for most.
    initialMode: String? = null,
    // A sentence typed or spoken elsewhere (Home): opens in sentence mode, already parsed.
    initialSentence: String? = null,
    initialSentenceSource: String? = null,
    // One of the user's usuals / past places to start from.
    prefill: Usual? = null,
    // "Repeat today" on an existing transaction.
    onRepeat: ((Transaction) -> Unit)? = null,
) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val haptics = LocalHapticFeedback.current

    val accounts = remember(data) {
        data.accounts.filter { !it.archived }.sortedBy { it.sortOrder }
    }
    val defaultAccountId = accounts.firstOrNull()?.id ?: "acc_cash"
    // Start from the account this user actually uses for this kind of entry.
    val initialAccountId = remember {
        existing?.accountId
            ?: prefill?.accountId?.takeIf { id -> accounts.any { it.id == id } }
            ?: Usage.preferredAccountId(data, initialType)
            ?: defaultAccountId
    }

    var mode by rememberSaveable {
        mutableStateOf(
            when {
                existing != null || prefill != null -> Usage.MODE_MANUAL
                initialSentence != null -> Usage.MODE_SENTENCE
                initialMode != null -> initialMode
                else -> Usage.preferredInputMode(data.transactions)
            },
        )
    }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: prefill?.type ?: initialType) }
    var amountText by rememberSaveable {
        mutableStateOf(
            existing?.let { centsToText(it.amountCents) }
                ?: prefill?.takeIf { it.fixedAmount }?.let { centsToText(it.amountCents) }
                ?: "",
        )
    }
    var categoryId by rememberSaveable {
        mutableStateOf(
            existing?.categoryId ?: prefill?.categoryId ?: when (initialType) {
                TxType.INCOME -> "cat_other_income"
                else -> "cat_other"
            },
        )
    }
    var categoryTouched by rememberSaveable { mutableStateOf(existing != null || prefill != null) }
    var showAllCategories by rememberSaveable { mutableStateOf(false) }
    var accountId by rememberSaveable { mutableStateOf(initialAccountId) }
    var accountTouched by rememberSaveable { mutableStateOf(existing != null || prefill != null) }
    var toAccountId by rememberSaveable {
        mutableStateOf(
            existing?.toAccountId
                ?: Usage.preferredTransferTarget(data, initialAccountId)
                ?: accounts.firstOrNull { it.id != initialAccountId }?.id
                ?: initialAccountId,
        )
    }
    var note by rememberSaveable {
        mutableStateOf(
            existing?.note
                ?: prefill?.let { p -> p.note.takeIf { !it.equals(p.merchant, ignoreCase = true) } }
                ?: "",
        )
    }
    var merchant by rememberSaveable {
        mutableStateOf(existing?.merchant ?: prefill?.let { it.merchant.ifBlank { it.label } } ?: "")
    }
    var merchantFocused by remember { mutableStateOf(false) }
    var dateEpochDay by rememberSaveable {
        mutableStateOf(existing?.dateEpochDay ?: LocalDate.now().toEpochDay())
    }
    var makeRecurring by rememberSaveable { mutableStateOf(false) }
    var source by rememberSaveable { mutableStateOf(existing?.source ?: initialSentenceSource ?: "manual") }
    var sentence by rememberSaveable { mutableStateOf(initialSentence ?: "") }
    var errorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf<List<Draft>>(emptyList()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var aiParsing by remember { mutableStateOf(false) }
    var aiNotice by remember { mutableStateOf<String?>(null) }
    var openMenu by remember { mutableStateOf<String?>(null) }

    val amountFocus = remember { FocusRequester() }
    val sentenceFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (existing == null) runCatching {
            if (mode == Usage.MODE_SENTENCE) {
                if (initialSentence == null) sentenceFocus.requestFocus()
            } else {
                amountFocus.requestFocus()
            }
        }
    }

    // Most-used categories first, so the usual ones are always on screen.
    val categoriesForType = remember(data, type) { Usage.rankedCategories(data, type) }

    // Places/notes from the user's own history, matching what they type.
    val merchantSuggestions = remember(data, merchant, type) {
        if (type == TxType.TRANSFER) emptyList()
        else Usage.merchantSuggestions(data, merchant, type).filter { it.label != merchant.trim() }
    }

    // Amounts the user keeps entering (for the chosen category once there is one).
    val frequentAmounts = remember(data, type, categoryId, categoryTouched) {
        if (type == TxType.TRANSFER) emptyList()
        else Usage.frequentAmounts(
            data, type, categoryId.takeIf { categoryTouched || !it.contains("other") },
        )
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
        // Follow the user's habit for this kind of entry unless they chose an account.
        if (!accountTouched) {
            accountId = Usage.preferredAccountId(data, newType) ?: accountId
        }
        if (newType == TxType.TRANSFER && (!accountTouched || toAccountId == accountId)) {
            toAccountId = Usage.preferredTransferTarget(data, accountId)
                ?: accounts.firstOrNull { it.id != accountId }?.id
                ?: toAccountId
        }
    }

    /** Fill the form from a past entry the user picked (place, category, account, amount). */
    fun applyUsual(u: Usual) {
        merchant = u.merchant.ifBlank { u.label }
        if (note.isBlank() && u.note.isNotBlank() && !u.note.equals(merchant, ignoreCase = true)) {
            note = u.note
        }
        if (u.type == type && data.category(u.categoryId) != null) {
            categoryId = u.categoryId
            categoryTouched = true
        }
        if (!accountTouched && accounts.any { it.id == u.accountId }) accountId = u.accountId
        if (parseAmountCents(amountText) == null && u.fixedAmount) {
            amountText = centsToText(u.amountCents)
        }
        errorKey = null
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun parseOffline(text: String) {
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

    fun tr(en: String, ar: String) = if (lang == "ar") ar else en

    fun parseSentence(text: String = sentence) {
        if (text.isBlank() || aiParsing) return
        val keys = AiKeys(context)
        val geminiKey = keys.get(AiProvider.GEMINI)
        val groqKey = keys.get(AiProvider.GROQ)
        if (geminiKey == null && groqKey == null) {
            aiNotice = null
            parseOffline(text)
            return
        }
        aiParsing = true
        aiNotice = null
        errorKey = null
        scope.launch {
            val result = CloudAi.parse(
                text, AiContext.from(repo.data.value, accountId), geminiKey, groqKey,
            )
            aiParsing = false
            when (result) {
                is AiParseResult.Success -> {
                    drafts = result.actions.map { a ->
                        Draft(
                            type = when (a.kind) {
                                AiKind.INCOME -> TxType.INCOME
                                AiKind.TRANSFER -> TxType.TRANSFER
                                else -> TxType.EXPENSE
                            },
                            amountCents = a.amountCents,
                            categoryId = a.categoryId,
                            accountId = a.accountId,
                            note = a.note.ifBlank {
                                a.personName.ifBlank { a.planTitle }
                            },
                            dateEpochDay = a.dateEpochDay,
                            confidence = a.confidence,
                            source = "ai",
                            action = a,
                        )
                    }
                    aiNotice = tr(
                        "Understood by ${result.provider.label} AI — check before saving.",
                        "اتفهت بـ ${result.provider.label} — راجع قبل الحفظ.",
                    )
                    errorKey = null
                }
                is AiParseResult.Failure -> {
                    parseOffline(text)
                    aiNotice = if (result.reason == "empty") {
                        tr("AI found no money action in that sentence.",
                            "الذكاء الاصطناعي ملقاش حركة فلوس في الجملة دي.")
                    } else {
                        tr("AI unavailable — used the offline parser instead.",
                            "الذكاء الاصطناعي مش متاح — استخدمنا المفسر الأوفلاين.")
                    }
                }
            }
        }
    }

    // A sentence typed or spoken on Home arrives already understood.
    LaunchedEffect(Unit) {
        if (existing == null && !initialSentence.isNullOrBlank() && drafts.isEmpty()) {
            parseSentence(initialSentence)
        }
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

    fun resolvePerson(a: AiAction): Person {
        val existing = repo.data.value.people.firstOrNull { it.id == a.personId }
            ?: LoanMath.findPerson(repo.data.value.people, a.personName)
        if (existing != null) return existing
        val person = Person(name = a.personName.ifBlank { "?" })
        repo.upsertPerson(person)
        return person
    }

    fun applyAiAction(a: AiAction) {
        when (a.kind) {
            AiKind.EXPENSE, AiKind.INCOME -> repo.addTransaction(
                Transaction(
                    type = if (a.kind == AiKind.INCOME) TxType.INCOME else TxType.EXPENSE,
                    amountCents = a.amountCents, categoryId = a.categoryId,
                    accountId = a.accountId, note = a.note, merchant = a.note,
                    dateEpochDay = a.dateEpochDay, source = "ai",
                ),
            )
            AiKind.TRANSFER -> repo.addTransaction(
                Transaction(
                    type = TxType.TRANSFER, amountCents = a.amountCents,
                    categoryId = "cat_other", accountId = a.accountId,
                    toAccountId = a.toAccountId, note = a.note,
                    dateEpochDay = a.dateEpochDay, source = "ai",
                ),
            )
            AiKind.LEND, AiKind.BORROW -> {
                val person = resolvePerson(a)
                repo.addLoan(
                    Loan(
                        personId = person.id,
                        direction = if (a.kind == AiKind.LEND) LoanDirection.LENT
                            else LoanDirection.BORROWED,
                        principalCents = a.amountCents, accountId = a.accountId,
                        dateEpochDay = a.dateEpochDay, dueEpochDay = a.dueEpochDay,
                        note = a.note,
                    ),
                )
            }
            AiKind.REPAYMENT -> {
                val person = resolvePerson(a)
                val loan = repo.data.value.loans
                    .filter {
                        it.personId == person.id &&
                            LoanMath.remainingCents(it, repo.data.value.repayments) > 0
                    }
                    .minByOrNull { it.dateEpochDay }
                if (loan != null) {
                    repo.recordRepayment(
                        Repayment(
                            loanId = loan.id, amountCents = a.amountCents,
                            accountId = a.accountId, dateEpochDay = a.dateEpochDay,
                            note = a.note,
                        ),
                    )
                }
            }
            AiKind.INSTALLMENT_PLAN -> {
                val financed = (a.totalCents - a.downPaymentCents).coerceAtLeast(0)
                repo.addInstallmentPlan(
                    InstallmentPlan(
                        title = a.planTitle.ifBlank { a.note.ifBlank { "Installments" } },
                        totalCents = a.totalCents,
                        downPaymentCents = a.downPaymentCents,
                        installmentCents = a.installmentCents,
                        count = a.count,
                        startEpochDay = a.startEpochDay,
                        accountId = a.accountId,
                        categoryId = a.categoryId,
                        note = a.note,
                        items = InstallmentMath.schedule(
                            financed, a.count, LocalDate.ofEpochDay(a.startEpochDay),
                        ),
                    ),
                )
            }
            AiKind.INSTALLMENT_PAYMENT -> {
                val plan = repo.data.value.installmentPlans.firstOrNull { it.id == a.planId }
                val item = plan?.let { InstallmentMath.nextDue(it) }
                if (plan != null && item != null) {
                    repo.payInstallment(
                        plan.id, item.id, a.accountId, a.dateEpochDay, a.amountCents,
                    )
                }
            }
        }
    }

    fun confirmDrafts() {
        val included = drafts.filter { it.included }
        if (included.isEmpty()) { errorKey = "no_results"; return }
        // Pre-validate AI actions that need an existing loan/plan so we never
        // half-apply a batch.
        for (d in included) {
            val a = d.action ?: continue
            when (a.kind) {
                AiKind.REPAYMENT -> {
                    val person = repo.data.value.people.firstOrNull { it.id == a.personId }
                        ?: LoanMath.findPerson(repo.data.value.people, a.personName)
                    val open = person?.let { p ->
                        repo.data.value.loans.any {
                            it.personId == p.id &&
                                LoanMath.remainingCents(it, repo.data.value.repayments) > 0
                        }
                    } ?: false
                    if (!open) {
                        aiNotice = tr(
                            "No open loan with ${a.personName} to repay — uncheck or remove that item.",
                            "مفيش سلف مفتوح مع ${a.personName} للسداد — شيل العلامة أو احذف العنصر ده.",
                        )
                        return
                    }
                }
                AiKind.INSTALLMENT_PAYMENT -> {
                    val plan = repo.data.value.installmentPlans
                        .firstOrNull { it.id == a.planId }
                    if (plan == null || InstallmentMath.nextDue(plan) == null) {
                        aiNotice = tr(
                            "That installment plan was not found — uncheck or remove that item.",
                            "خطة التقسيط دي مش موجودة — شيل العلامة أو احذف العنصر ده.",
                        )
                        return
                    }
                }
                AiKind.TRANSFER -> if (a.toAccountId == null || a.toAccountId == d.accountId) {
                    aiNotice = tr(
                        "Transfer needs two different accounts — uncheck or remove that item.",
                        "التحويل محتاج حسابين مختلفين — شيل العلامة أو احذف العنصر ده.",
                    )
                    return
                }
                else -> Unit
            }
        }
        for (d in included) {
            val a = d.action
            if (a == null) {
                repo.addTransaction(
                    Transaction(
                        type = d.type, amountCents = d.amountCents,
                        categoryId = d.categoryId, accountId = d.accountId,
                        note = d.note, merchant = d.note,
                        dateEpochDay = d.dateEpochDay, source = d.source,
                    ),
                )
                repo.learn(d.note, d.note, d.categoryId)
                continue
            }
            applyAiAction(a.copy(accountId = d.accountId, categoryId = d.categoryId))
            if (a.kind == AiKind.EXPENSE || a.kind == AiKind.INCOME) {
                repo.learn(d.note, d.note, d.categoryId)
            }
        }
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
                        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp)
                            .focusRequester(sentenceFocus),
                        label = { Text(S.t("type_sentence", lang)) },
                        placeholder = { Text(S.t("sentence_hint", lang)) },
                        shape = RoundedCornerShape(Tokens.radiusM),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { parseSentence() }),
                    )
                    Spacer(Modifier.height(Tokens.spaceM))
                    Button(
                        onClick = { parseSentence() },
                        enabled = sentence.isNotBlank() && !aiParsing,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(Tokens.radiusM),
                    ) {
                        if (aiParsing) {
                            CircularProgressIndicator(
                                Modifier.size(20.dp), strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(tr("Understanding…", "بنفهم الجملة…"))
                        } else {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, Modifier.size(20.dp))
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(S.t("understand", lang))
                        }
                    }
                    aiNotice?.let { notice ->
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
                        // The amounts this user keeps entering: one tap sets them.
                        items(frequentAmounts, key = { "freq-$it" }) { cents ->
                            FilterChip(
                                selected = parseAmountCents(amountText) == cents,
                                onClick = {
                                    amountText = centsToText(cents)
                                    errorKey = null
                                },
                                label = { Text(fmtMoney(cents, currency, lang)) },
                                leadingIcon = {
                                    Icon(Icons.Filled.History, contentDescription = null, Modifier.size(16.dp))
                                },
                            )
                        }
                        items(listOf(50L, 100L, 200L, 500L), key = { "plus-$it" }) { preset ->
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
                        modifier = Modifier.fillMaxWidth()
                            .onFocusChanged { merchantFocused = it.isFocused },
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
                    // Past places from the user's own history: one tap fills
                    // the place, category, usual account and usual amount.
                    val showHistory = merchantSuggestions.isNotEmpty() &&
                        (merchantFocused || (existing == null && merchant.isBlank()))
                    if (showHistory) {
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            S.t("from_history", lang),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(Tokens.spaceXs))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                            items(
                                merchantSuggestions,
                                key = { "${it.type}-${it.label}-${it.categoryId}" },
                            ) { u ->
                                val cat = data.category(u.categoryId)
                                AssistChip(
                                    onClick = { applyUsual(u) },
                                    label = {
                                        Text(
                                            if (u.fixedAmount) {
                                                "${u.label} · ${fmtMoney(u.amountCents, currency, lang)}"
                                            } else {
                                                u.label
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            iconFor(cat?.icon ?: "label"),
                                            contentDescription = null,
                                            tint = parseColor(cat?.colorHex ?: "#5A6C7D"),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }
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
                                accountTouched = true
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
                                accountTouched = true
                                errorKey = null
                            },
                        )
                    } else {
                        Text(S.t("account", lang), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.spaceS))
                        AccountChips(
                            accounts = accounts,
                            selectedId = accountId,
                            onSelect = { accountId = it; accountTouched = true },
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
                                // Same thing again today (coffee, taxi, the usual groceries).
                                val repeatable = onRepeat != null && existing.linkId == null &&
                                    existing.type in setOf(TxType.EXPENSE, TxType.INCOME, TxType.TRANSFER)
                                if (repeatable) {
                                    OutlinedButton(
                                        onClick = { onRepeat?.invoke(existing) },
                                        modifier = Modifier.height(56.dp)
                                            .semantics { contentDescription = S.t("repeat_today", lang) },
                                        shape = RoundedCornerShape(Tokens.radiusM),
                                        contentPadding = PaddingValues(horizontal = Tokens.spaceL),
                                    ) {
                                        Icon(
                                            Icons.Filled.Repeat,
                                            contentDescription = null,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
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
                draft.action?.let { a ->
                    val extra = when (a.kind) {
                        AiKind.LEND -> if (lang == "ar") "سلف لـ ${a.personName}" else "Lent to ${a.personName}"
                        AiKind.BORROW -> if (lang == "ar") "استلفت من ${a.personName}" else "Borrowed from ${a.personName}"
                        AiKind.REPAYMENT -> if (lang == "ar") "سداد مع ${a.personName}" else "Repayment with ${a.personName}"
                        AiKind.INSTALLMENT_PLAN ->
                            if (lang == "ar") "تقسيط: ${a.planTitle} · ${a.count} قسط"
                            else "Installments: ${a.planTitle} · ${a.count} payments"
                        AiKind.INSTALLMENT_PAYMENT ->
                            if (lang == "ar") "قسط: ${a.planTitle}" else "Installment: ${a.planTitle}"
                        AiKind.TRANSFER -> if (lang == "ar") "تحويل بين حساباتك" else "Transfer between your accounts"
                        else -> ""
                    }
                    if (extra.isNotBlank()) {
                        Text(
                            extra,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    a.warnings.forEach { w ->
                        Text(
                            "⚠ $w",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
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
                val kindLabel = when (draft.action?.kind) {
                    AiKind.LEND -> if (lang == "ar") "سلف" else "Lend"
                    AiKind.BORROW -> if (lang == "ar") "استلاف" else "Borrow"
                    AiKind.REPAYMENT -> if (lang == "ar") "سداد" else "Repayment"
                    AiKind.INSTALLMENT_PLAN -> if (lang == "ar") "خطة تقسيط" else "Installment plan"
                    AiKind.INSTALLMENT_PAYMENT -> if (lang == "ar") "دفع قسط" else "Pay installment"
                    AiKind.TRANSFER -> S.t("transfer", lang)
                    else -> if (draft.type == TxType.INCOME) S.t("income", lang)
                        else S.t("expense", lang)
                }
                FilterChip(
                    selected = draft.type == TxType.INCOME,
                    onClick = { if (draft.action == null) onToggleType() },
                    label = { Text(kindLabel) },
                    leadingIcon = {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, Modifier.size(18.dp))
                    },
                )
            }
            if (categories.isNotEmpty() && draft.action?.kind !in
                listOf(AiKind.LEND, AiKind.BORROW, AiKind.REPAYMENT, AiKind.TRANSFER)
            ) item(key = "category") {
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
