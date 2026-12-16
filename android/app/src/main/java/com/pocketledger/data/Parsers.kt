package com.pocketledger.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

data class ParsedSms(
    val type: String, val amountCents: Long, val merchant: String,
    val dateEpochDay: Long, val raw: String, val sender: String,
    val dedupeKey: String,
)

object SmsParser {
    private val expenseHints = listOf("debited", "debit", "purchase", "payment", "paid", "withdrawal",
        "withdrawn", "charged", "spent", "خصم", "شراء", "دفع", "سحب", "تم خصم", "مدين")
    private val incomeHints = listOf("credited", "credit", "deposit", "received", "salary", "transfer received",
        "إضافة", "اضافة", "ايداع", "إيداع", "تم إضافة", "استلام", "مرتب", "دائن")
    private val amountRe = Regex("""(?:EGP|LE|L\.E\.?|جنيه|ج\.م\.?)?\s*([\d,]+(?:\.\d{1,2})?)\s*(?:EGP|LE|L\.E\.?|جنيه|ج\.م\.?)?""")

    fun parse(body: String, sender: String, dateMillis: Long): ParsedSms? {
        val norm = Categorizer.normalize(body)
        val isExpense = expenseHints.any { norm.contains(Categorizer.normalize(it)) }
        val isIncome = incomeHints.any { norm.contains(Categorizer.normalize(it)) }
        if (!isExpense && !isIncome) return null
        // Prefer an amount adjacent to a currency marker; else first plausible amount.
        val currencyAmount = Regex("""(?:egp|le|l\.e\.?|جنيه|ج\.م\.?)\s*([\d,]+(?:\.\d{1,2})?)|([\d,]+(?:\.\d{1,2})?)\s*(?:egp|le|l\.e\.?|جنيه|ج\.م\.?)""")
            .find(norm)
        val amountStr = currencyAmount?.let { it.groupValues[1].ifBlank { it.groupValues[2] } }
            ?: amountRe.findAll(norm).map { it.groupValues[1] }
                .firstOrNull { it.replace(",", "").toDoubleOrNull()?.let { v -> v >= 1 } == true }
            ?: return null
        val amount = amountStr.replace(",", "").toDoubleOrNull() ?: return null
        if (amount <= 0) return null
        val merchant = extractMerchant(body)
        val date = Instant.ofEpochMilli(dateMillis).atZone(ZoneId.systemDefault()).toLocalDate()
        return ParsedSms(
            type = if (isIncome && !isExpense) TxType.INCOME else TxType.EXPENSE,
            amountCents = (amount * 100).roundToLong(),
            merchant = merchant,
            dateEpochDay = date.toEpochDay(),
            raw = body, sender = sender,
            dedupeKey = "${sender.lowercase()}|${dateMillis}|${(amount * 100).roundToLong()}",
        )
    }

    private fun extractMerchant(body: String): String {
        val patterns = listOf(
            Regex("""(?i)(?:at|from|to)\s+([A-Za-z0-9&'.\- ]{2,40}?)(?:\s+on\s|\s+for\s|[.,;]|$)"""),
            Regex("""(?:من|لدى|عند)\s+([^\d.,;]{2,40})"""),
        )
        for (p in patterns) p.find(body)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.length >= 2 && !it.contains("card", true) && !it.contains("account", true) }
            ?.let { return it }
        return ""
    }
}

data class ParsedReceipt(val amountCents: Long?, val merchant: String, val dateEpochDay: Long?, val rawText: String)

object ReceiptParser {
    fun parse(ocrText: String): ParsedReceipt {
        val lines = ocrText.lines().map { it.trim() }.filter { it.isNotBlank() }
        val norm = Categorizer.normalize(ocrText)
        // Total: number on a line mentioning total/الإجمالي, else largest plausible amount.
        val totalLine = lines.lastOrNull { l ->
            val n = Categorizer.normalize(l)
            listOf("total", "grand total", "amount due", "الاجمالي", "الإجمالي", "المجموع", "المبلغ المستحق")
                .any { n.contains(Categorizer.normalize(it)) }
        }
        fun amountsIn(s: String): List<Double> =
            Regex("""[\d,]+(?:\.\d{1,2})?""").findAll(Categorizer.normalize(s))
                .mapNotNull { it.value.replace(",", "").toDoubleOrNull() }
                .filter { it in 1.0..1_000_000.0 }.toList()
        val amount = totalLine?.let { amountsIn(it).maxOrNull() }
            ?: amountsIn(ocrText).maxOrNull()
        val date = extractDate(norm)
        val merchant = lines.firstOrNull { l ->
            l.length in 3..40 && l.any { it.isLetter() } &&
                !listOf("receipt", "invoice", "فاتورة", "ايصال", "إيصال").any { Categorizer.normalize(l).contains(it) }
        } ?: ""
        return ParsedReceipt(amount?.let { (it * 100).roundToLong() }, merchant, date?.toEpochDay(), ocrText)
    }

    private fun extractDate(norm: String): LocalDate? {
        val patterns = listOf(
            Regex("""(\d{4})[-/](\d{1,2})[-/](\d{1,2})""") to listOf(1, 2, 3),
            Regex("""(\d{1,2})[-/](\d{1,2})[-/](\d{4})""") to listOf(3, 2, 1),
            Regex("""(\d{1,2})[-/](\d{1,2})[-/](\d{2})\b""") to listOf(3, 2, 1),
        )
        for ((re, order) in patterns) {
            val m = re.find(norm) ?: continue
            val y = m.groupValues[order[0]].toInt().let { if (it < 100) it + 2000 else it }
            val mo = m.groupValues[order[1]].toInt(); val d = m.groupValues[order[2]].toInt()
            runCatching { return LocalDate.of(y, mo, d) }
        }
        return null
    }
}
