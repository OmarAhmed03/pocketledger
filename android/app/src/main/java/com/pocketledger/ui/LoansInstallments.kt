package com.pocketledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.AppData
import com.pocketledger.data.Categorizer
import com.pocketledger.data.InstallmentItem
import com.pocketledger.data.InstallmentMath
import com.pocketledger.data.InstallmentPlan
import com.pocketledger.data.Loan
import com.pocketledger.data.LoanDirection
import com.pocketledger.data.LoanMath
import com.pocketledger.data.Person
import com.pocketledger.data.Repayment
import com.pocketledger.data.Repository
import com.pocketledger.data.TxType
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Loans (lending/borrowing per person) and Installments (تقسيط plans).
 * Money movements are posted by [Repository] as linked transactions, so every
 * action here keeps account balances true; this file is presentation only.
 * Strings are bilingual inline (Egyptian-friendly Arabic), like MoreScreens.
 */

// ---------------------------------------------------------------------------
// Small helpers (file-private, distinct names)
// ---------------------------------------------------------------------------

private fun liTr(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

/** Parse a user-typed amount ("1,250.50", Arabic-Indic digits ok) into cents. */
private fun liParseCents(raw: String): Long? {
    val normalized = Categorizer.normalize(raw)
        .replace(",", "").replace(" ", "").replace("٬", "").replace("،", "")
        .replace("٫", ".")
    val v = normalized.toDoubleOrNull() ?: return null
    if (!v.isFinite() || abs(v) >= 1e13) return null
    return (v * 100).roundToLong()
}

private fun liCentsInput(cents: Long): String = when {
    cents == 0L -> ""
    cents % 100L == 0L -> (cents / 100).toString()
    else -> String.format(Locale.US, "%.2f", cents / 100.0)
}

private fun liParseCount(raw: String): Int? =
    Categorizer.normalize(raw).filter { it.isDigit() }.toIntOrNull()

private fun liInitials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return "?"
    return words.take(2).joinToString("") { it.first().uppercase() }
}

private val liAvatarPalette = listOf(
    "#276749", "#2B6CB0", "#553C9A", "#C05621", "#B83280",
    "#2C7A7B", "#B7791F", "#C53030", "#3C4A8A", "#4C7A34",
)

private fun liAvatarColorHex(name: String): String =
    liAvatarPalette[abs(name.trim().lowercase().hashCode()) % liAvatarPalette.size]

private fun liAccountOptions(data: AppData, lang: String, includeId: String? = null): List<Pair<String, String>> {
    val accs = data.accounts
        .filter { !it.archived || it.id == includeId }
        .sortedWith(compareBy({ it.sortOrder }, { it.name }))
    if (accs.isEmpty()) return listOf("acc_cash" to liTr(lang, "Cash", "كاش"))
    return accs.map { it.id to it.name }
}

private fun liDefaultAccountId(data: AppData, preferred: String?): String {
    val accs = data.accounts.filter { !it.archived || it.id == preferred }
        .sortedWith(compareBy({ it.sortOrder }, { it.name }))
    return accs.firstOrNull { it.id == preferred }?.id ?: accs.firstOrNull()?.id ?: "acc_cash"
}

private fun liAccountName(data: AppData, accountId: String?, lang: String): String =
    data.account(accountId)?.name
        ?: if (accountId == "acc_cash") liTr(lang, "Cash", "كاش") else liTr(lang, "Account", "حساب")

private fun liCategoryOptions(data: AppData, lang: String, includeId: String? = null): List<Pair<String, String>> {
    val cats = data.categories
        .filter { (it.type == TxType.EXPENSE && !it.archived) || it.id == includeId }
        .sortedWith(compareBy({ it.sortOrder }, { it.nameEn }))
    if (cats.isEmpty()) return listOf("cat_shopping" to liTr(lang, "Shopping", "تسوق"))
    return cats.map { it.id to it.name(lang) }
}

private fun liDefaultCategoryId(data: AppData, preferred: String?): String {
    val options = liCategoryOptions(data, "en", preferred)
    return options.firstOrNull { it.first == preferred }?.first
        ?: options.firstOrNull { it.first == "cat_shopping" }?.first
        ?: options.first().first
}

/** "Overdue by 3 days" / "Due today" / "Due in 5 days", Egyptian Arabic. */
private fun liDueText(due: LocalDate, lang: String): String {
    val days = ChronoUnit.DAYS.between(LocalDate.now(), due)
    return when {
        days < -1 -> liTr(lang, "Overdue by ${-days} days", "متأخر من ${-days} يوم")
        days == -1L -> liTr(lang, "Overdue by 1 day", "متأخر من يوم")
        days == 0L -> liTr(lang, "Due today", "الاستحقاق النهاردة")
        days == 1L -> liTr(lang, "Due tomorrow", "الاستحقاق بكرة")
        else -> liTr(lang, "Due in $days days", "الاستحقاق بعد $days يوم")
    }
}

private fun liPercentText(fraction: Double): String =
    "${(fraction.coerceIn(0.0, 1.0) * 100).roundToInt()}%"

// ---------------------------------------------------------------------------
// Shared building blocks (own equivalents of MoreScreens' private ones)
// ---------------------------------------------------------------------------

@Composable
private fun LoansHeader(
    title: String, lang: String, onBack: () -> Unit,
    actionIcon: ImageVector? = null, actionDesc: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceS, vertical = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = S.t("back", lang))
        }
        Text(
            title, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (actionIcon != null && onAction != null) {
            FilledIconButton(onClick = onAction, modifier = Modifier.size(48.dp)) {
                Icon(actionIcon, contentDescription = actionDesc)
            }
        }
    }
}

@Composable
private fun LiFormDialog(
    title: String, lang: String, confirmLabel: String, confirmEnabled: Boolean,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
            ) { content() }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = confirmEnabled, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(S.t("cancel", lang))
            }
        },
    )
}

@Composable
private fun LiConfirmDialog(
    title: String, body: String, lang: String, confirmLabel: String,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(S.t("cancel", lang))
            }
        },
    )
}

@Composable
private fun LiAmountField(
    value: String, onValueChange: (String) -> Unit, label: String, currency: String,
    modifier: Modifier = Modifier, isError: Boolean = false, supporting: String? = null,
    enabled: Boolean = true,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v ->
            onValueChange(v.filter { it.isDigit() || it in ".,-٬٫" || it in "٠١٢٣٤٥٦٧٨٩" })
        },
        label = { Text(label) },
        suffix = { Text(currency, style = MaterialTheme.typography.labelLarge) },
        singleLine = true, isError = isError, enabled = enabled,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun LiTextField(
    value: String, onValueChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, hint: String? = null, supporting: String? = null,
    isError: Boolean = false, enabled: Boolean = true, singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        placeholder = hint?.let { { Text(it) } },
        supportingText = supporting?.let { { Text(it) } },
        isError = isError, enabled = enabled, singleLine = singleLine,
        maxLines = if (singleLine) 1 else 3,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiDropdownField(
    label: String, options: List<Pair<String, String>>, selected: String,
    onSelect: (String) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
) {
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: ""
    if (!enabled) {
        OutlinedTextField(
            value = selectedLabel, onValueChange = {}, readOnly = true, enabled = false,
            label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
        )
        return
    }
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {}, readOnly = true, label = { Text(label) }, singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    leadingIcon = if (value == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else null,
                    onClick = { onSelect(value); expanded = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiDateField(
    label: String, epochDay: Long?, lang: String, optional: Boolean,
    enabled: Boolean = true, onPick: (Long?) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceXs)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { showPicker = true }, enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    epochDay?.let { dateLabel(LocalDate.ofEpochDay(it), lang) }
                        ?: liTr(lang, "Pick a date", "اختار تاريخ"),
                )
            }
            if (optional && epochDay != null && enabled) {
                IconButton(onClick = { onPick(null) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = liTr(lang, "Clear date", "مسح التاريخ"))
                }
            }
        }
    }
    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (epochDay ?: LocalDate.now().toEpochDay()) * 86_400_000L
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                Button(onClick = {
                    state.selectedDateMillis?.let { onPick(it / 86_400_000L) }
                    showPicker = false
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(S.t("done", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(S.t("cancel", lang))
                }
            },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun LiBadge(text: String, container: Color, content: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(999.dp)).background(container)
            .padding(horizontal = Tokens.spaceS, vertical = Tokens.spaceXs),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1)
    }
}

@Composable
private fun LiOverdueBadge(lang: String) = LiBadge(
    liTr(lang, "Overdue", "متأخر"),
    MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer,
)

@Composable
private fun LiDueSoonBadge(lang: String) = LiBadge(
    liTr(lang, "Due soon", "قرب يستحق"),
    MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer,
)

/**
 * Repaid/paid progress. Same geometry as BudgetProgress, but the colour means
 * "how much is done" (primary, income when complete, error when overdue)
 * rather than budget pressure.
 */
@Composable
private fun LiProgress(fraction: Double, overdue: Boolean, modifier: Modifier = Modifier) {
    val clamped = fraction.coerceIn(0.0, 1.0)
    val color = when {
        overdue -> MaterialTheme.colorScheme.error
        clamped >= 1.0 -> incomeColor()
        else -> MaterialTheme.colorScheme.primary
    }
    LinearProgressIndicator(
        progress = { clamped.toFloat() },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}

@Composable
private fun LiPersonAvatar(name: String, size: Int = 48) {
    val color = parseColor(liAvatarColorHex(name))
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.14f))
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            liInitials(name), color = color, fontWeight = FontWeight.SemiBold,
            style = if (size >= 56) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.titleSmall,
        )
    }
}

@Composable
private fun LiSummaryStat(
    label: String, cents: Long, currency: String, lang: String, color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            label, style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(Tokens.spaceXs))
        MoneyText(cents, currency, lang, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

@Composable
private fun LiMoneyRow(
    label: String, cents: Long, currency: String, lang: String,
    color: Color = MaterialTheme.colorScheme.onSurface, emphasised: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = Tokens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = if (emphasised) MaterialTheme.typography.titleSmall
            else MaterialTheme.typography.bodyMedium,
            color = if (emphasised) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        MoneyText(
            cents, currency, lang, color = color,
            style = if (emphasised) MaterialTheme.typography.titleMedium
            else MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun LiFormError(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Filled.Warning, contentDescription = null,
            tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(Tokens.spaceS))
        Text(
            text, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f),
        )
    }
}

// ---------------------------------------------------------------------------
// Loans: people list
// ---------------------------------------------------------------------------

@Composable
fun LoansScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var selectedPersonId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddLoan by remember { mutableStateOf(false) }
    val person = data.person(selectedPersonId)

    BackHandler(enabled = person != null) { selectedPersonId = null }

    if (person != null) {
        LiPersonDetail(repo, data, person, lang) { selectedPersonId = null }
    } else {
        val owedToMe = LoanMath.owedToMeCents(data.loans, data.repayments)
        val iOwe = LoanMath.iOweCents(data.loans, data.repayments)
        val net = owedToMe - iOwe
        // Overdue first, then biggest open position, settled people last.
        val people = data.people.sortedWith(
            compareByDescending<Person> { p ->
                data.loans.any { it.personId == p.id && LoanMath.isOverdue(it, data.repayments) }
            }.thenByDescending { p -> abs(LoanMath.personNetCents(p.id, data.loans, data.repayments)) }
                .thenBy { it.name.lowercase() }
        )

        Column(Modifier.fillMaxSize()) {
            LoansHeader(
                liTr(lang, "Loans & debts", "السلف والديون"), lang, onBack,
                Icons.Filled.Add, liTr(lang, "Add lend or borrow", "ضيف سلفة أو دين"),
            ) { showAddLoan = true }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
            ) {
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth()) {
                            LiSummaryStat(
                                liTr(lang, "Owed to me", "ليّا عند الناس"), owedToMe, currency, lang,
                                if (owedToMe > 0) incomeColor()
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(Tokens.spaceL))
                            LiSummaryStat(
                                liTr(lang, "I owe", "عليّا للناس"), iOwe, currency, lang,
                                if (iOwe > 0) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(Tokens.spaceM))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(Modifier.height(Tokens.spaceM))
                        Row(
                            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                S.t("net", lang), style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            MoneyText(
                                net, currency, lang, showSign = net != 0L,
                                style = MaterialTheme.typography.headlineSmall,
                                color = when {
                                    net > 0 -> incomeColor()
                                    net < 0 -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
                if (people.isEmpty()) {
                    item {
                        EmptyState(
                            Icons.Filled.Handshake,
                            liTr(lang, "No loans yet", "لسه مفيش سلف ولا ديون"),
                            liTr(
                                lang,
                                "Lent someone money, or borrowed from them? Record it here and track repayments as they happen.",
                                "سلّفت حد فلوس أو استلفت منه؟ سجّلها هنا وتابع السداد أول بأول.",
                            ),
                            liTr(lang, "Add lend / borrow", "ضيف سلفة أو دين"),
                        ) { showAddLoan = true }
                    }
                } else {
                    item { SectionHeader(liTr(lang, "People", "الناس")) }
                    item {
                        AppCard(Modifier.fillMaxWidth()) {
                            people.forEachIndexed { i, p ->
                                if (i > 0) HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                LiPersonRow(p, data, lang) { selectedPersonId = p.id }
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { showAddLoan = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(liTr(lang, "Add lend / borrow", "ضيف سلفة أو دين"))
                        }
                    }
                }
            }
        }
    }

    if (showAddLoan) {
        LiLoanFormDialog(
            data = data, lang = lang, presetPersonId = null, existing = null,
            onDismiss = { showAddLoan = false },
            onSave = { newPerson, loan ->
                if (newPerson != null) repo.upsertPerson(newPerson)
                repo.addLoan(loan)
                showAddLoan = false
                selectedPersonId = loan.personId
            },
        )
    }
}

@Composable
private fun LiPersonRow(person: Person, data: AppData, lang: String, onClick: () -> Unit) {
    val currency = data.settings.currency
    val net = LoanMath.personNetCents(person.id, data.loans, data.repayments)
    val personLoans = data.loans.filter { it.personId == person.id }
    val openCount = personLoans.count { !LoanMath.isSettled(it, data.repayments) }
    val hasOverdue = personLoans.any { LoanMath.isOverdue(it, data.repayments) }
    val hasDueSoon = !hasOverdue && personLoans.any { LoanMath.isDueSoon(it, data.repayments) }
    val positionLabel = when {
        net > 0 -> liTr(lang, "owes you", "مديون ليك")
        net < 0 -> liTr(lang, "you owe", "عليك له")
        else -> liTr(lang, "settled", "خالص")
    }
    val positionColor = when {
        net > 0 -> incomeColor()
        net < 0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .alpha(if (net == 0L) 0.65f else 1f)
            .clickable(onClick = onClick)
            .padding(vertical = Tokens.spaceS)
            .semantics {
                contentDescription = "${person.name}, $positionLabel " +
                    fmtMoney(abs(net), currency, lang) +
                    if (hasOverdue) ", " + liTr(lang, "overdue", "متأخر") else ""
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiPersonAvatar(person.name)
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(
                person.name, style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(Tokens.spaceXs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    hasOverdue -> LiOverdueBadge(lang)
                    hasDueSoon -> LiDueSoonBadge(lang)
                    else -> Text(
                        when {
                            openCount > 0 -> liTr(
                                lang, "$openCount open", "$openCount مفتوحة",
                            )
                            personLoans.isNotEmpty() -> liTr(lang, "All settled", "كله اتسدد")
                            person.phone.isNotBlank() -> person.phone
                            else -> liTr(lang, "No loans yet", "لسه مفيش سلف")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(Tokens.spaceS))
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(abs(net), currency, lang, color = positionColor)
            Text(
                positionLabel, style = MaterialTheme.typography.bodySmall, color = positionColor,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(Tokens.spaceXs))
        Icon(
            Icons.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------------------------------------------------------------------------
// Loans: person detail
// ---------------------------------------------------------------------------

@Composable
private fun LiPersonDetail(
    repo: Repository, data: AppData, person: Person, lang: String, onBack: () -> Unit,
) {
    val currency = data.settings.currency
    val personLoans = data.loans.filter { it.personId == person.id }
    val net = LoanMath.personNetCents(person.id, data.loans, data.repayments)
    val owedByThem = personLoans.filter { it.direction == LoanDirection.LENT }
        .sumOf { LoanMath.remainingCents(it, data.repayments) }
    val owedToThem = personLoans.filter { it.direction == LoanDirection.BORROWED }
        .sumOf { LoanMath.remainingCents(it, data.repayments) }
    val openLoans = personLoans.filter { !LoanMath.isSettled(it, data.repayments) }
        .sortedWith(
            compareByDescending<Loan> { LoanMath.isOverdue(it, data.repayments) }
                .thenBy { it.dueEpochDay ?: Long.MAX_VALUE }
                .thenByDescending { it.dateEpochDay }
        )
    val settledLoans = personLoans.filter { LoanMath.isSettled(it, data.repayments) }
        .sortedByDescending { it.dateEpochDay }

    var showAddLoan by remember { mutableStateOf(false) }
    var editingLoanId by remember { mutableStateOf<String?>(null) }
    var deleteLoanId by remember { mutableStateOf<String?>(null) }
    var repayLoanId by remember { mutableStateOf<String?>(null) }
    var deleteRepaymentId by remember { mutableStateOf<String?>(null) }
    var showEditPerson by remember { mutableStateOf(false) }
    var confirmDeletePerson by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        LoansHeader(
            person.name, lang, onBack,
            Icons.Filled.Edit, liTr(lang, "Edit person", "تعديل بيانات الشخص"),
        ) { showEditPerson = true }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiPersonAvatar(person.name, size = 56)
                        Spacer(Modifier.width(Tokens.spaceM))
                        Column(Modifier.weight(1f)) {
                            Text(
                                person.name, style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOf(person.phone, person.note)
                                .filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotBlank()) Text(
                                sub, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceL))
                    Text(
                        when {
                            net > 0 -> liTr(lang, "They owe you", "ليك عنده")
                            net < 0 -> liTr(lang, "You owe them", "عليك له")
                            else -> liTr(lang, "All settled between you", "خالصين، مفيش حاجة بينكم")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.spaceXs))
                    MoneyText(
                        abs(net), currency, lang,
                        style = MaterialTheme.typography.headlineMedium,
                        color = when {
                            net > 0 -> incomeColor()
                            net < 0 -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (owedByThem > 0 && owedToThem > 0) {
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            liTr(lang, "Owed to you ", "ليك ") +
                                fmtMoney(owedByThem, currency, lang) +
                                liTr(lang, " · you owe ", " · عليك ") +
                                fmtMoney(owedToThem, currency, lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceL))
                    Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                        Button(
                            onClick = { showAddLoan = true },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(liTr(lang, "Add loan", "ضيف سلفة"), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showEditPerson = true },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(liTr(lang, "Edit person", "تعديل الشخص"), maxLines = 1)
                        }
                    }
                }
            }

            if (personLoans.isEmpty()) {
                item {
                    EmptyState(
                        Icons.Filled.Handshake,
                        liTr(lang, "No loans with ${person.name} yet", "لسه مفيش سلف مع ${person.name}"),
                        liTr(
                            lang,
                            "Add the first lend or borrow and repayments will be tracked here.",
                            "ضيف أول سلفة أو دين، والسداد هيتتابع هنا.",
                        ),
                        liTr(lang, "Add loan", "ضيف سلفة"),
                    ) { showAddLoan = true }
                }
            }
            if (openLoans.isNotEmpty()) {
                item { SectionHeader(liTr(lang, "Open", "لسه مفتوحة")) }
                items(openLoans, key = { it.id }) { loan ->
                    LiLoanCard(
                        loan, data, lang,
                        onRepay = { repayLoanId = loan.id },
                        onEdit = { editingLoanId = loan.id },
                        onDelete = { deleteLoanId = loan.id },
                        onDeleteRepayment = { deleteRepaymentId = it },
                    )
                }
            }
            if (settledLoans.isNotEmpty()) {
                item { SectionHeader(liTr(lang, "Settled", "اتسددت")) }
                items(settledLoans, key = { it.id }) { loan ->
                    Box(Modifier.alpha(0.65f)) {
                        LiLoanCard(
                            loan, data, lang,
                            onRepay = null,
                            onEdit = { editingLoanId = loan.id },
                            onDelete = { deleteLoanId = loan.id },
                            onDeleteRepayment = { deleteRepaymentId = it },
                        )
                    }
                }
            }
            item {
                TextButton(
                    onClick = { confirmDeletePerson = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(
                        Icons.Filled.Delete, contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        liTr(lang, "Delete person", "حذف الشخص"),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (showAddLoan) {
        LiLoanFormDialog(
            data = data, lang = lang, presetPersonId = person.id, existing = null,
            onDismiss = { showAddLoan = false },
            onSave = { newPerson, loan ->
                if (newPerson != null) repo.upsertPerson(newPerson)
                repo.addLoan(loan)
                showAddLoan = false
            },
        )
    }
    editingLoanId?.let { id ->
        data.loans.firstOrNull { it.id == id }?.let { loan ->
            key(loan.id) {
                LiLoanFormDialog(
                    data = data, lang = lang, presetPersonId = person.id, existing = loan,
                    onDismiss = { editingLoanId = null },
                    onSave = { _, edited ->
                        repo.updateLoan(edited)
                        editingLoanId = null
                    },
                )
            }
        }
    }
    repayLoanId?.let { id ->
        data.loans.firstOrNull { it.id == id }?.let { loan ->
            key(loan.id) {
                LiRepaymentDialog(
                    loan = loan, data = data, lang = lang,
                    onDismiss = { repayLoanId = null },
                    onSave = { repayment ->
                        repo.recordRepayment(repayment)
                        repayLoanId = null
                    },
                )
            }
        }
    }
    deleteLoanId?.let { id ->
        LiConfirmDialog(
            title = liTr(lang, "Delete this loan?", "حذف السلفة دي؟"),
            body = liTr(
                lang,
                "The loan and its repayments will be removed, and your account balances will be corrected as if it never happened.",
                "السلفة وسداداتها هيتمسحوا، وأرصدة حساباتك هتتصحح كأنها محصلتش.",
            ),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { deleteLoanId = null },
            onConfirm = { repo.deleteLoan(id); deleteLoanId = null },
        )
    }
    deleteRepaymentId?.let { id ->
        LiConfirmDialog(
            title = liTr(lang, "Delete this repayment?", "حذف السداد ده؟"),
            body = liTr(
                lang,
                "The repayment will be removed and the account balance corrected. The loan's remaining amount will go back up.",
                "السداد هيتمسح ورصيد الحساب هيتصحح، والمبلغ المتبقي من السلفة هيرجع يزيد.",
            ),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { deleteRepaymentId = null },
            onConfirm = { repo.deleteRepayment(id); deleteRepaymentId = null },
        )
    }
    if (showEditPerson) {
        key(person.id) {
            LiPersonFormDialog(
                existing = person, lang = lang,
                onDismiss = { showEditPerson = false },
                onSave = { edited ->
                    repo.upsertPerson(edited)
                    showEditPerson = false
                },
            )
        }
    }
    if (confirmDeletePerson) {
        LiConfirmDialog(
            title = liTr(lang, "Delete ${person.name}?", "حذف ${person.name}؟"),
            body = liTr(
                lang,
                "All loans and repayments with this person will be removed, and your account balances will be corrected.",
                "كل السلف والسدادات مع الشخص ده هتتمسح، وأرصدة حساباتك هتتصحح.",
            ),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { confirmDeletePerson = false },
            onConfirm = {
                confirmDeletePerson = false
                repo.deletePerson(person.id)
                onBack()
            },
        )
    }
}

@Composable
private fun LiLoanCard(
    loan: Loan, data: AppData, lang: String,
    onRepay: (() -> Unit)?, onEdit: () -> Unit, onDelete: () -> Unit,
    onDeleteRepayment: (String) -> Unit,
) {
    val currency = data.settings.currency
    val lent = loan.direction == LoanDirection.LENT
    val repaid = LoanMath.repaidCents(loan, data.repayments)
    val remaining = LoanMath.remainingCents(loan, data.repayments)
    val settled = remaining == 0L
    val overdue = LoanMath.isOverdue(loan, data.repayments)
    val dueSoon = LoanMath.isDueSoon(loan, data.repayments)
    val fraction = if (loan.principalCents > 0) repaid.toDouble() / loan.principalCents else 1.0
    val history = data.repayments.filter { it.loanId == loan.id }
        .sortedWith(compareByDescending<Repayment> { it.dateEpochDay }.thenByDescending { it.createdAt })

    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAvatar(
                "handshake", if (lent) "#276749" else "#C05621",
                contentDescription = if (lent) liTr(lang, "You lent", "انت سلّفته")
                else liTr(lang, "You borrowed", "انت استلفت منه"),
            )
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(
                    if (lent) liTr(lang, "You lent", "انت سلّفته")
                    else liTr(lang, "You borrowed", "انت استلفت منه"),
                    style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    dateLabel(loan.date, lang) + " · " + liAccountName(data, loan.accountId, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Tokens.spaceS))
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(
                    remaining, currency, lang,
                    color = when {
                        settled -> MaterialTheme.colorScheme.onSurfaceVariant
                        lent -> incomeColor()
                        else -> MaterialTheme.colorScheme.error
                    },
                )
                Text(
                    if (settled) liTr(lang, "settled", "اتسددت")
                    else liTr(lang, "remaining", "المتبقي"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        if (loan.note.isNotBlank()) {
            Spacer(Modifier.height(Tokens.spaceS))
            Text(
                loan.note, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceM))
        LiProgress(fraction, overdue)
        Spacer(Modifier.height(Tokens.spaceS))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                liTr(lang, "Repaid ", "اتسدد ") + fmtMoney(repaid, currency, lang) +
                    liTr(lang, " of ", " من ") + fmtMoney(loan.principalCents, currency, lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                liPercentText(fraction), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loan.dueEpochDay != null && !settled) {
            val due = LocalDate.ofEpochDay(loan.dueEpochDay)
            Spacer(Modifier.height(Tokens.spaceS))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (overdue) Icons.Filled.Warning else Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = when {
                        overdue -> MaterialTheme.colorScheme.error
                        dueSoon -> warningColor()
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    liTr(lang, "Due ", "الاستحقاق ") + dateLabel(due, lang) +
                        " · " + liDueText(due, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        overdue -> MaterialTheme.colorScheme.error
                        dueSoon -> warningColor()
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
                if (overdue) LiOverdueBadge(lang) else if (dueSoon) LiDueSoonBadge(lang)
            }
        }
        if (loan.migrated) {
            Spacer(Modifier.height(Tokens.spaceS))
            Text(
                liTr(
                    lang,
                    "Imported from the old Debts list — it doesn't move any account balance.",
                    "مستوردة من الديون القديمة — مفيش حركة على رصيد حسابك.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (history.isNotEmpty()) {
            Spacer(Modifier.height(Tokens.spaceM))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(Tokens.spaceS))
            Text(
                liTr(lang, "Repayments", "السدادات"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            history.forEach { repayment ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.CheckCircle, contentDescription = null,
                        tint = incomeColor(), modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(Tokens.spaceS))
                    Column(Modifier.weight(1f)) {
                        Text(
                            dateLabel(repayment.date, lang) + " · " +
                                liAccountName(data, repayment.accountId, lang),
                            style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (repayment.note.isNotBlank()) Text(
                            repayment.note, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(Tokens.spaceS))
                    MoneyText(
                        repayment.amountCents, currency, lang,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    IconButton(
                        onClick = { onDeleteRepayment(repayment.id) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = liTr(
                                lang, "Delete repayment", "حذف السداد",
                            ),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Tokens.spaceM))
        Row(
            horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onRepay != null && !settled) {
                Button(
                    onClick = onRepay,
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                ) {
                    Text(liTr(lang, "Record repayment", "تسجيل سداد"), maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onEdit,
                modifier = Modifier
                    .then(if (onRepay == null || settled) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 52.dp),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(S.t("edit", lang), maxLines = 1)
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(52.dp)) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = liTr(lang, "Delete loan", "حذف السلفة"),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Loans: dialogs
// ---------------------------------------------------------------------------

@Composable
private fun LiLoanFormDialog(
    data: AppData, lang: String, presetPersonId: String?, existing: Loan?,
    onDismiss: () -> Unit, onSave: (Person?, Loan) -> Unit,
) {
    val currency = data.settings.currency
    var direction by remember { mutableStateOf(existing?.direction ?: LoanDirection.LENT) }
    var selectedPersonId by remember {
        mutableStateOf(
            existing?.personId ?: presetPersonId
                ?: data.people.firstOrNull()?.id ?: "__new__"
        )
    }
    var newName by remember { mutableStateOf("") }
    var newPhone by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf(liCentsInput(existing?.principalCents ?: 0)) }
    var accountId by remember { mutableStateOf(liDefaultAccountId(data, existing?.accountId)) }
    var dateEpochDay by remember {
        mutableStateOf(existing?.dateEpochDay ?: LocalDate.now().toEpochDay())
    }
    var dueEpochDay by remember { mutableStateOf(existing?.dueEpochDay) }
    var note by remember { mutableStateOf(existing?.note ?: "") }

    val amountCents = liParseCents(amountText)
    val repaidCents = existing?.let { LoanMath.repaidCents(it, data.repayments) } ?: 0L
    val isNewPerson = existing == null && selectedPersonId == "__new__"
    val matchedPerson = if (isNewPerson) LoanMath.findPerson(data.people, newName) else null
    val personOk = existing != null || !isNewPerson || newName.isNotBlank()
    val amountOk = amountCents != null && amountCents > 0 && amountCents >= repaidCents
    val lent = direction == LoanDirection.LENT

    LiFormDialog(
        title = when {
            existing != null -> liTr(lang, "Edit loan", "تعديل السلفة")
            lent -> liTr(lang, "Lend money", "تسليف فلوس")
            else -> liTr(lang, "Borrow money", "استلاف فلوس")
        },
        lang = lang, confirmLabel = S.t("save", lang),
        confirmEnabled = personOk && amountOk,
        onDismiss = onDismiss,
        onConfirm = {
            val cents = amountCents ?: return@LiFormDialog
            if (existing != null) {
                onSave(
                    null,
                    existing.copy(
                        direction = direction, principalCents = cents,
                        accountId = accountId, dateEpochDay = dateEpochDay,
                        dueEpochDay = dueEpochDay, note = note.trim(),
                    ),
                )
            } else {
                val newPerson = if (isNewPerson && matchedPerson == null) {
                    Person(name = newName.trim(), phone = newPhone.trim())
                } else null
                val personId = matchedPerson?.id ?: newPerson?.id ?: selectedPersonId
                onSave(
                    newPerson,
                    Loan(
                        personId = personId, direction = direction,
                        principalCents = cents, accountId = accountId,
                        dateEpochDay = dateEpochDay, dueEpochDay = dueEpochDay,
                        note = note.trim(),
                    ),
                )
            }
        },
    ) {
        SegmentedChoice(
            listOf(
                LoanDirection.LENT to liTr(lang, "I lent", "أنا سلّفت"),
                LoanDirection.BORROWED to liTr(lang, "I borrowed", "أنا استلفت"),
            ),
            direction, { direction = it }, Modifier.fillMaxWidth(),
        )
        if (existing != null) {
            LiTextField(
                value = data.person(existing.personId)?.name ?: "",
                onValueChange = {}, label = S.t("person", lang), enabled = false,
            )
        } else {
            LiDropdownField(
                label = S.t("person", lang),
                options = data.people.sortedBy { it.name.lowercase() }
                    .map { it.id to it.name } +
                    ("__new__" to liTr(lang, "New person…", "شخص جديد…")),
                selected = selectedPersonId,
                onSelect = { selectedPersonId = it },
                modifier = Modifier.fillMaxWidth(),
            )
            if (isNewPerson) {
                LiTextField(
                    value = newName, onValueChange = { newName = it },
                    label = liTr(lang, "Name", "الاسم"),
                    hint = liTr(lang, "e.g. Ahmed", "مثال: أحمد"),
                    supporting = matchedPerson?.let {
                        liTr(
                            lang,
                            "Matches ${it.name} — the loan will go under them.",
                            "ده نفس ${it.name} — السلفة هتتسجل عنده.",
                        )
                    },
                )
                LiTextField(
                    value = newPhone, onValueChange = { newPhone = it },
                    label = liTr(lang, "Phone (optional)", "رقم التليفون (اختياري)"),
                    keyboardType = KeyboardType.Phone,
                )
            }
        }
        LiAmountField(
            value = amountText, onValueChange = { amountText = it },
            label = S.t("amount", lang), currency = currency,
            isError = amountText.isNotBlank() && !amountOk,
            supporting = when {
                amountText.isNotBlank() && (amountCents == null || amountCents <= 0) ->
                    liTr(lang, "Enter an amount above zero.", "دخّل مبلغ أكبر من صفر.")
                amountCents != null && amountCents in 1L until repaidCents ->
                    liTr(
                        lang,
                        "Already repaid ${fmtMoney(repaidCents, currency, lang)} — the amount can't be less than that.",
                        "اتسدد بالفعل ${fmtMoney(repaidCents, currency, lang)} — المبلغ مينفعش يبقى أقل من كده.",
                    )
                else -> null
            },
        )
        LiDropdownField(
            label = if (lent) liTr(lang, "From account", "من حساب")
            else liTr(lang, "Into account", "في حساب"),
            options = liAccountOptions(data, lang, accountId),
            selected = accountId, onSelect = { accountId = it },
            modifier = Modifier.fillMaxWidth(),
        )
        LiDateField(
            label = if (lent) liTr(lang, "Date lent", "تاريخ التسليف")
            else liTr(lang, "Date borrowed", "تاريخ الاستلاف"),
            epochDay = dateEpochDay, lang = lang, optional = false,
        ) { picked -> if (picked != null) dateEpochDay = picked }
        LiDateField(
            label = liTr(lang, "Due date (optional)", "تاريخ الاستحقاق (اختياري)"),
            epochDay = dueEpochDay, lang = lang, optional = true,
        ) { dueEpochDay = it }
        LiTextField(
            value = note, onValueChange = { note = it },
            label = liTr(lang, "Note (optional)", "ملحوظة (اختياري)"),
            hint = liTr(lang, "What was it for?", "ده كان عشان إيه؟"),
            singleLine = false,
        )
        if (existing?.migrated == true) {
            Text(
                liTr(
                    lang,
                    "Imported from the old Debts list — editing it won't move any account balance.",
                    "مستوردة من الديون القديمة — تعديلها مش هيحرّك رصيد أي حساب.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LiRepaymentDialog(
    loan: Loan, data: AppData, lang: String,
    onDismiss: () -> Unit, onSave: (Repayment) -> Unit,
) {
    val currency = data.settings.currency
    val remaining = LoanMath.remainingCents(loan, data.repayments)
    val lent = loan.direction == LoanDirection.LENT
    var amountText by remember { mutableStateOf(liCentsInput(remaining)) }
    var accountId by remember { mutableStateOf(liDefaultAccountId(data, loan.accountId)) }
    var dateEpochDay by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    var note by remember { mutableStateOf("") }
    val amountCents = liParseCents(amountText)
    val amountOk = amountCents != null && amountCents > 0 && amountCents <= remaining

    LiFormDialog(
        title = if (lent) liTr(lang, "They repaid you", "هو سدّد لك")
        else liTr(lang, "You repaid them", "انت سدّدت له"),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = amountOk,
        onDismiss = onDismiss,
        onConfirm = {
            val cents = amountCents ?: return@LiFormDialog
            onSave(
                Repayment(
                    loanId = loan.id, amountCents = cents, accountId = accountId,
                    dateEpochDay = dateEpochDay, note = note.trim(),
                )
            )
        },
    ) {
        Text(
            liTr(lang, "Remaining ", "المتبقي ") + fmtMoney(remaining, currency, lang) +
                liTr(lang, " of ", " من ") + fmtMoney(loan.principalCents, currency, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LiAmountField(
            value = amountText, onValueChange = { amountText = it },
            label = S.t("amount", lang), currency = currency,
            isError = amountText.isNotBlank() && !amountOk,
            supporting = when {
                amountText.isNotBlank() && (amountCents == null || amountCents <= 0) ->
                    liTr(lang, "Enter an amount above zero.", "دخّل مبلغ أكبر من صفر.")
                amountCents != null && amountCents > remaining ->
                    liTr(
                        lang,
                        "That's more than the remaining ${fmtMoney(remaining, currency, lang)}.",
                        "ده أكتر من المتبقي ${fmtMoney(remaining, currency, lang)}.",
                    )
                amountCents != null && amountCents in 1L until remaining ->
                    liTr(
                        lang,
                        "Partial repayment — ${fmtMoney(remaining - amountCents, currency, lang)} will stay open.",
                        "سداد جزئي — هيفضل ${fmtMoney(remaining - amountCents, currency, lang)} مفتوح.",
                    )
                else -> null
            },
        )
        LiDropdownField(
            label = if (lent) liTr(lang, "Into account", "في حساب")
            else liTr(lang, "From account", "من حساب"),
            options = liAccountOptions(data, lang, accountId),
            selected = accountId, onSelect = { accountId = it },
            modifier = Modifier.fillMaxWidth(),
        )
        LiDateField(
            label = S.t("date", lang), epochDay = dateEpochDay, lang = lang, optional = false,
        ) { picked -> if (picked != null) dateEpochDay = picked }
        LiTextField(
            value = note, onValueChange = { note = it },
            label = liTr(lang, "Note (optional)", "ملحوظة (اختياري)"),
            singleLine = false,
        )
    }
}

@Composable
private fun LiPersonFormDialog(
    existing: Person, lang: String,
    onDismiss: () -> Unit, onSave: (Person) -> Unit,
) {
    var name by remember { mutableStateOf(existing.name) }
    var phone by remember { mutableStateOf(existing.phone) }
    var note by remember { mutableStateOf(existing.note) }
    LiFormDialog(
        title = liTr(lang, "Edit person", "تعديل بيانات الشخص"),
        lang = lang, confirmLabel = S.t("save", lang),
        confirmEnabled = name.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            onSave(existing.copy(name = name.trim(), phone = phone.trim(), note = note.trim()))
        },
    ) {
        LiTextField(
            value = name, onValueChange = { name = it },
            label = liTr(lang, "Name", "الاسم"),
            isError = name.isBlank(),
            supporting = if (name.isBlank()) liTr(lang, "Name can't be empty.", "الاسم مينفعش يبقى فاضي.")
            else null,
        )
        LiTextField(
            value = phone, onValueChange = { phone = it },
            label = liTr(lang, "Phone (optional)", "رقم التليفون (اختياري)"),
            keyboardType = KeyboardType.Phone,
        )
        LiTextField(
            value = note, onValueChange = { note = it },
            label = liTr(lang, "Note (optional)", "ملحوظة (اختياري)"),
            singleLine = false,
        )
    }
}

// ---------------------------------------------------------------------------
// Installments: plan list
// ---------------------------------------------------------------------------

@Composable
fun InstallmentsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var selectedPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddPlan by remember { mutableStateOf(false) }
    val plan = data.installmentPlans.firstOrNull { it.id == selectedPlanId }

    BackHandler(enabled = plan != null) { selectedPlanId = null }

    if (plan != null) {
        LiPlanDetail(repo, data, plan, lang) { selectedPlanId = null }
    } else {
        val plans = data.installmentPlans
        val month = YearMonth.now()
        val dueThisMonth = InstallmentMath.dueBetweenCents(
            plans, month.atDay(1), month.atEndOfMonth(),
        )
        val overdue = InstallmentMath.overdueItems(plans)
        val overdueCents = overdue.sumOf { it.second.amountCents }
        val nextDue = plans
            .flatMap { p -> p.items.filter { !it.paid }.map { p to it } }
            .minByOrNull { it.second.dueEpochDay }
        val totalRemaining = plans.sumOf { InstallmentMath.remainingCents(it) }
        // Overdue plans first, then by next due date, completed last.
        val sortedPlans = plans.sortedWith(
            compareBy<InstallmentPlan> { InstallmentMath.isComplete(it) }
                .thenByDescending { p -> p.items.any { it.isOverdue() } }
                .thenBy { InstallmentMath.nextDue(it)?.dueEpochDay ?: Long.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )

        Column(Modifier.fillMaxSize()) {
            LoansHeader(
                liTr(lang, "Installments", "الأقساط"), lang, onBack,
                Icons.Filled.Add, liTr(lang, "Add installment plan", "ضيف خطة تقسيط"),
            ) { showAddPlan = true }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
            ) {
                if (plans.isNotEmpty()) {
                    item {
                        AppCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth()) {
                                LiSummaryStat(
                                    liTr(lang, "Due this month", "مستحق الشهر ده"),
                                    dueThisMonth, currency, lang,
                                    if (dueThisMonth > 0) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(Tokens.spaceL))
                                LiSummaryStat(
                                    liTr(lang, "Total remaining", "إجمالي المتبقي"),
                                    totalRemaining, currency, lang,
                                    if (totalRemaining > 0) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(Tokens.spaceM))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Spacer(Modifier.height(Tokens.spaceM))
                            if (nextDue != null) {
                                val (nextPlan, nextItem) = nextDue
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (nextItem.isOverdue()) Icons.Filled.Warning
                                        else Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = if (nextItem.isOverdue())
                                            MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            S.t("next_due", lang),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            nextPlan.title + " · " +
                                                dateLabel(nextItem.dueDate, lang) + " · " +
                                                liDueText(nextItem.dueDate, lang),
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    MoneyText(
                                        nextItem.amountCents, currency, lang,
                                        color = if (nextItem.isOverdue())
                                            MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Filled.CheckCircle, contentDescription = null,
                                        tint = incomeColor(), modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    Text(
                                        liTr(
                                            lang,
                                            "Nothing due — every plan is paid off.",
                                            "مفيش حاجة مستحقة — كل الخطط خلصت.",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            if (overdue.isNotEmpty()) {
                                Spacer(Modifier.height(Tokens.spaceM))
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(Tokens.radiusM))
                                        .background(MaterialTheme.colorScheme.errorContainer)
                                        .padding(
                                            horizontal = Tokens.spaceM,
                                            vertical = Tokens.spaceS,
                                        )
                                        .semantics {
                                            contentDescription = liTr(
                                                lang,
                                                "${overdue.size} overdue installments, " +
                                                    fmtMoney(overdueCents, currency, lang),
                                                "${overdue.size} أقساط متأخرة، " +
                                                    fmtMoney(overdueCents, currency, lang),
                                            )
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.Warning, contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(Tokens.spaceS))
                                    Text(
                                        liTr(
                                            lang,
                                            if (overdue.size == 1) "1 overdue installment"
                                            else "${overdue.size} overdue installments",
                                            if (overdue.size == 1) "قسط واحد متأخر"
                                            else "${overdue.size} أقساط متأخرة",
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    MoneyText(
                                        overdueCents, currency, lang,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                }
                            }
                        }
                    }
                }
                if (plans.isEmpty()) {
                    item {
                        EmptyState(
                            Icons.Filled.CreditCard,
                            liTr(lang, "No installment plans yet", "لسه مفيش أقساط"),
                            liTr(
                                lang,
                                "Bought something in installments? Add the plan and track every payment until it's done.",
                                "اشتريت حاجة بالتقسيط؟ ضيف الخطة وتابع كل قسط لحد ما تخلص.",
                            ),
                            liTr(lang, "Add installment plan", "ضيف خطة تقسيط"),
                        ) { showAddPlan = true }
                    }
                } else {
                    items(sortedPlans, key = { it.id }) { p ->
                        LiPlanRow(p, data, lang) { selectedPlanId = p.id }
                    }
                    item {
                        OutlinedButton(
                            onClick = { showAddPlan = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(liTr(lang, "Add installment plan", "ضيف خطة تقسيط"))
                        }
                    }
                }
            }
        }
    }

    if (showAddPlan) {
        LiPlanFormDialog(
            data = data, lang = lang, existing = null,
            onDismiss = { showAddPlan = false },
            onSave = { newPlan ->
                repo.addInstallmentPlan(newPlan)
                showAddPlan = false
                selectedPlanId = newPlan.id
            },
        )
    }
}

@Composable
private fun LiPlanRow(plan: InstallmentPlan, data: AppData, lang: String, onClick: () -> Unit) {
    val currency = data.settings.currency
    val paid = InstallmentMath.paidCents(plan)
    val total = plan.downPaymentCents + plan.items.sumOf { it.amountCents }
    val remaining = InstallmentMath.remainingCents(plan)
    val complete = InstallmentMath.isComplete(plan)
    val next = InstallmentMath.nextDue(plan)
    val overdueCount = plan.items.count { it.isOverdue() }
    val fraction = InstallmentMath.progress(plan)
    val category = data.category(plan.categoryId)

    AppCard(
        modifier = Modifier.fillMaxWidth()
            .alpha(if (complete) 0.65f else 1f)
            .semantics {
                contentDescription = plan.title + ", " +
                    liTr(lang, "remaining ", "المتبقي ") +
                    fmtMoney(remaining, currency, lang) +
                    if (overdueCount > 0) ", " + liTr(
                        lang, "$overdueCount overdue", "$overdueCount متأخر",
                    ) else ""
            },
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAvatar(
                category?.icon ?: "credit_card", category?.colorHex ?: "#553C9A",
                contentDescription = category?.name(lang),
            )
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(
                    plan.title, style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = listOf(plan.seller, category?.name(lang) ?: "")
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotBlank()) Text(
                    sub, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(Tokens.spaceS))
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(
                    remaining, currency, lang,
                    color = if (complete) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    if (complete) liTr(lang, "paid off", "خلصت")
                    else liTr(lang, "remaining", "المتبقي"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
            Spacer(Modifier.width(Tokens.spaceXs))
            Icon(
                Icons.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceM))
        LiProgress(fraction, overdueCount > 0)
        Spacer(Modifier.height(Tokens.spaceS))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                liTr(lang, "Paid ", "اتدفع ") + fmtMoney(paid, currency, lang) +
                    liTr(lang, " of ", " من ") + fmtMoney(total, currency, lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                liPercentText(fraction), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                complete -> {
                    Icon(
                        Icons.Filled.CheckCircle, contentDescription = null,
                        tint = incomeColor(), modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        liTr(lang, "All installments paid", "كل الأقساط اتدفعت"),
                        style = MaterialTheme.typography.bodySmall, color = incomeColor(),
                        modifier = Modifier.weight(1f),
                    )
                }
                next != null -> {
                    Icon(
                        if (next.isOverdue()) Icons.Filled.Warning else Icons.Filled.Schedule,
                        contentDescription = null,
                        tint = if (next.isOverdue()) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        liTr(lang, "Next ", "الجاي ") +
                            fmtMoney(next.amountCents, currency, lang) + " · " +
                            dateLabel(next.dueDate, lang) + " · " +
                            liDueText(next.dueDate, lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (next.isOverdue()) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (overdueCount > 0) LiBadge(
                        liTr(lang, "$overdueCount overdue", "$overdueCount متأخر"),
                        MaterialTheme.colorScheme.errorContainer,
                        MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Installments: plan detail
// ---------------------------------------------------------------------------

@Composable
private fun LiPlanDetail(
    repo: Repository, data: AppData, plan: InstallmentPlan, lang: String, onBack: () -> Unit,
) {
    val currency = data.settings.currency
    val paid = InstallmentMath.paidCents(plan)
    val remaining = InstallmentMath.remainingCents(plan)
    val complete = InstallmentMath.isComplete(plan)
    val next = InstallmentMath.nextDue(plan)
    val fraction = InstallmentMath.progress(plan)
    val category = data.category(plan.categoryId)

    var payItemId by remember { mutableStateOf<String?>(null) }
    var undoItemId by remember { mutableStateOf<String?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        LoansHeader(
            plan.title, lang, onBack,
            Icons.Filled.Edit, liTr(lang, "Edit plan", "تعديل الخطة"),
        ) { showEdit = true }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconAvatar(
                            category?.icon ?: "credit_card", category?.colorHex ?: "#553C9A",
                            size = 56, contentDescription = category?.name(lang),
                        )
                        Spacer(Modifier.width(Tokens.spaceM))
                        Column(Modifier.weight(1f)) {
                            Text(
                                plan.title, style = MaterialTheme.typography.titleLarge,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOf(
                                plan.seller, category?.name(lang) ?: "",
                                liAccountName(data, plan.accountId, lang),
                            ).filter { it.isNotBlank() }.joinToString(" · ")
                            if (sub.isNotBlank()) Text(
                                sub, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${plan.count} × " +
                                    fmtMoney(plan.installmentCents, currency, lang) + " · " +
                                    if (plan.intervalDays > 0) liTr(
                                        lang, "every ${plan.intervalDays} days",
                                        "كل ${plan.intervalDays} يوم",
                                    ) else liTr(lang, "monthly", "شهري"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceL))
                    LiProgress(fraction, plan.items.any { it.isOverdue() })
                    Spacer(Modifier.height(Tokens.spaceS))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            liTr(lang, "Paid ", "اتدفع ") + fmtMoney(paid, currency, lang),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            liPercentText(fraction),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(Tokens.spaceM))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Tokens.spaceS))
                    LiMoneyRow(
                        liTr(lang, "Total price", "السعر الكلي"),
                        plan.totalCents, currency, lang,
                    )
                    LiMoneyRow(
                        liTr(lang, "Down payment", "المقدم"),
                        plan.downPaymentCents, currency, lang,
                    )
                    LiMoneyRow(
                        liTr(lang, "Financed", "اللي اتقسط"),
                        plan.financedCents, currency, lang,
                    )
                    LiMoneyRow(
                        liTr(lang, "Paid so far", "اللي اتدفع لحد دلوقتي"),
                        paid, currency, lang, color = incomeColor(),
                    )
                    LiMoneyRow(
                        liTr(lang, "Remaining", "المتبقي"),
                        remaining, currency, lang, emphasised = true,
                    )
                    if (!complete) LiMoneyRow(
                        liTr(lang, "Pay off early today", "السداد المبكر النهاردة"),
                        remaining, currency, lang,
                    )
                    if (plan.feesNote.isNotBlank()) {
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(
                            liTr(lang, "Fees: ", "الرسوم: ") + plan.feesNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (plan.note.isNotBlank()) {
                        Spacer(Modifier.height(Tokens.spaceXs))
                        Text(
                            plan.note, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (complete) {
                        Spacer(Modifier.height(Tokens.spaceM))
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(Tokens.radiusM))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = Tokens.spaceM, vertical = Tokens.spaceS),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(Tokens.spaceS))
                            Text(
                                liTr(
                                    lang, "Plan complete — everything is paid.",
                                    "الخطة خلصت — كل حاجة اتدفعت.",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            item { SectionHeader(liTr(lang, "Schedule", "جدول الأقساط")) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    plan.items.sortedBy { it.index }.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        LiScheduleRow(
                            item = item, plan = plan, data = data, lang = lang,
                            isNext = next?.id == item.id,
                            onPay = { payItemId = item.id },
                            onUndo = { undoItemId = item.id },
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                    OutlinedButton(
                        onClick = { showEdit = true },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Spacer(Modifier.width(Tokens.spaceS))
                        Text(liTr(lang, "Edit plan", "تعديل الخطة"), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(
                            Icons.Filled.Delete, contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(Tokens.spaceS))
                        Text(
                            liTr(lang, "Delete plan", "حذف الخطة"),
                            color = MaterialTheme.colorScheme.error, maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    payItemId?.let { id ->
        plan.items.firstOrNull { it.id == id }?.let { item ->
            key(item.id) {
                LiPayInstallmentDialog(
                    plan = plan, item = item, data = data, lang = lang,
                    onDismiss = { payItemId = null },
                    onPay = { accountId, dateEpochDay, amountCents ->
                        repo.payInstallment(plan.id, item.id, accountId, dateEpochDay, amountCents)
                        payItemId = null
                    },
                )
            }
        }
    }
    undoItemId?.let { id ->
        val item = plan.items.firstOrNull { it.id == id }
        LiConfirmDialog(
            title = liTr(
                lang,
                "Undo payment for installment ${item?.index ?: ""}?",
                "التراجع عن دفع القسط ${item?.index ?: ""}؟",
            ),
            body = liTr(
                lang,
                "The installment will be open again and its payment transaction removed, so the account balance is corrected.",
                "القسط هيرجع مفتوح وحركة الدفع هتتمسح، فرصيد الحساب هيتصحح.",
            ),
            lang = lang, confirmLabel = S.t("undo", lang),
            onDismiss = { undoItemId = null },
            onConfirm = {
                repo.unpayInstallment(plan.id, id)
                undoItemId = null
            },
        )
    }
    if (showEdit) {
        key(plan.id) {
            LiPlanFormDialog(
                data = data, lang = lang, existing = plan,
                onDismiss = { showEdit = false },
                onSave = { edited ->
                    repo.updateInstallmentPlan(edited)
                    showEdit = false
                },
            )
        }
    }
    if (confirmDelete) {
        LiConfirmDialog(
            title = liTr(lang, "Delete this plan?", "حذف الخطة دي؟"),
            body = liTr(
                lang,
                "The plan and its transactions — the down payment and every paid installment — will be removed, and your account balances corrected.",
                "الخطة وحركاتها — المقدم وكل قسط اتدفع — هتتمسح، وأرصدة حساباتك هتتصحح.",
            ),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                repo.deleteInstallmentPlan(plan.id)
                onBack()
            },
        )
    }
}

@Composable
private fun LiScheduleRow(
    item: InstallmentItem, plan: InstallmentPlan, data: AppData, lang: String,
    isNext: Boolean, onPay: () -> Unit, onUndo: () -> Unit,
) {
    val currency = data.settings.currency
    val overdue = item.isOverdue()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .alpha(if (item.paid) 0.75f else 1f)
            .padding(vertical = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(
                    when {
                        item.paid -> incomeColor().copy(alpha = 0.14f)
                        overdue -> MaterialTheme.colorScheme.errorContainer
                        isNext -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                )
                .semantics {
                    contentDescription = liTr(
                        lang, "Installment ${item.index} of ${plan.count}",
                        "القسط ${item.index} من ${plan.count}",
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (item.paid) {
                Icon(
                    Icons.Filled.Check, contentDescription = null, tint = incomeColor(),
                    modifier = Modifier.size(22.dp),
                )
            } else {
                Text(
                    item.index.toString(), style = MaterialTheme.typography.titleSmall,
                    color = when {
                        overdue -> MaterialTheme.colorScheme.onErrorContainer
                        isNext -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    dateLabel(item.dueDate, lang),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isNext && !item.paid) FontWeight.SemiBold
                    else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isNext && !item.paid) {
                    Spacer(Modifier.width(Tokens.spaceS))
                    LiBadge(
                        liTr(lang, "Next", "الجاي"),
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                } else if (overdue) {
                    Spacer(Modifier.width(Tokens.spaceS))
                    LiOverdueBadge(lang)
                }
            }
            Text(
                when {
                    item.paid -> liTr(lang, "Paid ", "اتدفع ") +
                        dateLabel(LocalDate.ofEpochDay(item.paidEpochDay ?: item.dueEpochDay), lang) +
                        " · " + liAccountName(data, item.paidAccountId, lang)
                    else -> liDueText(item.dueDate, lang)
                },
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    item.paid -> incomeColor()
                    overdue -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(Tokens.spaceS))
        MoneyText(
            if (item.paid) item.paidAmountCents ?: item.amountCents else item.amountCents,
            currency, lang,
            color = when {
                item.paid -> MaterialTheme.colorScheme.onSurfaceVariant
                overdue -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        Spacer(Modifier.width(Tokens.spaceS))
        if (item.paid) {
            IconButton(onClick = onUndo, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.Undo,
                    contentDescription = liTr(
                        lang,
                        "Undo payment for installment ${item.index}",
                        "التراجع عن دفع القسط ${item.index}",
                    ),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Button(
                onClick = onPay, modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = Tokens.spaceM),
            ) {
                Text(liTr(lang, "Pay", "ادفع"), maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Installments: dialogs
// ---------------------------------------------------------------------------

/**
 * Schedule from [InstallmentMath.schedule], adjusted so every installment is
 * the entered amount and the last one absorbs the difference to the financed
 * total. Caller guarantees the last amount is positive.
 */
private fun liBuildItems(
    financedCents: Long, count: Int, installmentCents: Long,
    firstDue: LocalDate, intervalDays: Int,
): List<InstallmentItem> {
    val base = InstallmentMath.schedule(financedCents, count, firstDue, intervalDays)
    val lastCents = financedCents - installmentCents * (count - 1)
    return base.map { item ->
        item.copy(amountCents = if (item.index < count) installmentCents else lastCents)
    }
}

@Composable
private fun LiPlanFormDialog(
    data: AppData, lang: String, existing: InstallmentPlan?,
    onDismiss: () -> Unit, onSave: (InstallmentPlan) -> Unit,
) {
    val currency = data.settings.currency
    // Once money has moved, the schedule is history: metadata only.
    val scheduleLocked = existing?.items?.any { it.paid } == true

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var seller by remember { mutableStateOf(existing?.seller ?: "") }
    var totalText by remember { mutableStateOf(liCentsInput(existing?.totalCents ?: 0)) }
    var downText by remember { mutableStateOf(liCentsInput(existing?.downPaymentCents ?: 0)) }
    var countText by remember { mutableStateOf(existing?.count?.toString() ?: "12") }
    var installmentText by remember {
        mutableStateOf(liCentsInput(existing?.installmentCents ?: 0))
    }
    var installmentEdited by remember { mutableStateOf(existing != null) }
    var firstDueEpochDay by remember {
        mutableStateOf(
            existing?.startEpochDay ?: LocalDate.now().plusMonths(1).toEpochDay()
        )
    }
    var intervalMode by remember {
        mutableStateOf(if ((existing?.intervalDays ?: 0) > 0) "days" else "monthly")
    }
    var intervalDaysText by remember {
        mutableStateOf(
            if ((existing?.intervalDays ?: 0) > 0) existing!!.intervalDays.toString() else "30"
        )
    }
    var accountId by remember { mutableStateOf(liDefaultAccountId(data, existing?.accountId)) }
    var categoryId by remember { mutableStateOf(liDefaultCategoryId(data, existing?.categoryId)) }
    var feesNote by remember { mutableStateOf(existing?.feesNote ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }

    val totalCents = liParseCents(totalText)
    val downCents = if (downText.isBlank()) 0L else liParseCents(downText)
    val count = liParseCount(countText)
    val financedCents = if (totalCents != null && downCents != null) totalCents - downCents else null
    val intervalDays = if (intervalMode == "monthly") 0 else liParseCount(intervalDaysText) ?: -1
    val countValid = count != null && count in 1..120
    val intervalValid = intervalMode == "monthly" || intervalDays in 1..365

    // Auto-suggest the installment from financed / count until the user edits it.
    LaunchedEffect(financedCents, count, scheduleLocked) {
        if (!installmentEdited && !scheduleLocked && financedCents != null &&
            financedCents > 0 && countValid
        ) {
            installmentText = liCentsInput(
                InstallmentMath.suggestedInstallmentCents(financedCents, count!!)
            )
        }
    }

    val installmentCents = liParseCents(installmentText)
    val lastCents = if (financedCents != null && installmentCents != null && count != null) {
        financedCents - installmentCents * (count - 1)
    } else null

    val numbersValid = totalCents != null && totalCents > 0 &&
        downCents != null && downCents >= 0 && downCents < totalCents &&
        countValid && installmentCents != null && installmentCents > 0 &&
        lastCents != null && lastCents > 0 && intervalValid
    val confirmEnabled = title.isNotBlank() && (scheduleLocked || numbersValid)

    val errors = buildList {
        if (!scheduleLocked) {
            if (totalText.isNotBlank() && (totalCents == null || totalCents <= 0)) add(
                liTr(lang, "Enter a total price above zero.", "دخّل سعر كلي أكبر من صفر.")
            )
            if (downText.isNotBlank() && (downCents == null || downCents < 0)) add(
                liTr(lang, "The down payment can't be negative.", "المقدم مينفعش يبقى بالسالب.")
            )
            if (totalCents != null && totalCents > 0 && downCents != null &&
                downCents >= totalCents
            ) add(
                liTr(
                    lang,
                    "The down payment must be less than the total price — otherwise there's nothing to finance.",
                    "المقدم لازم يبقى أقل من السعر الكلي — وإلا مفيش حاجة تتقسط.",
                )
            )
            if (countText.isNotBlank() && !countValid) add(
                liTr(
                    lang, "Number of installments must be between 1 and 120.",
                    "عدد الأقساط لازم يبقى بين 1 و120.",
                )
            )
            if (installmentText.isNotBlank() &&
                (installmentCents == null || installmentCents <= 0)
            ) add(
                liTr(lang, "Enter an installment amount above zero.", "دخّل قيمة قسط أكبر من صفر.")
            )
            if (financedCents != null && financedCents > 0 && countValid &&
                installmentCents != null && installmentCents > 0 &&
                lastCents != null && lastCents <= 0
            ) add(
                liTr(
                    lang,
                    "That installment is too big for the financed amount — the last one would be zero or less. Lower it or add more installments.",
                    "قيمة القسط كبيرة على المبلغ اللي هيتقسط — آخر قسط هيبقى صفر أو أقل. قلّل قيمة القسط أو زوّد عدد الأقساط.",
                )
            )
            if (intervalMode == "days" && intervalDaysText.isNotBlank() && !intervalValid) add(
                liTr(
                    lang, "Days between installments must be between 1 and 365.",
                    "الأيام بين كل قسط والتاني لازم تبقى بين 1 و365.",
                )
            )
        }
    }

    LiFormDialog(
        title = if (existing != null) liTr(lang, "Edit plan", "تعديل الخطة")
        else liTr(lang, "New installment plan", "خطة تقسيط جديدة"),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = confirmEnabled,
        onDismiss = onDismiss,
        onConfirm = {
            if (existing != null && scheduleLocked) {
                onSave(
                    existing.copy(
                        title = title.trim(), seller = seller.trim(),
                        accountId = accountId, categoryId = categoryId,
                        feesNote = feesNote.trim(), note = note.trim(),
                    )
                )
                return@LiFormDialog
            }
            val total = totalCents ?: return@LiFormDialog
            val down = downCents ?: return@LiFormDialog
            val n = count ?: return@LiFormDialog
            val financed = total - down
            // A single installment is the financed amount itself.
            val installment = if (n == 1) financed else installmentCents ?: return@LiFormDialog
            val items = liBuildItems(
                financed, n, installment,
                LocalDate.ofEpochDay(firstDueEpochDay), intervalDays,
            )
            onSave(
                if (existing != null) existing.copy(
                    title = title.trim(), seller = seller.trim(),
                    totalCents = total, downPaymentCents = down,
                    installmentCents = installment, count = n,
                    startEpochDay = firstDueEpochDay, intervalDays = intervalDays,
                    accountId = accountId, categoryId = categoryId,
                    feesNote = feesNote.trim(), note = note.trim(), items = items,
                ) else InstallmentPlan(
                    title = title.trim(), seller = seller.trim(),
                    totalCents = total, downPaymentCents = down,
                    installmentCents = installment, count = n,
                    startEpochDay = firstDueEpochDay, intervalDays = intervalDays,
                    accountId = accountId, categoryId = categoryId,
                    feesNote = feesNote.trim(), note = note.trim(), items = items,
                )
            )
        },
    ) {
        LiTextField(
            value = title, onValueChange = { title = it },
            label = liTr(lang, "What did you buy?", "اشتريت إيه؟"),
            hint = liTr(lang, "e.g. Phone, fridge, laptop", "مثال: موبايل، تلاجة، لابتوب"),
        )
        LiTextField(
            value = seller, onValueChange = { seller = it },
            label = liTr(lang, "Seller / store (optional)", "المحل أو البائع (اختياري)"),
        )
        LiAmountField(
            value = totalText, onValueChange = { totalText = it },
            label = liTr(lang, "Total price", "السعر الكلي"), currency = currency,
            enabled = !scheduleLocked,
        )
        LiAmountField(
            value = downText, onValueChange = { downText = it },
            label = liTr(lang, "Down payment", "المقدم"), currency = currency,
            enabled = !scheduleLocked,
            supporting = if (!scheduleLocked) liTr(
                lang,
                "Paid up front. Leave empty if there was none.",
                "اتدفع في الأول. سيبه فاضي لو مفيش مقدم.",
            ) else null,
        )
        LiTextField(
            value = countText,
            onValueChange = { v ->
                countText = v.filter { it.isDigit() || it in "٠١٢٣٤٥٦٧٨٩" }
            },
            label = liTr(lang, "Number of installments", "عدد الأقساط"),
            enabled = !scheduleLocked, keyboardType = KeyboardType.Number,
        )
        LiAmountField(
            value = installmentText,
            onValueChange = { installmentText = it; installmentEdited = true },
            label = liTr(lang, "Installment amount", "قيمة القسط"), currency = currency,
            enabled = !scheduleLocked,
        )
        if (installmentEdited && !scheduleLocked && financedCents != null &&
            financedCents > 0 && countValid
        ) {
            val suggested = InstallmentMath.suggestedInstallmentCents(financedCents, count!!)
            TextButton(
                onClick = {
                    installmentEdited = false
                    installmentText = liCentsInput(suggested)
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(
                    liTr(
                        lang,
                        "Use suggested amount (${fmtMoney(suggested, currency, lang)})",
                        "استخدم القيمة المقترحة (${fmtMoney(suggested, currency, lang)})",
                    )
                )
            }
        }
        if (scheduleLocked) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(Tokens.radiusM))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = Tokens.spaceM, vertical = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.EventRepeat, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    liTr(
                        lang,
                        "Some installments are already paid, so the schedule is locked. You can still change the title, seller, category and account.",
                        "فيه أقساط اتدفعت خلاص، فجدول السداد مقفول. تقدر تعدّل الاسم والمحل والفئة والحساب بس.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
        } else if (financedCents != null && financedCents > 0 && countValid &&
            installmentCents != null && installmentCents > 0 &&
            lastCents != null && lastCents > 0 && intervalValid
        ) {
            val firstDue = LocalDate.ofEpochDay(firstDueEpochDay)
            val lastDate = if (intervalDays > 0) {
                firstDue.plusDays(intervalDays.toLong() * (count!! - 1))
            } else {
                firstDue.plusMonths((count!! - 1).toLong())
            }
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(Tokens.radiusM))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = Tokens.spaceM, vertical = Tokens.spaceS),
            ) {
                Text(
                    liTr(lang, "Financed ", "اللي هيتقسط ") +
                        fmtMoney(financedCents, currency, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    if (lastCents == installmentCents) {
                        "$count × ${fmtMoney(installmentCents, currency, lang)} · " +
                            liTr(lang, "last on ", "آخر قسط يوم ") +
                            dateLabel(lastDate, lang)
                    } else {
                        "$count × ${fmtMoney(installmentCents, currency, lang)} · " +
                            liTr(lang, "last ", "آخر قسط ") +
                            fmtMoney(lastCents, currency, lang) +
                            liTr(lang, " on ", " يوم ") + dateLabel(lastDate, lang)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        LiDateField(
            label = liTr(lang, "First installment due", "أول قسط يستحق"),
            epochDay = firstDueEpochDay, lang = lang, optional = false,
            enabled = !scheduleLocked,
        ) { picked -> if (picked != null) firstDueEpochDay = picked }
        if (scheduleLocked) {
            LiTextField(
                value = if (intervalMode == "days") liTr(
                    lang, "Every $intervalDaysText days", "كل $intervalDaysText يوم",
                ) else liTr(lang, "Monthly", "شهري"),
                onValueChange = {}, label = liTr(lang, "Frequency", "التكرار"),
                enabled = false,
            )
        } else {
            SegmentedChoice(
                listOf(
                    "monthly" to liTr(lang, "Monthly", "شهري"),
                    "days" to liTr(lang, "Every N days", "كل كام يوم"),
                ),
                intervalMode, { intervalMode = it }, Modifier.fillMaxWidth(),
            )
            if (intervalMode == "days") {
                LiTextField(
                    value = intervalDaysText,
                    onValueChange = { v ->
                        intervalDaysText = v.filter { it.isDigit() || it in "٠١٢٣٤٥٦٧٨٩" }
                    },
                    label = liTr(
                        lang, "Days between installments", "الأيام بين كل قسط والتاني",
                    ),
                    keyboardType = KeyboardType.Number,
                )
            }
        }
        LiDropdownField(
            label = liTr(lang, "Default account", "الحساب الافتراضي"),
            options = liAccountOptions(data, lang, accountId),
            selected = accountId, onSelect = { accountId = it },
            modifier = Modifier.fillMaxWidth(),
        )
        LiDropdownField(
            label = S.t("category", lang),
            options = liCategoryOptions(data, lang, categoryId),
            selected = categoryId, onSelect = { categoryId = it },
            modifier = Modifier.fillMaxWidth(),
        )
        LiTextField(
            value = feesNote, onValueChange = { feesNote = it },
            label = liTr(lang, "Fees note (optional)", "ملحوظة الرسوم (اختياري)"),
            hint = liTr(lang, "e.g. 1% admin fee, insurance", "مثال: رسوم إدارية 1%، تأمين"),
        )
        LiTextField(
            value = note, onValueChange = { note = it },
            label = liTr(lang, "Note (optional)", "ملحوظة (اختياري)"),
            singleLine = false,
        )
        errors.forEach { LiFormError(it) }
    }
}

@Composable
private fun LiPayInstallmentDialog(
    plan: InstallmentPlan, item: InstallmentItem, data: AppData, lang: String,
    onDismiss: () -> Unit, onPay: (String, Long, Long) -> Unit,
) {
    val currency = data.settings.currency
    var amountText by remember { mutableStateOf(liCentsInput(item.amountCents)) }
    var accountId by remember { mutableStateOf(liDefaultAccountId(data, plan.accountId)) }
    var dateEpochDay by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    val amountCents = liParseCents(amountText)
    val amountOk = amountCents != null && amountCents > 0

    LiFormDialog(
        title = liTr(
            lang,
            "Pay installment ${item.index} of ${plan.count}",
            "دفع القسط ${item.index} من ${plan.count}",
        ),
        lang = lang, confirmLabel = liTr(lang, "Pay", "ادفع"), confirmEnabled = amountOk,
        onDismiss = onDismiss,
        onConfirm = {
            val cents = amountCents ?: return@LiFormDialog
            onPay(accountId, dateEpochDay, cents)
        },
    ) {
        Text(
            plan.title + " · " + liTr(lang, "due ", "الاستحقاق ") +
                dateLabel(item.dueDate, lang) + " · " + liDueText(item.dueDate, lang),
            style = MaterialTheme.typography.bodyMedium,
            color = if (item.isOverdue()) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LiAmountField(
            value = amountText, onValueChange = { amountText = it },
            label = S.t("amount", lang), currency = currency,
            isError = amountText.isNotBlank() && !amountOk,
            supporting = when {
                amountText.isNotBlank() && !amountOk ->
                    liTr(lang, "Enter an amount above zero.", "دخّل مبلغ أكبر من صفر.")
                amountCents != null && amountCents != item.amountCents ->
                    liTr(
                        lang,
                        "Scheduled amount is ${fmtMoney(item.amountCents, currency, lang)}. Paying a different amount still closes this installment.",
                        "المبلغ المجدول ${fmtMoney(item.amountCents, currency, lang)}. لو دفعت مبلغ مختلف، القسط ده هيتقفل برضه.",
                    )
                else -> null
            },
        )
        LiDropdownField(
            label = liTr(lang, "Pay from account", "ادفع من حساب"),
            options = liAccountOptions(data, lang, accountId),
            selected = accountId, onSelect = { accountId = it },
            modifier = Modifier.fillMaxWidth(),
        )
        LiDateField(
            label = liTr(lang, "Payment date", "تاريخ الدفع"),
            epochDay = dateEpochDay, lang = lang, optional = false,
        ) { picked -> if (picked != null) dateEpochDay = picked }
    }
}
