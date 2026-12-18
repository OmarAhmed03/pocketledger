package com.pocketledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.Account
import com.pocketledger.data.AppData
import com.pocketledger.data.Categorizer
import com.pocketledger.data.Fx
import com.pocketledger.data.Provider
import com.pocketledger.data.Providers
import com.pocketledger.data.RateFetcher
import com.pocketledger.data.Reports
import com.pocketledger.data.Repository
import com.pocketledger.data.Usage
import com.pocketledger.data.Valuation
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

private fun tr(lang: String, en: String, ar: String): String = if (lang == "ar") ar else en

fun accountTypeLabel(type: String, lang: String): String = when (type) {
    "cash" -> tr(lang, "Cash", "كاش")
    "bank" -> tr(lang, "Bank account", "حساب بنكي")
    "card" -> tr(lang, "Card", "كارت")
    "wallet" -> tr(lang, "Mobile wallet", "محفظة موبايل")
    "savings" -> tr(lang, "Savings", "توفير")
    "investment" -> tr(lang, "Investments", "استثمار")
    "crypto" -> tr(lang, "Crypto", "كريبتو")
    else -> tr(lang, "Other", "أخرى")
}

/** Name for an account id, or for a "new:<provider>" reference from a sentence. */
fun accountRefName(data: AppData, ref: String?, lang: String): String {
    if (ref == null) return "—"
    data.account(ref)?.let { return it.name }
    if (Providers.isNewRef(ref)) {
        val p = Providers.byKey(Providers.keyOfRef(ref))
        if (p != null) return p.name(lang) + tr(lang, " · new", " · جديد")
    }
    return ref
}

/** "just now", "5 min ago", "3 h ago", "2 days ago". */
fun ageLabel(epochMs: Long, lang: String, now: Long = System.currentTimeMillis()): String {
    val minutes = ((now - epochMs) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 2 -> tr(lang, "just now", "دلوقتي")
        minutes < 60 -> tr(lang, "$minutes min ago", "من $minutes دقيقة")
        minutes < 48 * 60 -> tr(lang, "${minutes / 60} h ago", "من ${minutes / 60} ساعة")
        else -> tr(lang, "${minutes / 1440} days ago", "من ${minutes / 1440} يوم")
    }
}

/** "updated today", "updated 3 days ago", "updated 16 Dec": when an investment's value was last set. */
fun updatedLabel(epochDay: Long, lang: String, today: Long = LocalDate.now().toEpochDay()): String {
    val days = (today - epochDay).coerceAtLeast(0)
    return when {
        days == 0L -> tr(lang, "updated today", "اتحدّثت النهارده")
        days == 1L -> tr(lang, "updated yesterday", "اتحدّثت امبارح")
        days < 7 -> tr(lang, "updated $days days ago", "اتحدّثت من $days أيام")
        else -> tr(lang, "updated ", "اتحدّثت ") + LocalDate.ofEpochDay(epochDay).format(
            DateTimeFormatter.ofPattern("d MMM", if (lang == "ar") Locale("ar", "EG") else Locale.ENGLISH))
    }
}

private fun rateText(rate: Double): String =
    if (rate >= 10) String.format(Locale.US, "%.2f", rate) else String.format(Locale.US, "%.4f", rate)

/** "$1 = EGP 49.50", using the currency's own symbol. */
fun rateLine(data: AppData, currency: String, lang: String): String? {
    val r = Fx.rate(data.settings, currency) ?: return null
    return "${fmtMoney(100, currency, lang)} = ${fmtMoney((r * 100).roundToLong(), data.settings.currency, lang)}"
}

private fun parseInputCents(raw: String): Long? {
    val v = Categorizer.normalize(raw).replace(",", "").replace(" ", "").replace("٬", "").replace("٫", ".")
        .toDoubleOrNull() ?: return null
    if (!v.isFinite()) return null
    return (v * 100).roundToLong()
}

private fun centsInput(cents: Long): String = when {
    cents % 100L == 0L -> (cents / 100).toString()
    else -> String.format(Locale.US, "%.2f", cents / 100.0)
}

/**
 * Exchange rates for the currencies the user's accounts hold. "Fetch today's
 * rate" asks a public rate file; typing a rate always works too.
 */
@Composable
fun RateDialog(repo: Repository, data: AppData, lang: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val main = Fx.code(data.settings.currency)
    val currencies = remember(data) { (Fx.foreignCurrencies(data) + "USD").distinct().filter { it != main } }
    val inputs = remember {
        mutableStateMapOf<String, String>().apply {
            currencies.forEach { c -> put(c, Fx.rate(data.settings, c)?.let(::rateText) ?: "") }
        }
    }
    var fetching by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var fetchedAt by remember { mutableStateOf<Long?>(null) }

    fun parsed(c: String): Double? = Categorizer.normalize(inputs[c] ?: "").replace(",", ".")
        .toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
    val valid = currencies.all { inputs[it].isNullOrBlank() || parsed(it) != null }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.CurrencyExchange, contentDescription = null) },
        title = { Text(tr(lang, "Exchange rates", "أسعار الصرف")) },
        text = {
            Column(
                Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Tokens.spaceM),
            ) {
                Text(
                    tr(lang, "Used to show everything in $main. Entries keep the rate of the day you add them.",
                        "بنستخدمها عشان نعرض كل حاجة بالـ$main. كل عملية بتحتفظ بسعر يوم ما سجلتها."),
                    style = MaterialTheme.typography.bodyMedium,
                )
                currencies.forEach { c ->
                    OutlinedTextField(
                        value = inputs[c] ?: "",
                        onValueChange = { v -> inputs[c] = v.filter { it.isDigit() || it in ".,٫" || it in "٠١٢٣٤٥٦٧٨٩" } },
                        label = { Text(tr(lang, "1 $c in $main", "١ $c بالـ$main")) },
                        singleLine = true,
                        isError = !inputs[c].isNullOrBlank() && parsed(c) == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                FilledTonalButton(
                    onClick = {
                        fetching = true; failed = false
                        scope.launch {
                            val rates = RateFetcher.fetch(main, currencies)
                            fetching = false
                            if (rates == null) failed = true
                            else {
                                rates.forEach { (c, r) -> inputs[c] = rateText(r) }
                                repo.setRates(rates, "auto")
                                fetchedAt = System.currentTimeMillis()
                            }
                        }
                    },
                    enabled = !fetching,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    if (fetching) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(tr(lang, "Fetch today's rate", "هات سعر النهارده"))
                }
                val status = when {
                    failed -> tr(lang, "Couldn't reach the rate service. Type the rate instead.",
                        "مقدرناش نوصل لخدمة الأسعار. اكتب السعر بنفسك.")
                    fetchedAt != null -> tr(lang, "Updated just now.", "اتحدث دلوقتي.")
                    data.settings.ratesUpdatedAt > 0 -> tr(lang, "Last updated ", "آخر تحديث ") +
                        ageLabel(data.settings.ratesUpdatedAt, lang) +
                        if (data.settings.ratesSource == "manual") tr(lang, " (typed in)", " (مكتوب يدوي)") else ""
                    else -> null
                }
                status?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = if (failed) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    tr(lang, "Fetching sends one request for public exchange rates. None of your data leaves the phone.",
                        "السعر بيتجاب بطلب واحد لأسعار صرف عامة. ولا حاجة من بياناتك بتخرج من الموبايل."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    // Only rates the user actually changed count as typed in.
                    val saved = repo.data.value.settings.rates
                    val changed = currencies.mapNotNull { c -> parsed(c)?.let { c to it } }
                        .filter { (c, r) -> saved[c]?.let { old -> abs(old - r) > 1e-4 * r } ?: true }
                        .toMap()
                    if (changed.isNotEmpty()) repo.setRates(changed, "manual")
                    onDismiss()
                },
                enabled = valid && !fetching,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(S.t("save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(S.t("cancel", lang)) }
        },
    )
}

/**
 * "Update value": the user types what Thndr/Bybit shows today; the difference
 * is recorded as a gain or loss, never as income or spending.
 */
@Composable
fun ValueDialog(repo: Repository, data: AppData, account: Account, lang: String, onDismiss: () -> Unit) {
    val currency = account.currencyOr(data.settings.currency)
    val current = remember(data) { Reports.accountBalance(data, account.id) }
    var text by remember { mutableStateOf(if (current > 0) centsInput(current) else "") }
    val cents = parseInputCents(text)
    val diff = cents?.let { it - current }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "Update value · ${account.name}", "تحديث القيمة · ${account.name}")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Tokens.spaceM)) {
                Text(
                    tr(lang, "Type what ${account.name} shows now. The change is saved as a gain or loss and stays out of income and spending.",
                        "اكتب القيمة اللي ظاهرة في ${account.name} دلوقتي. الفرق بيتسجل ربح أو خسارة ومش بيتحسب دخل أو مصروف."),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    tr(lang, "Tracked now: ", "المسجل دلوقتي: ") + fmtMoney(current, currency, lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter { it.isDigit() || it in ".,٫" || it in "٠١٢٣٤٥٦٧٨٩" } },
                    label = { Text(tr(lang, "Value now", "القيمة دلوقتي")) },
                    suffix = { Text(currency) },
                    singleLine = true,
                    isError = text.isNotBlank() && cents == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (diff != null && diff != 0L) {
                    Text(
                        fmtMoney(diff, currency, lang, showSign = true) + " " +
                            if (diff > 0) tr(lang, "gain", "ربح") else tr(lang, "loss", "خسارة"),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (diff > 0) incomeColor() else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    cents?.let { repo.setAccountValue(account.id, it) }
                    onDismiss()
                },
                enabled = cents != null && cents >= 0,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(S.t("save", lang)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(S.t("cancel", lang)) }
        },
    )
}

/** One-tap chips that add the user's banks and apps from templates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProviderChips(providers: List<Provider>, lang: String, onAdd: (Provider) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Tokens.spaceS),
        verticalArrangement = Arrangement.spacedBy(Tokens.spaceXs),
    ) {
        providers.forEach { p ->
            AssistChip(
                onClick = { onAdd(p) },
                label = { Text(p.name(lang) + if (p.currency.isNotBlank()) " · ${p.currency}" else "") },
                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, Modifier.size(16.dp)) },
            )
        }
    }
}

/**
 * Home's "Your money": accounts grouped into everyday money and investments,
 * busiest first, each in its own currency with the converted value beside it.
 * Empty, unused accounts step aside until needed.
 */
@Composable
fun AccountsOverview(
    data: AppData,
    lang: String,
    onUpdateValue: (Account) -> Unit,
    onAddProvider: (Provider) -> Unit,
    onOpenRates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val main = data.settings.currency
    val visible = remember(data) { Usage.visibleAccounts(data) }
    val all = remember(data) { Usage.rankedAccounts(data) }
    var showAll by remember { mutableStateOf(false) }
    val shown = if (showAll) all else visible
    val everyday = shown.filter { !it.isInvestment }
    val investments = shown.filter { it.isInvestment }
    val hidden = all.size - visible.size
    // Offer the user's banks and apps until they have added a few of them.
    val missing = remember(data) { Providers.missing(data) }
    val providerAccounts = all.count { it.provider.isNotBlank() }

    Surface(
        shape = RoundedCornerShape(Tokens.radiusL),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = Tokens.spaceS)) {
            if (everyday.isNotEmpty()) {
                if (investments.isNotEmpty()) GroupLabel(tr(lang, "Everyday money", "فلوس اليوم"), everyday, data, lang)
                everyday.forEachIndexed { i, acc ->
                    if (i > 0) RowDivider()
                    AccountLine(acc, data, lang, onUpdateValue = null)
                }
            }
            if (investments.isNotEmpty()) {
                if (everyday.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = Tokens.spaceXs))
                GroupLabel(tr(lang, "Investments", "استثمارات"), investments, data, lang)
                investments.forEachIndexed { i, acc ->
                    if (i > 0) RowDivider()
                    AccountLine(acc, data, lang, onUpdateValue = { onUpdateValue(acc) })
                }
            }
            val missingRates = remember(data) { Reports.missingRates(data) }
            if (missingRates.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onOpenRates)
                        .padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.CurrencyExchange, contentDescription = null,
                        tint = warningColor(), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Tokens.spaceS))
                    Text(
                        tr(lang, "Set the ${missingRates.joinToString()} rate to count it in your total",
                            "حدد سعر ${missingRates.joinToString()} عشان يتحسب في الإجمالي"),
                        style = MaterialTheme.typography.bodySmall,
                        color = warningColor(),
                    )
                }
            }
            if (hidden > 0 || showAll) {
                TextButton(
                    onClick = { showAll = !showAll },
                    modifier = Modifier.padding(horizontal = Tokens.spaceS),
                ) {
                    Icon(if (showAll) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(Tokens.spaceXs))
                    Text(
                        if (showAll) tr(lang, "Show fewer", "اعرض أقل")
                        else tr(lang, "$hidden unused · show", "$hidden مش مستخدم · اعرض"),
                    )
                }
            }
            if (missing.isNotEmpty() && providerAccounts < 3) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = Tokens.spaceXs))
                Column(Modifier.padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS)) {
                    Text(
                        tr(lang, "Where else do you keep money?", "بتحط فلوسك فين كمان؟"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        tr(lang, "Or just name it in a sentence: \"paid 200 with Telda\".",
                            "أو اكتب اسمه في جملة: \"دفعت ٢٠٠ بتلدا\"."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(Tokens.spaceS))
                    ProviderChips(missing, lang, onAddProvider)
                }
            }
        }
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(
    modifier = Modifier.padding(start = 64.dp, end = Tokens.spaceL),
    color = MaterialTheme.colorScheme.outlineVariant,
)

@Composable
private fun GroupLabel(title: String, accounts: List<Account>, data: AppData, lang: String) {
    val total = accounts.sumOf { Reports.accountBalanceInMain(data, it) ?: 0L }
    Row(
        Modifier.fillMaxWidth().padding(start = Tokens.spaceL, end = Tokens.spaceL, top = Tokens.spaceS, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(fmtMoney(total, data.settings.currency, lang),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AccountLine(acc: Account, data: AppData, lang: String, onUpdateValue: (() -> Unit)?, onClick: (() -> Unit)? = null) {
    val main = data.settings.currency
    val currency = acc.currencyOr(main)
    val balance = Reports.accountBalance(data, acc.id)
    val inMain = Reports.accountBalanceInMain(data, acc)
    val holding = if (acc.isInvestment) Valuation.holding(data, acc.id) else null
    // Kept short so it fits one line beside the balance and the gain: whole units for the
    // conversion, and for an investment its last value update instead of its type.
    val approx = if (Fx.code(currency) != Fx.code(main) && inMain != null)
        "≈ " + fmtMoney(Math.round(inMain / 100.0) * 100, main, lang) else null
    val updated = holding?.lastUpdateEpochDay?.let { updatedLabel(it, lang) }
    val subtitle = (if (updated != null) listOfNotNull(approx, updated)
        else listOfNotNull(accountTypeLabel(acc.type, lang), approx)).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = Tokens.spaceL, vertical = Tokens.spaceS)
            .semantics { contentDescription = "${acc.name}, ${fmtMoney(balance, currency, lang)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAvatar(acc.icon, acc.colorHex, size = 36)
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(acc.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(balance, currency, lang, style = MaterialTheme.typography.titleSmall,
                color = if (balance < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (holding != null && holding.gainCents != 0L) {
                val pct = holding.returnFraction?.let { " (${String.format(Locale.US, "%+.1f", it * 100)}%)" } ?: ""
                Text(
                    fmtMoney(holding.gainCents, currency, lang, showSign = true) + pct,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (holding.gainCents > 0) incomeColor() else MaterialTheme.colorScheme.error,
                )
            }
        }
        if (onUpdateValue != null) {
            Spacer(Modifier.width(Tokens.spaceXs))
            androidx.compose.material3.IconButton(onClick = onUpdateValue) {
                Icon(Icons.Filled.Edit, contentDescription = tr(lang, "Update value", "تحديث القيمة"),
                    tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** The rate line under the hero balance: "$1 = EGP 49.50 · 2 h ago", tap to update. */
@Composable
fun HeroRateLine(data: AppData, lang: String, contentColor: Color, onClick: () -> Unit) {
    val foreign = remember(data) { Fx.foreignCurrencies(data) }
    if (foreign.isEmpty()) return
    val missing = remember(data) { Reports.missingRates(data) }
    val text = if (missing.isNotEmpty()) {
        tr(lang, "Tap to set the ${missing.joinToString()} rate", "دوس عشان تحدد سعر ${missing.joinToString()}")
    } else {
        val c = foreign.first()
        (rateLine(data, c, lang) ?: "") +
            if (data.settings.ratesUpdatedAt > 0) " · " + ageLabel(data.settings.ratesUpdatedAt, lang) else ""
    }
    Row(
        Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CurrencyExchange, contentDescription = null, tint = contentColor,
            modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(Tokens.spaceXs))
        Text(text, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = contentColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
