package com.pocketledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketledger.data.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun iconFor(key: String): ImageVector = when (key) {
    "payments" -> Icons.Filled.Payments
    "account_balance" -> Icons.Filled.AccountBalance
    "credit_card" -> Icons.Filled.CreditCard
    "wallet" -> Icons.Filled.AccountBalanceWallet
    "restaurant" -> Icons.Filled.Restaurant
    "shopping_cart" -> Icons.Filled.ShoppingCart
    "directions_car" -> Icons.Filled.DirectionsCar
    "home" -> Icons.Filled.Home
    "receipt_long" -> Icons.Filled.ReceiptLong
    "medical_services" -> Icons.Filled.MedicalServices
    "shopping_bag" -> Icons.Filled.ShoppingBag
    "movie" -> Icons.Filled.Movie
    "school" -> Icons.Filled.School
    "family_restroom" -> Icons.Filled.FamilyRestroom
    "flight" -> Icons.Filled.Flight
    "checkroom" -> Icons.Filled.Checkroom
    "content_cut" -> Icons.Filled.ContentCut
    "fitness_center" -> Icons.Filled.FitnessCenter
    "pets" -> Icons.Filled.Pets
    "redeem" -> Icons.Filled.Redeem
    "gavel" -> Icons.Filled.Gavel
    "work" -> Icons.Filled.Work
    "subscriptions" -> Icons.Filled.Subscriptions
    "laptop_mac" -> Icons.Filled.LaptopMac
    "business" -> Icons.Filled.Business
    "trending_up" -> Icons.Filled.TrendingUp
    "undo" -> Icons.Filled.Undo
    "star" -> Icons.Filled.Star
    "attach_money" -> Icons.Filled.AttachMoney
    "savings" -> Icons.Filled.Savings
    "swap_horiz" -> Icons.Filled.SwapHoriz
    "handshake" -> Icons.Filled.Handshake
    "phone_android" -> Icons.Filled.PhoneAndroid
    "show_chart" -> Icons.Filled.ShowChart
    "currency_exchange" -> Icons.Filled.CurrencyExchange
    else -> Icons.Filled.Label
}

val iconChoices = listOf("label", "restaurant", "shopping_cart", "directions_car", "home", "receipt_long",
    "medical_services", "shopping_bag", "movie", "school", "flight", "checkroom", "fitness_center",
    "pets", "redeem", "work", "subscriptions", "savings", "payments", "credit_card", "account_balance",
    "wallet", "star", "trending_up", "phone_android", "show_chart", "currency_exchange")
val colorChoices = listOf("#276749", "#2B6CB0", "#553C9A", "#C05621", "#B83280", "#2C7A7B",
    "#B7791F", "#C53030", "#4A5568", "#3C4A8A", "#795548", "#4C7A34")

@Composable
fun IconAvatar(iconKey: String, colorHex: String, size: Int = 44, contentDescription: String? = null) {
    val color = parseColor(colorHex)
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(color.copy(alpha = 0.14f))
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(iconFor(iconKey), contentDescription = null, tint = color, modifier = Modifier.size((size * 0.52).dp))
    }
}

@Composable
fun MoneyText(cents: Long, currency: String, lang: String, modifier: Modifier = Modifier,
              style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
              color: Color = MaterialTheme.colorScheme.onSurface, showSign: Boolean = false) {
    Text(fmtMoney(cents, currency, lang, showSign), modifier = modifier, style = style.copy(
        fontFeatureSettings = "tnum"), color = color, maxLines = 1)
}

@Composable
fun SectionHeader(title: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = Tokens.spaceL, bottom = Tokens.spaceS),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(actionLabel) }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String,
               actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Tokens.spaceXl, vertical = Tokens.spaceXxl),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(Tokens.spaceL))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Tokens.spaceXs))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(Tokens.spaceL))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

fun dateLabel(date: LocalDate, lang: String): String {
    val today = LocalDate.now()
    return when (date) {
        today -> S.t("today", lang)
        today.minusDays(1) -> S.t("yesterday", lang)
        else -> date.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy",
            if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG")))
    }
}

@Composable
fun TxRow(tx: Transaction, data: AppData, lang: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cat = data.category(tx.categoryId)
    val acc = data.account(tx.accountId)
    val isTransfer = tx.type == TxType.TRANSFER
    val isValue = tx.type in TxType.valueTypes
    val main = data.settings.currency
    val currency = acc?.currencyOr(main) ?: main
    val title = when {
        isTransfer -> S.t("transfer", lang)
        isValue -> if (lang == "ar") "تحديث القيمة" else "Value update"
        tx.merchant.isNotBlank() -> tx.merchant
        tx.note.isNotBlank() -> tx.note
        else -> cat?.name(lang) ?: ""
    }
    val subtitle = listOfNotNull(
        if (isTransfer) "${acc?.name ?: ""} → ${data.account(tx.toAccountId)?.name ?: ""}"
        else if (isValue) acc?.name
        else cat?.name(lang),
        if (!isTransfer && !isValue) acc?.name else null,
        // A transfer between currencies: what arrived on the other side.
        tx.toAmountCents?.let { fmtMoney(it, data.account(tx.toAccountId)?.currencyOr(main) ?: main, lang) },
        if (tx.note.isNotBlank() && tx.merchant.isNotBlank()) tx.note else null,
    ).joinToString(" · ")
    Row(modifier.fillMaxWidth().clickable(onClick = onClick)
        .padding(horizontal = Tokens.spaceL, vertical = 10.dp)
        .semantics { contentDescription = "$title $subtitle" },
        verticalAlignment = Alignment.CenterVertically) {
        if (isTransfer) IconAvatar("swap_horiz", "#4A5568")
        else if (isValue) IconAvatar(if (tx.type == TxType.GAIN) "trending_up" else "show_chart",
            if (tx.type == TxType.GAIN) "#2F855A" else "#C53030")
        else IconAvatar(cat?.icon ?: "label", cat?.colorHex ?: "#5A6C7D", contentDescription = cat?.name(lang))
        Spacer(Modifier.width(Tokens.spaceM))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Tokens.spaceS))
        val moneyIn = tx.type == TxType.INCOME || tx.type == TxType.LOAN_IN || tx.type == TxType.REPAY_IN ||
            tx.type == TxType.GAIN
        val signed = if (moneyIn) tx.amountCents else -tx.amountCents
        MoneyText(if (isTransfer) tx.amountCents else signed, currency, lang,
            color = if (moneyIn) incomeColor() else MaterialTheme.colorScheme.onSurface,
            showSign = moneyIn)
    }
}

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
            content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Tokens.radiusL)
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    val border = if (LocalLifeLook.current) null
        else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors,
        border = border, elevation = CardDefaults.cardElevation(0.dp)) {
        Column(Modifier.padding(Tokens.spaceL), content = content)
    } else Card(modifier = modifier, shape = shape, colors = colors, border = border,
        elevation = CardDefaults.cardElevation(0.dp)) {
        Column(Modifier.padding(Tokens.spaceL), content = content)
    }
}

@Composable
fun SegmentedChoice(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit,
                    modifier: Modifier = Modifier) {
    Row(modifier.clip(RoundedCornerShape(Tokens.radiusM))
        .background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, label) ->
            val isSel = value == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(Tokens.radiusS))
                .background(if (isSel) MaterialTheme.colorScheme.surface else Color.Transparent)
                .clickable { onSelect(value) }
                .padding(vertical = 10.dp)
                .semantics { contentDescription = label },
                contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge,
                    color = if (isSel) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun BudgetProgress(fraction: Double, over: Boolean, modifier: Modifier = Modifier) {
    val color = when { over -> MaterialTheme.colorScheme.error
        fraction >= 0.85 -> warningColor(); else -> MaterialTheme.colorScheme.primary }
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0.0, 1.0).toFloat() },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
        color = color, trackColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}
