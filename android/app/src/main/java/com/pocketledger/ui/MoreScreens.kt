package com.pocketledger.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.provider.Telephony
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.pocketledger.data.Account
import com.pocketledger.data.AppData
import com.pocketledger.data.Category
import com.pocketledger.data.Categorizer
import com.pocketledger.data.Debt
import com.pocketledger.data.Goal
import com.pocketledger.data.ParsedSms
import com.pocketledger.data.Recurring
import com.pocketledger.data.Repository
import com.pocketledger.data.Reports
import com.pocketledger.data.SmsParser
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

// ---------------------------------------------------------------------------
// Shared helpers (file-private; other ui files have their own)
// ---------------------------------------------------------------------------

private fun tr(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

private fun toast(ctx: Context, msg: String) =
    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

/** Parse a user-typed amount ("1,250.50", Arabic digits ok) into cents. */
private fun parseAmountCents(raw: String): Long? {
    val normalized = Categorizer.normalize(raw)
        .replace(",", "").replace(" ", "").replace("٬", "").replace("٫", ".")
    val v = normalized.toDoubleOrNull() ?: return null
    if (!v.isFinite()) return null
    return (v * 100).roundToLong()
}

private fun centsToInput(cents: Long): String = when {
    cents == 0L -> ""
    cents % 100L == 0L -> (cents / 100).toString()
    else -> String.format(Locale.US, "%.2f", cents / 100.0)
}

private fun accountTypeLabel(type: String, lang: String): String = when (type) {
    "cash" -> tr(lang, "Cash", "كاش")
    "bank" -> tr(lang, "Bank account", "حساب بنكي")
    "card" -> tr(lang, "Card", "كارت")
    "wallet" -> tr(lang, "Mobile wallet", "محفظة موبايل")
    "savings" -> tr(lang, "Savings", "توفير")
    else -> tr(lang, "Other", "أخرى")
}

private fun frequencyLabel(freq: String, lang: String): String = when (freq) {
    "daily" -> S.t("daily", lang)
    "weekly" -> S.t("weekly", lang)
    "yearly" -> S.t("yearly", lang)
    else -> S.t("monthly", lang)
}

@Composable
private fun SubHeader(
    title: String, lang: String, onBack: (() -> Unit)? = null,
    actionIcon: ImageVector? = null, actionDesc: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceS, vertical = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = S.t("back", lang))
            }
        } else Spacer(Modifier.width(Tokens.spaceS))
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
private fun NavRow(
    icon: ImageVector, colorHex: String, title: String, subtitle: String,
    showChevron: Boolean = true, titleColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick)
            .padding(vertical = Tokens.spaceS)
            .semantics { contentDescription = "$title. $subtitle" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(parseColor(colorHex).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = parseColor(colorHex), modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = titleColor)
            if (subtitle.isNotBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (showChevron) Icon(
            Icons.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FormDialog(
    title: String, lang: String, confirmLabel: String, confirmEnabled: Boolean,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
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
private fun ConfirmDialog(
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
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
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
private fun AmountField(
    value: String, onValueChange: (String) -> Unit, label: String, currency: String,
    modifier: Modifier = Modifier, isError: Boolean = false, supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> onValueChange(v.filter { it.isDigit() || it in ".,-" || it in "٠١٢٣٤٥٦٧٨٩" }) },
        label = { Text(label) },
        suffix = { Text(currency, style = MaterialTheme.typography.labelLarge) },
        singleLine = true, isError = isError,
        supportingText = supporting?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun PlainField(
    value: String, onValueChange: (String) -> Unit, label: String,
    modifier: Modifier = Modifier, hint: String? = null,
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) },
        placeholder = hint?.let { { Text(it) } }, singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DropdownField(
    label: String, options: List<Pair<String, String>>, selected: String,
    onSelect: (String) -> Unit, modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second ?: "",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IconPicker(selected: String, colorHex: String, lang: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        Text(tr(lang, "Icon", "الأيقونة"), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            iconChoices.forEach { keyName ->
                val isSel = keyName == selected
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(
                            if (isSel) parseColor(colorHex).copy(alpha = 0.18f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .then(
                            if (isSel) Modifier.border(2.dp, parseColor(colorHex), CircleShape)
                            else Modifier
                        )
                        .clickable { onSelect(keyName) }
                        .semantics { contentDescription = keyName },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        iconFor(keyName), contentDescription = null,
                        tint = if (isSel) parseColor(colorHex) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(selected: String, lang: String, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
        Text(tr(lang, "Colour", "اللون"), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            colorChoices.forEach { hex ->
                val isSel = hex.equals(selected, ignoreCase = true)
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable { onSelect(hex) }
                        .semantics { contentDescription = hex },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(34.dp).clip(CircleShape).background(parseColor(hex))
                            .then(
                                if (isSel) Modifier.border(
                                    2.dp, MaterialTheme.colorScheme.onSurface, CircleShape
                                ) else Modifier
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSel) Icon(
                            Icons.Filled.Check, contentDescription = null,
                            tint = Color.White, modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!checked) }
            .semantics { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) Text(
                subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    label: String, epochDay: Long?, lang: String, optional: Boolean,
    onPick: (Long?) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceXs)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Tokens.spaceS))
                Text(
                    epochDay?.let { dateLabel(LocalDate.ofEpochDay(it), lang) }
                        ?: tr(lang, "Pick a date", "اختار تاريخ"),
                )
            }
            if (optional && epochDay != null) {
                IconButton(onClick = { onPick(null) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = tr(lang, "Clear date", "مسح التاريخ"))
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
private fun DeleteRow(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.width(Tokens.spaceS))
        Text(label, color = MaterialTheme.colorScheme.error)
    }
}

// ---------------------------------------------------------------------------
// More hub + internal navigation
// ---------------------------------------------------------------------------

private enum class MoreDest { HUB, ACCOUNTS, CATEGORIES, BUDGETS, RECURRING, GOALS, DEBTS, SMS, SETTINGS }

@Composable
fun MoreScreen(repo: Repository, lang: String) {
    var destName by rememberSaveable { mutableStateOf(MoreDest.HUB.name) }
    val dest = runCatching { MoreDest.valueOf(destName) }.getOrDefault(MoreDest.HUB)
    fun go(d: MoreDest) { destName = d.name }
    BackHandler(enabled = dest != MoreDest.HUB) { go(MoreDest.HUB) }

    when (dest) {
        MoreDest.HUB -> MoreHub(repo, lang, ::go)
        MoreDest.ACCOUNTS -> AccountsScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.CATEGORIES -> CategoriesScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.BUDGETS -> BudgetsScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.RECURRING -> RecurringScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.GOALS -> GoalsScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.DEBTS -> DebtsScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.SMS -> SmsImportScreen(repo, lang) { go(MoreDest.HUB) }
        MoreDest.SETTINGS -> SettingsScreen(repo, lang) { go(MoreDest.HUB) }
    }
}

@Composable
private fun MoreHub(repo: Repository, lang: String, go: (MoreDest) -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val activeAccounts = data.accounts.count { !it.archived }
    val activeRecurring = data.recurring.count { it.active }
    val unsettledDebts = data.debts.filter { !it.settled }
    val iOwe = unsettledDebts.filter { it.direction == "i_owe" }.sumOf { it.amountCents }
    val owedToMe = unsettledDebts.filter { it.direction == "owed_to_me" }.sumOf { it.amountCents }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = Tokens.spaceS),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    S.t("more", lang), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { go(MoreDest.SETTINGS) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Settings, contentDescription = S.t("settings", lang))
                }
            }
        }
        if (data.settings.sampleData) item {
            Card(
                shape = RoundedCornerShape(Tokens.radiusL),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        S.t("sample_banner", lang), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { repo.clearSampleData() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(S.t("remove_sample", lang))
                    }
                }
            }
        }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                NavRow(
                    Icons.Filled.AccountBalanceWallet, "#276749", S.t("accounts", lang),
                    "$activeAccounts · ${S.t("total_balance", lang)} " +
                        fmtMoney(Reports.totalBalance(data), currency, lang),
                ) { go(MoreDest.ACCOUNTS) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    Icons.Filled.Category, "#2B6CB0", S.t("categories", lang),
                    tr(lang, "${data.categories.count { !it.archived }} in use",
                        "${data.categories.count { !it.archived }} قيد الاستخدام"),
                ) { go(MoreDest.CATEGORIES) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    Icons.Filled.PieChart, "#B7791F", S.t("budgets", lang),
                    if (data.budgets.isEmpty()) S.t("no_budget", lang)
                    else tr(lang, "${data.budgets.size} set for this month",
                        "${data.budgets.size} محددة للشهر ده"),
                ) { go(MoreDest.BUDGETS) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    Icons.Filled.EventRepeat, "#553C9A", S.t("recurring", lang),
                    if (data.recurring.isEmpty()) tr(lang, "Salary, rent, subscriptions", "مرتب، إيجار، اشتراكات")
                    else tr(lang, "$activeRecurring active", "$activeRecurring شغال"),
                ) { go(MoreDest.RECURRING) }
            }
        }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                NavRow(
                    Icons.Filled.Savings, "#2C7A7B", S.t("goals", lang),
                    if (data.goals.isEmpty()) S.t("goals_empty", lang)
                    else tr(lang, "${data.goals.size} goals · saved ", "${data.goals.size} أهداف · اتوفّر ") +
                        fmtMoney(data.goals.sumOf { it.savedCents }, currency, lang),
                ) { go(MoreDest.GOALS) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    Icons.Filled.Handshake, "#C05621", S.t("debts", lang),
                    if (unsettledDebts.isEmpty()) S.t("debts_empty", lang)
                    else "${S.t("i_owe", lang)} ${fmtMoney(iOwe, currency, lang)} · " +
                        "${S.t("owed_to_me", lang)} ${fmtMoney(owedToMe, currency, lang)}",
                ) { go(MoreDest.DEBTS) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                NavRow(
                    Icons.Filled.Sms, "#3C4A8A", S.t("sms_import", lang),
                    tr(lang, "Bank messages, reviewed by you first", "رسائل البنك، بتراجعها انت الأول"),
                ) { go(MoreDest.SMS) }
            }
        }
        item {
            AppCard(Modifier.fillMaxWidth()) {
                NavRow(
                    Icons.Filled.Settings, "#4A5568", S.t("settings", lang),
                    "${data.settings.currency} · " + when (data.settings.theme) {
                        "light" -> S.t("light", lang); "dark" -> S.t("dark", lang)
                        else -> S.t("system", lang)
                    } + " · " + when (data.settings.language) {
                        "ar" -> S.t("arabic", lang); "en" -> S.t("english", lang)
                        else -> S.t("system", lang)
                    },
                ) { go(MoreDest.SETTINGS) }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Accounts
// ---------------------------------------------------------------------------

@Composable
private fun AccountsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Account?>(null) }
    val sorted = data.accounts.sortedWith(compareBy<Account> { it.sortOrder }.thenBy { it.name })
    val active = sorted.filter { !it.archived }
    val archived = sorted.filter { it.archived }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("accounts", lang), lang, onBack, Icons.Filled.Add, S.t("new_account", lang)) {
            editing = null; showDialog = true
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Text(
                        S.t("total_balance", lang), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.spaceXs))
                    MoneyText(
                        Reports.totalBalance(data), currency, lang,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        tr(lang, "Across ${active.size} active accounts", "على ${active.size} حسابات شغالة"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (active.isEmpty()) item {
                EmptyState(
                    Icons.Filled.AccountBalanceWallet, S.t("accounts", lang),
                    S.t("accounts_empty", lang), S.t("new_account", lang),
                ) { editing = null; showDialog = true }
            } else item {
                AppCard(Modifier.fillMaxWidth()) {
                    active.forEachIndexed { i, acc ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        AccountRow(acc, data, lang) { editing = acc; showDialog = true }
                    }
                }
            }
            if (archived.isNotEmpty()) {
                item { SectionHeader(S.t("archived", lang)) }
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        archived.forEachIndexed { i, acc ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(Modifier.alpha(0.65f)) {
                                AccountRow(acc, data, lang) { editing = acc; showDialog = true }
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { editing = null; showDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("new_account", lang))
                }
            }
        }
    }
    if (showDialog) key(editing?.id ?: "new-account") {
        AccountDialog(
            existing = editing, lang = lang, currency = currency,
            onDismiss = { showDialog = false },
            onSave = { repo.upsertAccount(it); showDialog = false },
        )
    }
}

@Composable
private fun AccountRow(acc: Account, data: AppData, lang: String, onClick: () -> Unit) {
    val balance = Reports.accountBalance(data, acc.id)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick)
            .padding(vertical = Tokens.spaceS)
            .semantics { contentDescription = "${acc.name}, ${accountTypeLabel(acc.type, lang)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAvatar(acc.icon, acc.colorHex, contentDescription = acc.name)
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(acc.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                accountTypeLabel(acc.type, lang) +
                    if (acc.archived) " · ${S.t("archived", lang)}" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MoneyText(
            balance, data.settings.currency, lang,
            color = if (balance < 0) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurface,
        )
        Icon(Icons.Filled.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AccountDialog(
    existing: Account?, lang: String, currency: String,
    onDismiss: () -> Unit, onSave: (Account) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: "cash") }
    var icon by remember { mutableStateOf(existing?.icon ?: "payments") }
    var color by remember { mutableStateOf(existing?.colorHex ?: "#276749") }
    var opening by remember { mutableStateOf(centsToInput(existing?.openingBalanceCents ?: 0)) }
    var archived by remember { mutableStateOf(existing?.archived ?: false) }
    val openingCents = if (opening.isBlank()) 0L else parseAmountCents(opening)
    val valid = name.isNotBlank() && openingCents != null

    FormDialog(
        title = if (existing == null) S.t("new_account", lang) else S.t("edit", lang) + " · " + existing.name,
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                (existing ?: Account(name = name.trim())).copy(
                    name = name.trim(), type = type, icon = icon, colorHex = color,
                    openingBalanceCents = openingCents ?: 0, archived = archived,
                )
            )
        },
    ) {
        PlainField(name, { name = it }, S.t("account_name", lang),
            hint = tr(lang, "e.g. CIB current", "مثال: حساب البنك"))
        DropdownField(
            tr(lang, "Type", "النوع"),
            listOf("cash", "bank", "card", "wallet", "savings", "other")
                .map { it to accountTypeLabel(it, lang) },
            type, { type = it },
        )
        AmountField(
            opening, { opening = it }, S.t("opening_balance", lang), currency,
            isError = opening.isNotBlank() && openingCents == null,
            supporting = tr(lang,
                "What was in this account before you started tracking. Can be negative for a card.",
                "اللي كان في الحساب قبل ما تبدأ تتابع. ممكن يكون بالسالب لو كارت."),
        )
        IconPicker(icon, color, lang) { icon = it }
        ColorPicker(color, lang) { color = it }
        if (existing != null) SwitchRow(
            S.t("archive", lang),
            tr(lang, "Hidden from pickers and totals; history is kept.",
                "هيختفي من الاختيارات والإجماليات، والتاريخ هيفضل موجود."),
            archived,
        ) { archived = it }
    }
}

// ---------------------------------------------------------------------------
// Categories
// ---------------------------------------------------------------------------

@Composable
private fun CategoriesScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    var tab by rememberSaveable { mutableStateOf(TxType.EXPENSE) }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Category?>(null) }
    val inTab = data.categories.filter { it.type == tab }
        .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name(lang) })
    val active = inTab.filter { !it.archived }
    val archived = inTab.filter { it.archived }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("categories", lang), lang, onBack, Icons.Filled.Add, S.t("new_category", lang)) {
            editing = null; showDialog = true
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                SegmentedChoice(
                    listOf(TxType.EXPENSE to S.t("expenses", lang), TxType.INCOME to S.t("income", lang)),
                    tab, { tab = it }, Modifier.fillMaxWidth(),
                )
            }
            if (data.learned.isNotEmpty()) item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(Tokens.spaceM))
                        Column {
                            Text(
                                "${S.t("learned", lang)} · ${data.learned.size}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                tr(lang,
                                    "Keywords you taught PocketLedger, used to suggest categories automatically.",
                                    "كلمات علّمتها لـ PocketLedger وبيستخدمها عشان يقترح الفئة تلقائياً."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (active.isEmpty()) item {
                EmptyState(Icons.Filled.Category, S.t("categories", lang),
                    S.t("categories_empty", lang), S.t("new_category", lang)) {
                    editing = null; showDialog = true
                }
            } else item {
                AppCard(Modifier.fillMaxWidth()) {
                    active.forEachIndexed { i, cat ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        CategoryRow(
                            cat, lang,
                            onEdit = if (cat.custom) ({ editing = cat; showDialog = true }) else null,
                            onArchiveToggle = { repo.upsertCategory(cat.copy(archived = true)) },
                        )
                    }
                }
            }
            if (archived.isNotEmpty()) {
                item { SectionHeader(S.t("archived", lang)) }
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        archived.forEachIndexed { i, cat ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(Modifier.alpha(0.65f)) {
                                CategoryRow(
                                    cat, lang,
                                    onEdit = if (cat.custom) ({ editing = cat; showDialog = true }) else null,
                                    onArchiveToggle = { repo.upsertCategory(cat.copy(archived = false)) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { editing = null; showDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("new_category", lang))
                }
            }
        }
    }
    if (showDialog) key(editing?.id ?: "new-category-$tab") {
        CategoryDialog(
            existing = editing, defaultType = tab, lang = lang,
            onDismiss = { showDialog = false },
            onSave = { repo.upsertCategory(it); showDialog = false },
        )
    }
}

@Composable
private fun CategoryRow(
    cat: Category, lang: String, onEdit: (() -> Unit)?, onArchiveToggle: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
            .padding(vertical = Tokens.spaceS)
            .semantics { contentDescription = cat.name(lang) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAvatar(cat.icon, cat.colorHex, contentDescription = cat.name(lang))
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(cat.name(lang), style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                if (cat.custom) tr(lang, "Custom", "مخصصة") else null,
                if (cat.archived) S.t("archived", lang) else null,
            ).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onEdit != null) IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = S.t("edit", lang) + " " + cat.name(lang))
        }
        IconButton(onClick = onArchiveToggle, modifier = Modifier.size(48.dp)) {
            Icon(
                if (cat.archived) Icons.Filled.Unarchive else Icons.Filled.Archive,
                contentDescription = (if (cat.archived) tr(lang, "Restore", "استرجاع")
                else S.t("archive", lang)) + " " + cat.name(lang),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CategoryDialog(
    existing: Category?, defaultType: String, lang: String,
    onDismiss: () -> Unit, onSave: (Category) -> Unit,
) {
    var nameEn by remember { mutableStateOf(existing?.nameEn ?: "") }
    var nameAr by remember { mutableStateOf(existing?.nameAr ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: defaultType) }
    var icon by remember { mutableStateOf(existing?.icon ?: "label") }
    var color by remember { mutableStateOf(existing?.colorHex ?: "#276749") }
    var archived by remember { mutableStateOf(existing?.archived ?: false) }
    val valid = nameEn.isNotBlank() || nameAr.isNotBlank()

    FormDialog(
        title = if (existing == null) S.t("new_category", lang) else S.t("edit", lang),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            val en = nameEn.trim().ifBlank { nameAr.trim() }
            val ar = nameAr.trim().ifBlank { nameEn.trim() }
            onSave(
                (existing ?: Category(nameEn = en, custom = true)).copy(
                    nameEn = en, nameAr = ar, type = type, icon = icon,
                    colorHex = color, custom = true, archived = archived,
                )
            )
        },
    ) {
        SegmentedChoice(
            listOf(TxType.EXPENSE to S.t("expense", lang), TxType.INCOME to S.t("income", lang)),
            type, { type = it }, Modifier.fillMaxWidth(),
        )
        PlainField(nameEn, { nameEn = it }, tr(lang, "Name (English)", "الاسم (إنجليزي)"))
        PlainField(nameAr, { nameAr = it }, tr(lang, "Name (Arabic)", "الاسم (عربي)"))
        IconPicker(icon, color, lang) { icon = it }
        ColorPicker(color, lang) { color = it }
        if (existing != null) SwitchRow(S.t("archive", lang), null, archived) { archived = it }
    }
}

// ---------------------------------------------------------------------------
// Budgets
// ---------------------------------------------------------------------------

@Composable
private fun BudgetsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val statuses = Reports.budgetStatuses(data)
    val overall = statuses.firstOrNull { it.budget.categoryId == null }
    val byCategory = statuses.filter { it.budget.categoryId != null }
        .associateBy { it.budget.categoryId }
    val expenseCats = data.categories
        .filter { it.type == TxType.EXPENSE && (!it.archived || byCategory.containsKey(it.id)) }
        .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name(lang) })
    var showDialog by remember { mutableStateOf(false) }
    var dialogCategoryId by remember { mutableStateOf<String?>(null) }
    fun openBudget(categoryId: String?) { dialogCategoryId = categoryId; showDialog = true }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("budgets", lang), lang, onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(S.t("monthly_budget", lang), style = MaterialTheme.typography.titleMedium)
                            Text(S.t("this_month", lang) + " · " + S.t("overall", lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { openBudget(null) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(if (overall == null) S.t("set_budget", lang) else S.t("edit", lang))
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceM))
                    if (overall == null) {
                        Text(S.t("no_budget_sub", lang), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        BudgetProgress(overall.fraction, overall.over)
                        Spacer(Modifier.height(Tokens.spaceS))
                        BudgetAmountsLine(
                            spent = overall.spentCents, budget = overall.budget.amountCents,
                            over = overall.over, currency = currency, lang = lang,
                        )
                    }
                }
            }
            item { SectionHeader(S.t("by_category", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    expenseCats.forEachIndexed { i, cat ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val status = byCategory[cat.id]
                        Column(
                            Modifier.fillMaxWidth().clickable { openBudget(cat.id) }
                                .padding(vertical = Tokens.spaceM)
                                .semantics { contentDescription = cat.name(lang) },
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconAvatar(cat.icon, cat.colorHex, size = 40, contentDescription = cat.name(lang))
                                Spacer(Modifier.width(Tokens.spaceM))
                                Text(cat.name(lang), style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (status == null) Text(
                                    S.t("set_budget", lang), style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                ) else MoneyText(status.budget.amountCents, currency, lang,
                                    style = MaterialTheme.typography.titleSmall)
                            }
                            if (status != null) {
                                Spacer(Modifier.height(Tokens.spaceS))
                                BudgetProgress(status.fraction, status.over)
                                Spacer(Modifier.height(Tokens.spaceXs))
                                BudgetAmountsLine(status.spentCents, status.budget.amountCents,
                                    status.over, currency, lang)
                            }
                        }
                    }
                }
            }
        }
    }
    if (showDialog) key("budget-${dialogCategoryId ?: "overall"}") {
        val cat = data.category(dialogCategoryId)
        val existing = data.budgets.firstOrNull { it.categoryId == dialogCategoryId }
        BudgetDialog(
            title = (cat?.name(lang) ?: S.t("overall", lang)) + " · " + S.t("monthly_budget", lang),
            existingCents = existing?.amountCents, lang = lang, currency = currency,
            onDismiss = { showDialog = false },
            onSave = { cents -> repo.setBudget(dialogCategoryId, cents); showDialog = false },
            onRemove = if (existing != null) {
                { repo.setBudget(dialogCategoryId, 0); showDialog = false }
            } else null,
        )
    }
}

@Composable
private fun BudgetAmountsLine(spent: Long, budget: Long, over: Boolean, currency: String, lang: String) {
    val remaining = budget - spent
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "${fmtMoney(spent, currency, lang)} ${S.t("spent", lang)} · " +
                "${fmtMoney(budget, currency, lang)} ${S.t("of_budget", lang)}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            if (over) "${S.t("over_budget", lang)} ${fmtMoney(abs(remaining), currency, lang)}"
            else "${fmtMoney(remaining, currency, lang)} ${S.t("left", lang)}",
            style = MaterialTheme.typography.labelLarge,
            color = if (over) MaterialTheme.colorScheme.error else incomeColor(),
        )
    }
}

@Composable
private fun BudgetDialog(
    title: String, existingCents: Long?, lang: String, currency: String,
    onDismiss: () -> Unit, onSave: (Long) -> Unit, onRemove: (() -> Unit)?,
) {
    var amount by remember { mutableStateOf(centsToInput(existingCents ?: 0)) }
    val cents = parseAmountCents(amount)
    FormDialog(
        title = title, lang = lang, confirmLabel = S.t("save", lang),
        confirmEnabled = cents != null && cents > 0,
        onDismiss = onDismiss, onConfirm = { cents?.let(onSave) },
    ) {
        AmountField(amount, { amount = it }, S.t("monthly_budget", lang), currency,
            supporting = tr(lang, "Applies every month until you change it.",
                "بيتطبق كل شهر لحد ما تغيّره."))
        if (onRemove != null) DeleteRow(tr(lang, "Remove budget", "حذف الميزانية"), onRemove)
    }
}

// ---------------------------------------------------------------------------
// Recurring
// ---------------------------------------------------------------------------

@Composable
private fun RecurringScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Recurring?>(null) }
    var confirmDelete by remember { mutableStateOf<Recurring?>(null) }
    val sorted = data.recurring.sortedWith(
        compareByDescending<Recurring> { it.active }.thenBy { it.nextDueEpochDay }
    )

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("recurring", lang), lang, onBack, Icons.Filled.Add, S.t("new_recurring", lang)) {
            editing = null; showDialog = true
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            if (sorted.isEmpty()) item {
                EmptyState(Icons.Filled.EventRepeat, S.t("recurring", lang),
                    S.t("recurring_empty", lang), S.t("new_recurring", lang)) {
                    editing = null; showDialog = true
                }
            } else item {
                AppCard(Modifier.fillMaxWidth()) {
                    sorted.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        RecurringRow(
                            r, data, lang,
                            onClick = { editing = r; showDialog = true },
                            onToggleActive = { repo.upsertRecurring(r.copy(active = it)) },
                        )
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { editing = null; showDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("new_recurring", lang))
                }
            }
        }
    }
    if (showDialog) key(editing?.id ?: "new-recurring") {
        RecurringDialog(
            existing = editing, data = data, lang = lang,
            onDismiss = { showDialog = false },
            onSave = { repo.upsertRecurring(it); showDialog = false },
            onDelete = editing?.let { e -> { showDialog = false; confirmDelete = e } },
        )
    }
    confirmDelete?.let { r ->
        ConfirmDialog(
            title = S.t("delete", lang),
            body = tr(lang, "Delete this recurring item? Transactions already posted stay.",
                "تحذف العنصر المتكرر ده؟ الحركات اللي نزلت قبل كده هتفضل موجودة."),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { confirmDelete = null },
            onConfirm = { repo.deleteRecurring(r.id); confirmDelete = null },
        )
    }
}

@Composable
private fun RecurringRow(
    r: Recurring, data: AppData, lang: String,
    onClick: () -> Unit, onToggleActive: (Boolean) -> Unit,
) {
    val cat = data.category(r.categoryId)
    val acc = data.account(r.accountId)
    val title = r.note.ifBlank { cat?.name(lang) ?: S.t("recurring", lang) }
    val dueDate = LocalDate.ofEpochDay(r.nextDueEpochDay)
    val overdue = r.active && dueDate.isBefore(LocalDate.now())
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick)
            .padding(vertical = Tokens.spaceS)
            .semantics { contentDescription = title },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.alpha(if (r.active) 1f else 0.55f)) {
            IconAvatar(cat?.icon ?: "label", cat?.colorHex ?: "#5A6C7D", contentDescription = cat?.name(lang))
        }
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(frequencyLabel(r.frequency, lang))
                    if (r.interval > 1) append(" · ${S.t("every", lang)} ${r.interval}")
                    append(" · ${S.t("next_due", lang)} ${dateLabel(dueDate, lang)}")
                    acc?.let { append(" · ${it.name}") }
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (overdue) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                when {
                    !r.active -> S.t("paused", lang)
                    r.autoPost -> S.t("auto_post", lang)
                    else -> tr(lang, "Reminder only", "تنبيه بس")
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(
                if (r.type == TxType.INCOME) r.amountCents else -r.amountCents,
                data.settings.currency, lang,
                color = if (r.type == TxType.INCOME) incomeColor()
                else MaterialTheme.colorScheme.onSurface,
                showSign = r.type == TxType.INCOME,
                style = MaterialTheme.typography.titleSmall,
            )
            Switch(checked = r.active, onCheckedChange = onToggleActive,
                modifier = Modifier.semantics {
                    contentDescription = "${S.t("active", lang)} $title"
                })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecurringDialog(
    existing: Recurring?, data: AppData, lang: String,
    onDismiss: () -> Unit, onSave: (Recurring) -> Unit, onDelete: (() -> Unit)?,
) {
    var type by remember { mutableStateOf(existing?.type ?: TxType.EXPENSE) }
    var amount by remember { mutableStateOf(centsToInput(existing?.amountCents ?: 0)) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var categoryId by remember {
        mutableStateOf(existing?.categoryId ?: if (type == TxType.INCOME) "cat_other_income" else "cat_other")
    }
    var accountId by remember {
        mutableStateOf(existing?.accountId
            ?: data.accounts.firstOrNull { !it.archived }?.id ?: "acc_cash")
    }
    var frequency by remember { mutableStateOf(existing?.frequency ?: "monthly") }
    var interval by remember { mutableIntStateOf(existing?.interval ?: 1) }
    var nextDue by remember {
        mutableStateOf<Long?>(existing?.nextDueEpochDay ?: LocalDate.now().toEpochDay())
    }
    var active by remember { mutableStateOf(existing?.active ?: true) }
    var autoPost by remember { mutableStateOf(existing?.autoPost ?: true) }
    val cents = parseAmountCents(amount)
    val categoryOptions = data.categories.filter { it.type == type && !it.archived }
        .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name(lang) })
    val accountOptions = data.accounts.filter { !it.archived || it.id == accountId }
        .sortedWith(compareBy<Account> { it.sortOrder }.thenBy { it.name })
    val valid = cents != null && cents > 0 && nextDue != null &&
        categoryOptions.any { it.id == categoryId } && accountOptions.any { it.id == accountId }

    FormDialog(
        title = if (existing == null) S.t("new_recurring", lang) else S.t("edit", lang),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                (existing ?: Recurring(amountCents = cents ?: 0)).copy(
                    type = type, amountCents = cents ?: 0, categoryId = categoryId,
                    accountId = accountId, note = note.trim(), frequency = frequency,
                    interval = interval.coerceAtLeast(1),
                    nextDueEpochDay = nextDue ?: LocalDate.now().toEpochDay(),
                    active = active, autoPost = autoPost,
                )
            )
        },
    ) {
        SegmentedChoice(
            listOf(TxType.EXPENSE to S.t("expense", lang), TxType.INCOME to S.t("income", lang)),
            type,
            { newType ->
                type = newType
                if (data.category(categoryId)?.type != newType) {
                    categoryId = if (newType == TxType.INCOME) "cat_other_income" else "cat_other"
                }
            },
            Modifier.fillMaxWidth(),
        )
        AmountField(amount, { amount = it }, S.t("amount", lang), data.settings.currency)
        PlainField(note, { note = it }, S.t("note", lang),
            hint = tr(lang, "e.g. Rent, Netflix, Salary", "مثال: إيجار، نتفليكس، مرتب"))
        DropdownField(S.t("category", lang), categoryOptions.map { it.id to it.name(lang) },
            categoryId, { categoryId = it })
        DropdownField(S.t("account", lang), accountOptions.map { it.id to it.name },
            accountId, { accountId = it })
        Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
            Text(S.t("frequency", lang), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS)) {
                listOf("daily", "weekly", "monthly", "yearly").forEach { f ->
                    FilterChip(
                        selected = frequency == f, onClick = { frequency = f },
                        label = { Text(frequencyLabel(f, lang)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${S.t("every", lang)}", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f))
            IconButton(onClick = { interval = (interval - 1).coerceAtLeast(1) },
                modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Remove, contentDescription = tr(lang, "Decrease interval", "تقليل التكرار"))
            }
            Text("$interval", style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.width(40.dp), textAlign = TextAlign.Center)
            IconButton(onClick = { interval = (interval + 1).coerceAtMost(12) },
                modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = tr(lang, "Increase interval", "زيادة التكرار"))
            }
            Text(frequencyLabel(frequency, lang).lowercase(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DateField(S.t("next_due", lang), nextDue, lang, optional = false) { nextDue = it }
        SwitchRow(S.t("active", lang), null, active) { active = it }
        SwitchRow(
            S.t("auto_post", lang),
            tr(lang, "Adds the transaction on its due date, without asking.",
                "بيضيف الحركة في تاريخ الاستحقاق من غير ما يسألك."),
            autoPost,
        ) { autoPost = it }
        if (onDelete != null) DeleteRow(S.t("delete", lang), onDelete)
    }
}

// ---------------------------------------------------------------------------
// Goals
// ---------------------------------------------------------------------------

@Composable
private fun GoalsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Goal?>(null) }
    var addMoneyFor by remember { mutableStateOf<Goal?>(null) }
    var confirmDelete by remember { mutableStateOf<Goal?>(null) }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("goals", lang), lang, onBack, Icons.Filled.Add, S.t("new_goal", lang)) {
            editing = null; showDialog = true
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            if (data.goals.isEmpty()) item {
                EmptyState(Icons.Filled.Savings, S.t("goals", lang),
                    S.t("goals_empty", lang), S.t("new_goal", lang)) {
                    editing = null; showDialog = true
                }
            } else items(data.goals, key = { it.id }) { goal ->
                GoalCard(
                    goal, currency, lang,
                    onAddMoney = { addMoneyFor = goal },
                    onEdit = { editing = goal; showDialog = true },
                    onDelete = { confirmDelete = goal },
                )
            }
            item {
                OutlinedButton(
                    onClick = { editing = null; showDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("new_goal", lang))
                }
            }
        }
    }
    if (showDialog) key(editing?.id ?: "new-goal") {
        GoalDialog(
            existing = editing, lang = lang, currency = currency,
            onDismiss = { showDialog = false },
            onSave = { repo.upsertGoal(it); showDialog = false },
        )
    }
    addMoneyFor?.let { goal ->
        key("add-money-${goal.id}") {
            AddMoneyDialog(
                goal = goal, lang = lang, currency = currency,
                onDismiss = { addMoneyFor = null },
                onSave = { cents ->
                    repo.upsertGoal(goal.copy(savedCents = goal.savedCents + cents))
                    addMoneyFor = null
                },
            )
        }
    }
    confirmDelete?.let { goal ->
        ConfirmDialog(
            title = S.t("delete", lang),
            body = tr(lang, "Delete “${goal.name}”? This only removes the goal, not your transactions.",
                "تحذف «${goal.name}»؟ ده هيشيل الهدف بس، مش حركاتك."),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { confirmDelete = null },
            onConfirm = { repo.deleteGoal(goal.id); confirmDelete = null },
        )
    }
}

@Composable
private fun GoalCard(
    goal: Goal, currency: String, lang: String,
    onAddMoney: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
) {
    val fraction = if (goal.targetCents > 0)
        (goal.savedCents.toDouble() / goal.targetCents).coerceIn(0.0, 1.0) else 0.0
    val pct = (fraction * 100).roundToLong()
    val remaining = (goal.targetCents - goal.savedCents).coerceAtLeast(0)
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { fraction.toFloat() },
                    modifier = Modifier.size(72.dp),
                    color = parseColor(goal.colorHex),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeWidth = 7.dp,
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(iconFor(goal.icon), contentDescription = null,
                        tint = parseColor(goal.colorHex), modifier = Modifier.size(20.dp))
                    Text("$pct%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.width(Tokens.spaceL))
            Column(Modifier.weight(1f)) {
                Text(goal.name, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${fmtMoney(goal.savedCents, currency, lang)} ${S.t("saved", lang)} · " +
                        "${fmtMoney(goal.targetCents, currency, lang)} ${S.t("target", lang)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (remaining == 0L) tr(lang, "Goal reached", "وصلت للهدف")
                    else "${fmtMoney(remaining, currency, lang)} ${S.t("left", lang)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (remaining == 0L) incomeColor()
                    else MaterialTheme.colorScheme.onSurface,
                )
                goal.deadlineEpochDay?.let { deadline ->
                    Text(
                        "${S.t("due_date", lang)} ${dateLabel(LocalDate.ofEpochDay(deadline), lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column {
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = S.t("edit", lang) + " " + goal.name)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Delete, contentDescription = S.t("delete", lang) + " " + goal.name,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.height(Tokens.spaceM))
        Button(onClick = onAddMoney, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(Tokens.spaceS))
            Text(S.t("add_money", lang))
        }
    }
}

@Composable
private fun GoalDialog(
    existing: Goal?, lang: String, currency: String,
    onDismiss: () -> Unit, onSave: (Goal) -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var target by remember { mutableStateOf(centsToInput(existing?.targetCents ?: 0)) }
    var saved by remember { mutableStateOf(centsToInput(existing?.savedCents ?: 0)) }
    var icon by remember { mutableStateOf(existing?.icon ?: "savings") }
    var color by remember { mutableStateOf(existing?.colorHex ?: "#2B6CB0") }
    var deadline by remember { mutableStateOf(existing?.deadlineEpochDay) }
    val targetCents = parseAmountCents(target)
    val savedCents = if (saved.isBlank()) 0L else parseAmountCents(saved)
    val valid = name.isNotBlank() && targetCents != null && targetCents > 0 && savedCents != null

    FormDialog(
        title = if (existing == null) S.t("new_goal", lang) else S.t("edit", lang),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                (existing ?: Goal(name = name.trim(), targetCents = targetCents ?: 0)).copy(
                    name = name.trim(), targetCents = targetCents ?: 0,
                    savedCents = savedCents ?: 0, icon = icon, colorHex = color,
                    deadlineEpochDay = deadline,
                )
            )
        },
    ) {
        PlainField(name, { name = it }, S.t("goal_name", lang),
            hint = tr(lang, "e.g. New phone, Trip, Emergency fund", "مثال: موبايل جديد، سفرية، طوارئ"))
        AmountField(target, { target = it }, S.t("target", lang), currency)
        AmountField(saved, { saved = it }, S.t("saved", lang), currency,
            supporting = tr(lang, "Already put aside for this goal.", "اللي حوشته للهدف ده لحد دلوقتي."))
        DateField(
            tr(lang, "Deadline (optional)", "الموعد النهائي (اختياري)"),
            deadline, lang, optional = true,
        ) { deadline = it }
        IconPicker(icon, color, lang) { icon = it }
        ColorPicker(color, lang) { color = it }
    }
}

@Composable
private fun AddMoneyDialog(
    goal: Goal, lang: String, currency: String,
    onDismiss: () -> Unit, onSave: (Long) -> Unit,
) {
    var amount by remember { mutableStateOf("") }
    val cents = parseAmountCents(amount)
    FormDialog(
        title = S.t("add_money", lang) + " · " + goal.name,
        lang = lang, confirmLabel = S.t("add", lang),
        confirmEnabled = cents != null && cents > 0,
        onDismiss = onDismiss, onConfirm = { cents?.let(onSave) },
    ) {
        Text(
            "${fmtMoney(goal.savedCents, currency, lang)} ${S.t("saved", lang)} · " +
                "${fmtMoney(goal.targetCents, currency, lang)} ${S.t("target", lang)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AmountField(amount, { amount = it }, S.t("amount", lang), currency)
    }
}

// ---------------------------------------------------------------------------
// Debts
// ---------------------------------------------------------------------------

@Composable
private fun DebtsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Debt?>(null) }
    var confirmDelete by remember { mutableStateOf<Debt?>(null) }
    val iOwe = data.debts.filter { it.direction == "i_owe" && !it.settled }
        .sortedBy { it.dueEpochDay ?: Long.MAX_VALUE }
    val owedToMe = data.debts.filter { it.direction == "owed_to_me" && !it.settled }
        .sortedBy { it.dueEpochDay ?: Long.MAX_VALUE }
    val settled = data.debts.filter { it.settled }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("debts", lang), lang, onBack, Icons.Filled.Add, S.t("new_debt", lang)) {
            editing = null; showDialog = true
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(S.t("i_owe", lang), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(iOwe.sumOf { it.amountCents }, currency, lang,
                                style = MaterialTheme.typography.titleLarge,
                                color = if (iOwe.isEmpty()) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.error)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(S.t("owed_to_me", lang), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(owedToMe.sumOf { it.amountCents }, currency, lang,
                                style = MaterialTheme.typography.titleLarge,
                                color = if (owedToMe.isEmpty()) MaterialTheme.colorScheme.onSurface
                                else incomeColor())
                        }
                    }
                }
            }
            if (data.debts.isEmpty()) item {
                EmptyState(Icons.Filled.Handshake, S.t("debts", lang),
                    S.t("debts_empty", lang), S.t("new_debt", lang)) {
                    editing = null; showDialog = true
                }
            }
            if (iOwe.isNotEmpty()) {
                item { SectionHeader(S.t("i_owe", lang)) }
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        iOwe.forEachIndexed { i, debt ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DebtRow(debt, data, lang,
                                onClick = { editing = debt; showDialog = true },
                                onToggleSettled = { repo.upsertDebt(debt.copy(settled = true)) })
                        }
                    }
                }
            }
            if (owedToMe.isNotEmpty()) {
                item { SectionHeader(S.t("owed_to_me", lang)) }
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        owedToMe.forEachIndexed { i, debt ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            DebtRow(debt, data, lang,
                                onClick = { editing = debt; showDialog = true },
                                onToggleSettled = { repo.upsertDebt(debt.copy(settled = true)) })
                        }
                    }
                }
            }
            if (settled.isNotEmpty()) {
                item { SectionHeader(S.t("settled", lang)) }
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        settled.forEachIndexed { i, debt ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Box(Modifier.alpha(0.65f)) {
                                DebtRow(debt, data, lang,
                                    onClick = { editing = debt; showDialog = true },
                                    onToggleSettled = { repo.upsertDebt(debt.copy(settled = false)) })
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { editing = null; showDialog = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(S.t("new_debt", lang))
                }
            }
        }
    }
    if (showDialog) key(editing?.id ?: "new-debt") {
        DebtDialog(
            existing = editing, lang = lang, currency = currency,
            onDismiss = { showDialog = false },
            onSave = { repo.upsertDebt(it); showDialog = false },
            onDelete = editing?.let { e -> { showDialog = false; confirmDelete = e } },
        )
    }
    confirmDelete?.let { debt ->
        ConfirmDialog(
            title = S.t("delete", lang),
            body = tr(lang, "Delete the debt with ${debt.person}?",
                "تحذف الدين اللي مع ${debt.person}؟"),
            lang = lang, confirmLabel = S.t("delete", lang),
            onDismiss = { confirmDelete = null },
            onConfirm = { repo.deleteDebt(debt.id); confirmDelete = null },
        )
    }
}

@Composable
private fun DebtRow(debt: Debt, data: AppData, lang: String, onClick: () -> Unit, onToggleSettled: () -> Unit) {
    val iOwe = debt.direction == "i_owe"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick)
            .padding(vertical = Tokens.spaceS)
            .semantics { contentDescription = debt.person },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape)
                .background(
                    (if (iOwe) MaterialTheme.colorScheme.error else incomeColor())
                        .copy(alpha = 0.12f)
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Person, contentDescription = null,
                tint = if (iOwe) MaterialTheme.colorScheme.error else incomeColor(),
                modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(debt.person, style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(
                debt.note.ifBlank { null },
                debt.dueEpochDay?.let {
                    "${S.t("due_date", lang)} ${dateLabel(LocalDate.ofEpochDay(it), lang)}"
                },
                if (debt.settled) S.t("settled", lang) else null,
            ).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        MoneyText(debt.amountCents, data.settings.currency, lang,
            style = MaterialTheme.typography.titleSmall)
        IconButton(onClick = onToggleSettled, modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = if (debt.settled)
                    tr(lang, "Mark not settled", "علّمه مش متسدد")
                else S.t("mark_settled", lang),
                tint = if (debt.settled) MaterialTheme.colorScheme.onSurfaceVariant else incomeColor(),
            )
        }
    }
}

@Composable
private fun DebtDialog(
    existing: Debt?, lang: String, currency: String,
    onDismiss: () -> Unit, onSave: (Debt) -> Unit, onDelete: (() -> Unit)?,
) {
    var person by remember { mutableStateOf(existing?.person ?: "") }
    var amount by remember { mutableStateOf(centsToInput(existing?.amountCents ?: 0)) }
    var direction by remember { mutableStateOf(existing?.direction ?: "i_owe") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var due by remember { mutableStateOf(existing?.dueEpochDay) }
    var settled by remember { mutableStateOf(existing?.settled ?: false) }
    val cents = parseAmountCents(amount)
    val valid = person.isNotBlank() && cents != null && cents > 0

    FormDialog(
        title = if (existing == null) S.t("new_debt", lang) else S.t("edit", lang),
        lang = lang, confirmLabel = S.t("save", lang), confirmEnabled = valid,
        onDismiss = onDismiss,
        onConfirm = {
            onSave(
                (existing ?: Debt(person = person.trim(), amountCents = cents ?: 0)).copy(
                    person = person.trim(), amountCents = cents ?: 0, direction = direction,
                    dueEpochDay = due, settled = settled, note = note.trim(),
                )
            )
        },
    ) {
        SegmentedChoice(
            listOf("i_owe" to S.t("i_owe", lang), "owed_to_me" to S.t("owed_to_me", lang)),
            direction, { direction = it }, Modifier.fillMaxWidth(),
        )
        PlainField(person, { person = it }, S.t("person", lang))
        AmountField(amount, { amount = it }, S.t("amount", lang), currency)
        PlainField(note, { note = it }, S.t("note", lang) + " · " + S.t("optional", lang))
        DateField(S.t("due_date", lang) + " · " + S.t("optional", lang),
            due, lang, optional = true) { due = it }
        SwitchRow(S.t("settled", lang), null, settled) { settled = it }
        if (onDelete != null) DeleteRow(S.t("delete", lang), onDelete)
    }
}

// ---------------------------------------------------------------------------
// Settings
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val settings = data.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmErase by remember { mutableStateOf(false) }
    var confirmLoadSample by remember { mutableStateOf(false) }

    fun update(transform: (com.pocketledger.data.Settings) -> com.pocketledger.data.Settings) {
        repo.updateSettings(transform(repo.data.value.settings))
    }
    fun share(build: () -> Intent) {
        runCatching { shareIntent(context, build(), lang) }
            .onFailure { toast(context, tr(lang, "No app available to share with.",
                "مفيش تطبيق متاح للمشاركة.")) }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            val ok = text?.let { repo.importJson(it) } == true
            toast(context, if (ok) S.t("import_done", lang) else S.t("import_failed", lang))
        }
    }

    val versionName = remember {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0.1.2"
    }

    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("settings", lang), lang, onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item { SectionHeader(S.t("appearance", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (settings.theme == "dark") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                            contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(Tokens.spaceM))
                        Text(S.t("theme", lang), style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(Tokens.spaceM))
                    SegmentedChoice(
                        listOf(
                            "system" to S.t("system", lang),
                            "light" to S.t("light", lang),
                            "dark" to S.t("dark", lang),
                        ),
                        settings.theme, { v -> update { it.copy(theme = v) } },
                        Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(Tokens.spaceL))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Language, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Tokens.spaceM))
                        Text(S.t("language", lang), style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(Tokens.spaceM))
                    SegmentedChoice(
                        listOf(
                            "system" to S.t("system", lang),
                            "en" to S.t("english", lang),
                            "ar" to S.t("arabic", lang),
                        ),
                        settings.language, { v -> update { it.copy(language = v) } },
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            item { SectionHeader(S.t("currency", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                        verticalArrangement = Arrangement.spacedBy(Tokens.spaceS),
                    ) {
                        listOf("EGP", "USD", "EUR", "SAR", "AED", "KWD", "GBP").forEach { code ->
                            FilterChip(
                                selected = settings.currency == code,
                                onClick = { update { it.copy(currency = code) } },
                                label = { Text(code) },
                                leadingIcon = if (settings.currency == code) {
                                    { Icon(Icons.Filled.Check, contentDescription = null,
                                        modifier = Modifier.size(18.dp)) }
                                } else null,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(Tokens.spaceS))
                    Text(
                        tr(lang, "Changes how amounts are shown. Existing amounts are not converted.",
                            "بيغيّر طريقة عرض المبالغ. المبالغ الموجودة مش هتتحوّل."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { SectionHeader(S.t("export", lang) + " · " + S.t("backup", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    NavRow(Icons.Filled.Download, "#276749", S.t("export_csv", lang),
                        tr(lang, "Every transaction, for a spreadsheet", "كل الحركات، لجدول بيانات")) {
                        share { exportCsv(context, repo.data.value, lang) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(Icons.Filled.BarChart, "#2B6CB0", S.t("export_pdf", lang),
                        tr(lang, "A readable monthly report", "تقرير شهري سهل القراءة")) {
                        share { exportPdfReport(context, repo.data.value, lang) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(Icons.Filled.Upload, "#553C9A", S.t("export_backup", lang),
                        tr(lang, "Everything, to restore on another phone",
                            "كل حاجة، عشان تسترجعها على تليفون تاني")) {
                        share { exportBackup(context, repo.exportJson()) }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavRow(Icons.Filled.RestartAlt, "#B7791F", S.t("import_backup", lang),
                        tr(lang, "Replaces the data on this phone", "هيستبدل البيانات على التليفون ده")) {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    }
                }
            }
            item { SectionHeader(S.t("sample_data", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    if (settings.sampleData) {
                        NavRow(Icons.Filled.Delete, "#C53030", S.t("remove_sample", lang),
                            tr(lang, "Only the sample transactions are removed",
                                "حركات العينة بس اللي هتتمسح")) {
                            repo.clearSampleData()
                            toast(context, S.t("deleted_tx", lang))
                        }
                    } else {
                        NavRow(Icons.Filled.Info, "#2C7A7B", S.t("load_sample", lang),
                            tr(lang, "Six months of example data to explore",
                                "ست شهور بيانات مثال عشان تجرّب")) {
                            confirmLoadSample = true
                        }
                    }
                }
            }
            item { SectionHeader(S.t("about", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    NavRow(Icons.Filled.Lock, "#276749", S.t("app_name", lang),
                        tr(lang,
                            "Your data stays on this phone. No account, no server.",
                            "بياناتك بتفضل على التليفون ده. من غير حساب ولا سيرفر."),
                        onClick = {}, showChevron = false)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .padding(vertical = Tokens.spaceS),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(S.t("version", lang), style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f))
                        Text(versionName, style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    UpdateSection(lang, versionName)
                }
            }
            item { SectionHeader(S.t("danger_zone", lang)) }
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    NavRow(
                        Icons.Filled.Delete, "#C53030", S.t("erase_all", lang),
                        tr(lang, "Deletes everything on this phone", "بيمسح كل حاجة على التليفون ده"),
                        titleColor = MaterialTheme.colorScheme.error,
                    ) { confirmErase = true }
                }
            }
        }
    }

    if (confirmLoadSample) ConfirmDialog(
        title = S.t("load_sample", lang),
        body = tr(lang,
            "Sample transactions and budgets will be added alongside your own data. You can remove them here later.",
            "حركات وميزانيات تجريبية هتتضاف جنب بياناتك. تقدر تحذفها من هنا بعدين."),
        lang = lang, confirmLabel = S.t("load_sample", lang),
        onDismiss = { confirmLoadSample = false },
        onConfirm = {
            repo.loadSampleData(); confirmLoadSample = false
            toast(context, S.t("saved_tx", lang))
        },
    )
    if (confirmErase) ConfirmDialog(
        title = S.t("erase_all", lang),
        body = S.t("erase_confirm", lang),
        lang = lang, confirmLabel = S.t("erase_all", lang),
        onDismiss = { confirmErase = false },
        onConfirm = {
            repo.wipeAll(); confirmErase = false
            toast(context, S.t("deleted_tx", lang))
        },
    )
}

// ---------------------------------------------------------------------------
// Onboarding (3 pages, skippable, no account)
// ---------------------------------------------------------------------------

@Composable
fun OnboardingScreen(repo: Repository, lang: String, onDone: () -> Unit) {
    val data by repo.data.collectAsState()
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    var useSample by rememberSaveable { mutableStateOf(false) }
    val page = pagerState.currentPage

    fun updateSettings(transform: (com.pocketledger.data.Settings) -> com.pocketledger.data.Settings) {
        repo.updateSettings(transform(repo.data.value.settings))
    }
    fun finish() {
        if (useSample && !repo.data.value.settings.sampleData) repo.loadSampleData()
        updateSettings { it.copy(onboarded = true) }
        onDone()
    }

    BackHandler(enabled = page > 0) {
        scope.launch { pagerState.animateScrollToPage(page - 1) }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = Tokens.spaceXl, vertical = Tokens.spaceL),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(S.t("app_name", lang), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (page < 2) TextButton(
                onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(S.t("skip", lang)) }
        }

        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { p ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(vertical = Tokens.spaceXl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when (p) {
                    0 -> {
                        OnboardIcon(Icons.Filled.Shield)
                        OnboardTexts(S.t("onboard1_title", lang), S.t("onboard1_sub", lang))
                        Spacer(Modifier.height(Tokens.spaceXl))
                        AppCard(Modifier.fillMaxWidth()) {
                            Text(S.t("language", lang), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(Tokens.spaceS))
                            SegmentedChoice(
                                listOf(
                                    "system" to S.t("system", lang),
                                    "en" to S.t("english", lang),
                                    "ar" to S.t("arabic", lang),
                                ),
                                data.settings.language,
                                { v -> updateSettings { it.copy(language = v) } },
                                Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(Tokens.spaceL))
                            Text(S.t("theme", lang), style = MaterialTheme.typography.labelLarge)
                            Spacer(Modifier.height(Tokens.spaceS))
                            SegmentedChoice(
                                listOf(
                                    "system" to S.t("system", lang),
                                    "light" to S.t("light", lang),
                                    "dark" to S.t("dark", lang),
                                ),
                                data.settings.theme,
                                { v -> updateSettings { it.copy(theme = v) } },
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    1 -> {
                        OnboardIcon(Icons.Filled.Keyboard)
                        OnboardTexts(S.t("onboard2_title", lang), S.t("onboard2_sub", lang))
                        Spacer(Modifier.height(Tokens.spaceXl))
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            OnboardMethod(Icons.Filled.Keyboard, S.t("type_sentence", lang))
                            OnboardMethod(Icons.Filled.Mic, S.t("voice", lang))
                            OnboardMethod(Icons.Filled.PhotoCamera, S.t("receipt", lang))
                            OnboardMethod(Icons.Filled.Sms, S.t("sms_import", lang))
                        }
                    }
                    else -> {
                        OnboardIcon(Icons.Filled.BarChart)
                        OnboardTexts(S.t("onboard3_title", lang), S.t("onboard3_sub", lang))
                        Spacer(Modifier.height(Tokens.spaceXl))
                        ChoiceCard(
                            selected = !useSample,
                            icon = Icons.Filled.Flag,
                            title = S.t("start_empty", lang),
                            subtitle = tr(lang, "Your own accounts and categories, ready to go.",
                                "حساباتك وفئاتك جاهزة على طول."),
                        ) { useSample = false }
                        Spacer(Modifier.height(Tokens.spaceM))
                        ChoiceCard(
                            selected = useSample,
                            icon = Icons.Filled.Info,
                            title = S.t("start_sample", lang),
                            subtitle = tr(lang,
                                "Six months of example data. Remove it any time in Settings.",
                                "ست شهور بيانات مثال. احذفها في أي وقت من الإعدادات."),
                        ) { useSample = true }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = Tokens.spaceL),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { i ->
                Box(
                    Modifier.height(8.dp).width(if (i == page) 24.dp else 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (i == page) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .semantics { contentDescription = "${i + 1} / 3" },
                )
                if (i < 2) Spacer(Modifier.width(Tokens.spaceS))
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (page > 0) {
                OutlinedButton(
                    onClick = { scope.launch { pagerState.animateScrollToPage(page - 1) } },
                    modifier = Modifier.heightIn(min = 52.dp),
                ) { Text(S.t("back", lang)) }
                Spacer(Modifier.width(Tokens.spaceM))
            }
            Button(
                onClick = {
                    if (page < 2) scope.launch { pagerState.animateScrollToPage(page + 1) }
                    else finish()
                },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) {
                Text(if (page < 2) S.t("next", lang) else S.t("get_started", lang))
            }
        }
    }
}

@Composable
private fun OnboardIcon(icon: ImageVector) {
    Box(
        Modifier.size(88.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(42.dp))
    }
    Spacer(Modifier.height(Tokens.spaceXl))
}

@Composable
private fun OnboardTexts(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    Spacer(Modifier.height(Tokens.spaceS))
    Text(subtitle, style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun OnboardMethod(icon: ImageVector, label: String) {
    Column(
        Modifier.width(72.dp).semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(Tokens.spaceS))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChoiceCard(
    selected: Boolean, icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(Tokens.radiusL),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        elevation = CardDefaults.cardElevation(0.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)
            .semantics { contentDescription = title },
    ) {
        Row(
            Modifier.padding(Tokens.spaceL), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = selected, onClick = onClick)
        }
    }
}

// ---------------------------------------------------------------------------
// SMS import (permission is requested only here, never at first launch)
// ---------------------------------------------------------------------------

private data class SmsCandidate(
    val parsed: ParsedSms,
    val categoryId: String,
    val alreadyImported: Boolean,
    val selected: Boolean,
)

@Composable
fun SmsImportScreen(repo: Repository, lang: String, onBack: () -> Unit) {
    val data by repo.data.collectAsState()
    val currency = data.settings.currency
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var permissionGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<SmsCandidate>>(emptyList()) }
    var importedCount by remember { mutableIntStateOf(0) }
    var accountId by remember {
        mutableStateOf(
            data.accounts.firstOrNull { !it.archived }?.id ?: "acc_cash"
        )
    }
    var categoryPickerFor by remember { mutableStateOf<Int?>(null) }

    suspend fun scan() {
        scanning = true
        val snapshot = repo.data.value
        val found = withContext(Dispatchers.IO) { scanSmsInbox(context, snapshot) }
        candidates = found
        scanned = true
        scanning = false
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        permissionDenied = !granted
        if (granted) scope.launch { scan() }
    }

    // Already granted on a previous visit: scan straight away.
    LaunchedEffect(Unit) {
        if (permissionGranted && !scanned) scan()
    }

    val selected = candidates.filter { it.selected && !it.alreadyImported }
    val accountOptions = data.accounts.filter { !it.archived }
        .sortedWith(compareBy<Account> { it.sortOrder }.thenBy { it.name })

    // Opaque background: App overlays this screen above the scaffold.
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize()) {
        SubHeader(S.t("sms_import", lang), lang, onBack)

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = Tokens.spaceL, end = Tokens.spaceL, bottom = Tokens.spaceL),
            verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
        ) {
            item {
                AppCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Filled.Sms, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(Tokens.spaceM))
                        Text(S.t("sms_intro", lang), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f))
                    }
                }
            }

            if (importedCount > 0) item {
                Card(
                    shape = RoundedCornerShape(Tokens.radiusL),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.padding(Tokens.spaceL),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(Tokens.spaceM))
                        Text(
                            tr(lang, "Imported $importedCount transactions.",
                                "تم استيراد $importedCount حركة."),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(S.t("done", lang))
                        }
                    }
                }
            }

            when {
                scanning -> item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = Tokens.spaceXxl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(Tokens.spaceL))
                        Text(tr(lang, "Reading bank messages…", "بنقرأ رسائل البنك…"),
                            style = MaterialTheme.typography.bodyLarge)
                    }
                }
                !permissionGranted && permissionDenied -> item {
                    AppCard(Modifier.fillMaxWidth()) {
                        Text(S.t("permission_needed", lang), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(Tokens.spaceS))
                        Text(S.t("sms_denied", lang), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(Tokens.spaceL))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_SMS) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text(tr(lang, "Try again", "حاول تاني")) }
                        Spacer(Modifier.height(Tokens.spaceS))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        ) { Text(S.t("open_settings", lang)) }
                    }
                }
                !permissionGranted -> item {
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.READ_SMS) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Filled.Sms, contentDescription = null)
                        Spacer(Modifier.width(Tokens.spaceS))
                        Text(S.t("sms_scan", lang))
                    }
                }
                scanned && candidates.isEmpty() -> item {
                    EmptyState(Icons.Filled.Sms, S.t("sms_none", lang), S.t("sms_none_sub", lang))
                }
                scanned -> {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                            DropdownField(
                                tr(lang, "Import into account", "الاستيراد في حساب"),
                                accountOptions.map { it.id to it.name },
                                accountId, { accountId = it },
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    tr(lang,
                                        "${candidates.count { !it.alreadyImported }} new · " +
                                            "${candidates.count { it.alreadyImported }} already imported",
                                        "${candidates.count { !it.alreadyImported }} جديد · " +
                                            "${candidates.count { it.alreadyImported }} مستورد قبل كده"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        candidates = candidates.map {
                                            if (it.alreadyImported) it else it.copy(selected = true)
                                        }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text(S.t("all", lang)) }
                                TextButton(
                                    onClick = {
                                        candidates = candidates.map { it.copy(selected = false) }
                                    },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) { Text(tr(lang, "None", "ولا حاجة")) }
                            }
                        }
                    }
                    itemsIndexed(candidates, key = { _, c -> c.parsed.dedupeKey }) { index, candidate ->
                        SmsCandidateRow(
                            candidate = candidate, data = data, lang = lang,
                            onToggle = {
                                candidates = candidates.mapIndexed { i, c ->
                                    if (i == index && !c.alreadyImported)
                                        c.copy(selected = !c.selected) else c
                                }
                            },
                            onPickCategory = { categoryPickerFor = index },
                        )
                    }
                }
            }
        }

        if (scanned && candidates.isNotEmpty()) {
            Surface(tonalElevation = 3.dp, shadowElevation = 4.dp) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceM),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            tr(lang, "${selected.size} selected", "تم اختيار ${selected.size}"),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        val net = selected.sumOf {
                            if (it.parsed.type == TxType.INCOME) it.parsed.amountCents
                            else -it.parsed.amountCents
                        }
                        Text(fmtMoney(net, currency, lang, showSign = true),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(
                        enabled = selected.isNotEmpty() && accountOptions.isNotEmpty(),
                        onClick = {
                            val txs = selected.map { c ->
                                Transaction(
                                    type = c.parsed.type,
                                    amountCents = c.parsed.amountCents,
                                    categoryId = c.categoryId,
                                    accountId = accountId,
                                    note = c.parsed.merchant.ifBlank { c.parsed.sender },
                                    merchant = c.parsed.merchant,
                                    dateEpochDay = c.parsed.dateEpochDay,
                                    source = "sms",
                                )
                            }
                            repo.addTransactions(txs)
                            selected.forEach { c ->
                                repo.learn(c.parsed.merchant, c.parsed.merchant, c.categoryId)
                            }
                            val importedKeys = selected.map { it.parsed.dedupeKey }.toSet()
                            candidates = candidates.map { c ->
                                if (c.parsed.dedupeKey in importedKeys)
                                    c.copy(alreadyImported = true, selected = false) else c
                            }
                            importedCount += txs.size
                            toast(context, S.t("saved_tx", lang))
                        },
                        modifier = Modifier.heightIn(min = 52.dp),
                    ) {
                        Text(S.t("import_selected", lang))
                        if (selected.isNotEmpty()) Text(" (${selected.size})")
                    }
                }
            }
        }
    }
    }

    categoryPickerFor?.let { index ->
        val candidate = candidates.getOrNull(index)
        if (candidate != null) {
            val options = data.categories
                .filter { it.type == candidate.parsed.type && !it.archived }
                .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name(lang) })
            AlertDialog(
                onDismissRequest = { categoryPickerFor = null },
                title = { Text(S.t("pick_category", lang)) },
                text = {
                    LazyColumn(Modifier.heightIn(max = 440.dp)) {
                        items(options, key = { it.id }) { cat ->
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .clickable {
                                        candidates = candidates.mapIndexed { i, c ->
                                            if (i == index) c.copy(categoryId = cat.id) else c
                                        }
                                        categoryPickerFor = null
                                    }
                                    .padding(vertical = Tokens.spaceS)
                                    .semantics { contentDescription = cat.name(lang) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconAvatar(cat.icon, cat.colorHex, size = 40,
                                    contentDescription = cat.name(lang))
                                Spacer(Modifier.width(Tokens.spaceM))
                                Text(cat.name(lang), style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.weight(1f))
                                if (cat.id == candidate.categoryId) Icon(
                                    Icons.Filled.Check, contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { categoryPickerFor = null },
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(S.t("cancel", lang))
                    }
                },
            )
        }
    }
}

@Composable
private fun SmsCandidateRow(
    candidate: SmsCandidate, data: AppData, lang: String,
    onToggle: () -> Unit, onPickCategory: () -> Unit,
) {
    val parsed = candidate.parsed
    val cat = data.category(candidate.categoryId)
    val title = parsed.merchant.ifBlank { parsed.sender }
        .ifBlank { tr(lang, "Bank message", "رسالة بنك") }
    AppCard(
        Modifier.fillMaxWidth().alpha(if (candidate.alreadyImported) 0.6f else 1f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = candidate.selected && !candidate.alreadyImported,
                onCheckedChange = { onToggle() },
                enabled = !candidate.alreadyImported,
                modifier = Modifier.size(48.dp)
                    .semantics { contentDescription = title },
            )
            IconAvatar(cat?.icon ?: "label", cat?.colorHex ?: "#5A6C7D",
                contentDescription = cat?.name(lang))
            Spacer(Modifier.width(Tokens.spaceM))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        dateLabel(LocalDate.ofEpochDay(parsed.dateEpochDay), lang),
                        parsed.sender.ifBlank { null },
                        if (candidate.alreadyImported) S.t("already_imported", lang) else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            MoneyText(
                if (parsed.type == TxType.INCOME) parsed.amountCents else -parsed.amountCents,
                data.settings.currency, lang,
                color = if (parsed.type == TxType.INCOME) incomeColor()
                else MaterialTheme.colorScheme.onSurface,
                showSign = parsed.type == TxType.INCOME,
            )
        }
        if (!candidate.alreadyImported) {
            Spacer(Modifier.height(Tokens.spaceS))
            Row(
                Modifier.padding(start = 48.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${S.t("suggested", lang)}: ", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                AssistChip(
                    onClick = onPickCategory,
                    label = { Text(cat?.name(lang) ?: S.t("pick_category", lang)) },
                    leadingIcon = {
                        Icon(iconFor(cat?.icon ?: "label"), contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = parseColor(cat?.colorHex ?: "#5A6C7D"))
                    },
                    modifier = Modifier.heightIn(min = 40.dp),
                )
            }
        }
    }
}

/** Reads up to 500 inbox messages, parses bank ones, dedupes vs existing txs. IO thread. */
private fun scanSmsInbox(context: Context, data: AppData): List<SmsCandidate> {
    val existing = data.liveTx()
    val seenKeys = mutableSetOf<String>()
    val out = mutableListOf<SmsCandidate>()
    val projection = arrayOf(
        Telephony.Sms.Inbox.ADDRESS, Telephony.Sms.Inbox.BODY, Telephony.Sms.Inbox.DATE,
    )
    runCatching {
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, projection, null, null,
            Telephony.Sms.Inbox.DATE + " DESC",
        )?.use { cursor ->
            val addressIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.Inbox.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.Inbox.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.Inbox.DATE)
            var read = 0
            while (cursor.moveToNext() && read < 500) {
                read++
                val body = cursor.getString(bodyIdx) ?: continue
                val sender = cursor.getString(addressIdx) ?: ""
                val dateMillis = cursor.getLong(dateIdx)
                val parsed = SmsParser.parse(body, sender, dateMillis) ?: continue
                if (!seenKeys.add(parsed.dedupeKey)) continue
                val already = existing.any { tx ->
                    tx.amountCents == parsed.amountCents &&
                        tx.dateEpochDay == parsed.dateEpochDay &&
                        tx.type == parsed.type &&
                        smsMatchesExisting(parsed, tx)
                }
                val suggestion = Categorizer.suggest(
                    listOf(parsed.merchant, parsed.raw).joinToString(" "),
                    parsed.type, data.learned, data.categories,
                )
                val categoryId = suggestion?.categoryId
                    ?: if (parsed.type == TxType.INCOME) "cat_other_income" else "cat_other"
                out += SmsCandidate(
                    parsed = parsed, categoryId = categoryId,
                    alreadyImported = already, selected = !already,
                )
            }
        }
    }
    return out
}

private fun smsMatchesExisting(parsed: ParsedSms, tx: Transaction): Boolean {
    val merchant = Categorizer.normalize(parsed.merchant)
    if (merchant.isBlank()) return tx.source == "sms"
    val txText = Categorizer.normalize(listOf(tx.merchant, tx.note).joinToString(" "))
    return txText.isNotBlank() && (txText.contains(merchant) || merchant.contains(txText.trim()))
}
