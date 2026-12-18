package com.pocketledger.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.pocketledger.data.AppData
import com.pocketledger.data.Period
import com.pocketledger.data.Reports
import com.pocketledger.data.TxType
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Export + share. Files are written to cacheDir/exports and shared through
 * FileProvider ("com.pocketledger.fileprovider"). Nothing leaves the phone
 * until the user picks a destination in the system share sheet.
 */

private const val FILE_PROVIDER_AUTHORITY = "com.pocketledger.fileprovider"

private fun exportDir(context: Context): File =
    File(context.cacheDir, "exports").apply { mkdirs() }

private fun timestamp(): String =
    java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(java.util.Date())

private fun shareFileIntent(context: Context, file: File, mimeType: String, subject: String): Intent {
    val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
    return Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = ClipData.newUri(context.contentResolver, file.name, uri)
    }
}

/** Wrap [intent] in the system chooser and start it. */
fun shareIntent(context: Context, intent: Intent, lang: String) {
    val chooser = Intent.createChooser(intent, S.t("share", lang)).apply {
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
}

// ---------------------------------------------------------------- CSV

private fun csvField(value: String): String =
    if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
        "\"" + value.replace("\"", "\"\"") + "\""
    else value

/**
 * All live transactions, oldest first.
 * Columns: date,type,amount,currency,category,account,note,merchant,amount_main
 * Amount is in major units of the account's currency with two decimals,
 * signed (income and gains positive, the rest negative); amount_main is the
 * same in the main currency, so a spreadsheet SUM of it nets correctly.
 */
fun exportCsv(context: Context, data: AppData, lang: String): Intent {
    val currency = data.settings.currency
    val rows = data.liveTx()
        .sortedWith(compareBy({ it.dateEpochDay }, { it.createdAt }))
    val sb = StringBuilder()
    sb.append('\uFEFF') // BOM so Excel opens Arabic text as UTF-8
    sb.append("date,type,amount,currency,category,account,note,merchant,amount_main\n")
    for (tx in rows) {
        val positive = tx.type == TxType.INCOME || tx.type == TxType.GAIN
        val signedCents = if (positive) tx.amountCents else -tx.amountCents
        val amount = String.format(Locale.US, "%.2f", signedCents / 100.0)
        val signedMain = if (positive) tx.reportCents else -tx.reportCents
        val amountMain = String.format(Locale.US, "%.2f", signedMain / 100.0)
        val txCurrency = data.account(tx.accountId)?.currencyOr(currency) ?: currency
        val category = if (tx.type == TxType.TRANSFER) S.t("transfer", lang)
            else data.category(tx.categoryId)?.name(lang) ?: ""
        val account = if (tx.type == TxType.TRANSFER)
            "${data.account(tx.accountId)?.name ?: ""} -> ${data.account(tx.toAccountId)?.name ?: ""}"
        else data.account(tx.accountId)?.name ?: ""
        sb.append(
            listOf(
                tx.date.toString(), tx.type, amount, txCurrency,
                category, account, tx.note, tx.merchant, amountMain,
            ).joinToString(",") { csvField(it) }
        ).append('\n')
    }
    val file = File(exportDir(context), "pocketledger-${timestamp()}.csv")
    file.writeText(sb.toString(), Charsets.UTF_8)
    return shareFileIntent(context, file, "text/csv", "PocketLedger CSV")
}

// ---------------------------------------------------------------- backup

/** Share a JSON backup produced by Repository.exportJson(). */
fun exportBackup(context: Context, json: String): Intent {
    val file = File(exportDir(context), "pocketledger-backup-${timestamp()}.json")
    file.writeText(json, Charsets.UTF_8)
    return shareFileIntent(context, file, "application/json", "PocketLedger backup")
}

// ---------------------------------------------------------------- PDF

/**
 * One-to-two page A4 report for the current month: summary, category table,
 * biggest expenses, budgets. Clean typography, solid colour only, no emoji.
 * Safe on empty data (sections render their empty message instead).
 */
fun exportPdfReport(context: Context, data: AppData, lang: String): Intent {
    val currency = data.settings.currency
    val locale = if (lang == "ar") Locale("ar", "EG") else Locale("en", "EG")
    val ym = YearMonth.now()
    val period = Period.month(ym)
    val summary = Reports.summary(data.transactions, period)
    val slices = Reports.byCategory(data.transactions, period).take(8)
    val top = Reports.topExpenses(data.transactions, period, limit = 5)
    val budgets = Reports.budgetStatuses(data, ym).take(6)
    val monthLabel = ym.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))

    val doc = PdfDocument()
    try {
        val pdf = PdfLayout(doc, lang)
        pdf.startFirstPage(
            title = "PocketLedger",
            subtitle = "${S.t("reports_title", lang)} · $monthLabel",
        )

        // ---- Summary boxes: income / expenses / net
        pdf.section(S.t("summary", lang))
        pdf.summaryBoxes(
            listOf(
                Triple(S.t("income", lang), fmtMoney(summary.incomeCents, currency, lang), PdfLayout.INCOME),
                Triple(S.t("expenses", lang), fmtMoney(summary.expenseCents, currency, lang), PdfLayout.SLATE),
                Triple(
                    S.t("net", lang),
                    fmtMoney(summary.netCents, currency, lang, showSign = summary.netCents > 0),
                    if (summary.netCents >= 0) PdfLayout.INCOME else PdfLayout.DANGER,
                ),
            )
        )
        val savingsPct = (summary.savingsRate * 100).roundToLong()
        pdf.statLine(
            listOf(
                "${S.t("savings_rate", lang)}: ${fmtNumber(savingsPct.toDouble(), lang)}" +
                    if (lang == "ar") "٪" else "%",
                "${S.t("avg_daily", lang)}: ${fmtMoney(summary.avgDailyExpenseCents, currency, lang)}",
                "${S.t("no_spend_days", lang)}: ${fmtNumber(summary.noSpendDays.toDouble(), lang)}",
                "${fmtNumber(summary.txCount.toDouble(), lang)} ${S.t("transactions_count", lang)}",
            ).joinToString("   ·   ")
        )

        // ---- Category table
        if (pdf.section(S.t("by_category", lang), minSpace = 120f)) {
            if (slices.isEmpty()) {
                pdf.emptyLine(S.t("no_transactions", lang))
            } else {
                pdf.tableHeader(
                    listOf(
                        S.t("category", lang),
                        S.t("transactions_count", lang),
                        if (lang == "ar") "النسبة" else "Share",
                        S.t("amount", lang),
                    )
                )
                for (slice in slices) {
                    val cat = data.category(slice.categoryId)
                    if (!pdf.tableRow(
                            dotColorHex = cat?.colorHex,
                            cells = listOf(
                                cat?.name(lang) ?: slice.categoryId,
                                fmtNumber(slice.count.toDouble(), lang),
                                fmtNumber(slice.share * 100.0, lang) + if (lang == "ar") "٪" else "%",
                                fmtMoney(slice.amountCents, currency, lang),
                            ),
                        )
                    ) break
                }
            }
        }

        // ---- Biggest expenses
        if (pdf.section(S.t("top_expenses", lang), minSpace = 100f)) {
            if (top.isEmpty()) {
                pdf.emptyLine(S.t("no_transactions", lang))
            } else {
                val dateFmt = DateTimeFormatter.ofPattern("d MMM", locale)
                for (tx in top) {
                    val label = tx.merchant.ifBlank { tx.note }
                        .ifBlank { data.category(tx.categoryId)?.name(lang) ?: "" }
                    if (!pdf.expenseRow(
                            date = tx.date.format(dateFmt),
                            label = label,
                            category = data.category(tx.categoryId)?.name(lang) ?: "",
                            amount = fmtMoney(tx.reportCents, currency, lang),
                        )
                    ) break
                }
            }
        }

        // ---- Budgets
        if (pdf.section(S.t("budget_vs_actual", lang), minSpace = 90f)) {
            if (budgets.isEmpty()) {
                pdf.emptyLine(S.t("no_budget", lang))
            } else {
                for (status in budgets) {
                    val name = status.budget.categoryId
                        ?.let { data.category(it)?.name(lang) ?: it }
                        ?: S.t("overall", lang)
                    val pct = (status.fraction * 100).roundToLong()
                    if (!pdf.budgetRow(
                            name = name,
                            detail = "${fmtMoney(status.spentCents, currency, lang)} / " +
                                "${fmtMoney(status.budget.amountCents, currency, lang)}" +
                                "  ·  ${fmtNumber(pct.toDouble(), lang)}" +
                                (if (lang == "ar") "٪" else "%") +
                                if (status.over) "  ·  ${S.t("over_budget", lang)}" else "",
                            fraction = status.fraction.toFloat(),
                            over = status.over,
                        )
                    ) break
                }
            }
        }

        pdf.finish()
        val file = File(exportDir(context), "pocketledger-report-${timestamp()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        return shareFileIntent(
            context, file, "application/pdf",
            "PocketLedger ${S.t("reports_title", lang)} $monthLabel",
        )
    } finally {
        doc.close()
    }
}

/**
 * Minimal two-page layout engine for the PDF report. A4 at 72dpi,
 * 48pt margins, footer with page number. Rows that would overflow the
 * second page are dropped by returning false from the row methods.
 */
private class PdfLayout(private val doc: PdfDocument, private val lang: String) {
    companion object {
        const val PAGE_W = 595
        const val PAGE_H = 842
        const val MARGIN = 48f
        val INCOME: Int = AndroidColor.rgb(0x1E, 0x7A, 0x4C)
        val DANGER: Int = AndroidColor.rgb(0xB3, 0x26, 0x1E)
        val WARNING: Int = AndroidColor.rgb(0x9A, 0x67, 0x00)
        val SLATE: Int = AndroidColor.rgb(0x44, 0x52, 0x4A)
        private val PRIMARY: Int = AndroidColor.rgb(0x14, 0x53, 0x2D)
        private val INK: Int = AndroidColor.rgb(0x17, 0x1B, 0x18)
        private val MUTED: Int = AndroidColor.rgb(0x5A, 0x6C, 0x63)
        private val LINE: Int = AndroidColor.rgb(0xDC, 0xE3, 0xDC)
        private val ROW_ALT: Int = AndroidColor.rgb(0xF2, 0xF5, 0xF2)
        private val WHITE: Int = AndroidColor.WHITE
    }

    private val rtl = lang == "ar"
    private val contentW = PAGE_W - MARGIN * 2
    private val bottomLimit = PAGE_H - 58f
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var pageNumber = 0
    private var y = 0f
    private var rowAlt = false

    private fun paint(size: Float, color: Int, bold: Boolean = false) = Paint().apply {
        isAntiAlias = true
        textSize = size
        this.color = color
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
    private val titlePaint = paint(22f, WHITE, bold = true)
    private val subtitlePaint = paint(11f, WHITE)
    private val sectionPaint = paint(14f, INK, bold = true)
    private val bodyPaint = paint(11f, INK)
    private val bodyBoldPaint = paint(11f, INK, bold = true)
    private val smallPaint = paint(9.5f, MUTED)
    private val headerPaint = paint(9f, MUTED, bold = true)
    private val fillPaint = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val linePaint = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeWidth = 0.75f }

    private val startX get() = if (rtl) PAGE_W - MARGIN else MARGIN
    private val endX get() = if (rtl) MARGIN else PAGE_W - MARGIN
    private val startAlign get() = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
    private val endAlign get() = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
    private fun mirrorX(x: Float) = if (rtl) PAGE_W - x else x

    private fun drawText(text: String, x: Float, baseline: Float, p: Paint, align: Paint.Align) {
        p.textAlign = align
        canvas?.drawText(text, x, baseline, p)
    }

    private fun fit(text: String, p: Paint, maxWidth: Float): String {
        if (p.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val count = p.breakText(text, true, (maxWidth - p.measureText(ellipsis)).coerceAtLeast(0f), null)
        return if (count <= 0) ellipsis else text.substring(0, count) + ellipsis
    }

    fun startFirstPage(title: String, subtitle: String) {
        pageNumber = 1
        page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create())
        canvas = page!!.canvas
        fillPaint.color = PRIMARY
        canvas?.drawRect(0f, 0f, PAGE_W.toFloat(), 84f, fillPaint)
        drawText(title, startX, 42f, titlePaint, startAlign)
        subtitlePaint.alpha = 220
        drawText(subtitle, startX, 64f, subtitlePaint, startAlign)
        subtitlePaint.alpha = 255
        y = 118f
    }

    private fun startNextPage() {
        finishCurrentPage()
        pageNumber++
        page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create())
        canvas = page!!.canvas
        drawText("PocketLedger", startX, 52f, paint(12f, PRIMARY, bold = true), startAlign)
        linePaint.color = LINE
        canvas?.drawLine(MARGIN, 62f, PAGE_W - MARGIN, 62f, linePaint)
        y = 92f
    }

    private fun finishCurrentPage() {
        val c = canvas ?: return
        linePaint.color = LINE
        c.drawLine(MARGIN, PAGE_H - 44f, PAGE_W - MARGIN, PAGE_H - 44f, linePaint)
        val generated = LocalDate.now().format(
            DateTimeFormatter.ofPattern("d MMM yyyy", if (rtl) Locale("ar", "EG") else Locale("en", "EG"))
        )
        drawText("PocketLedger · $generated", startX, PAGE_H - 28f, smallPaint, startAlign)
        drawText(
            fmtNumber(pageNumber.toDouble(), lang),
            endX, PAGE_H - 28f, smallPaint, endAlign,
        )
        page?.let { doc.finishPage(it) }
        page = null
        canvas = null
    }

    /** True if [space] fits here (starting page 2 if needed); false past page 2. */
    private fun ensure(space: Float): Boolean {
        if (y + space <= bottomLimit) return true
        if (pageNumber >= 2) return false
        startNextPage()
        return y + space <= bottomLimit
    }

    fun finish() = finishCurrentPage()

    /** Section heading. Returns false when there is no room left at all. */
    fun section(title: String, minSpace: Float = 80f): Boolean {
        if (!ensure(minSpace)) return false
        y += 14f
        drawText(title, startX, y, sectionPaint, startAlign)
        y += 10f
        linePaint.color = LINE
        canvas?.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
        y += 16f
        rowAlt = false
        return true
    }

    fun summaryBoxes(items: List<Triple<String, String, Int>>) {
        if (!ensure(84f)) return
        val gap = 12f
        val boxW = (contentW - gap * (items.size - 1)) / items.size
        val boxH = 64f
        items.forEachIndexed { index, (label, value, color) ->
            val logicalX = MARGIN + index * (boxW + gap)
            val x = if (rtl) PAGE_W - logicalX - boxW else logicalX
            fillPaint.color = ROW_ALT
            canvas?.drawRoundRect(RectF(x, y, x + boxW, y + boxH), 10f, 10f, fillPaint)
            val textX = if (rtl) x + boxW - 14f else x + 14f
            drawText(fit(label, smallPaint, boxW - 28f), textX, y + 22f, smallPaint, startAlign)
            val valuePaint = paint(14f, color, bold = true)
            drawText(fit(value, valuePaint, boxW - 28f), textX, y + 46f, valuePaint, startAlign)
        }
        y += boxH + 14f
    }

    fun statLine(text: String) {
        if (!ensure(22f)) return
        drawText(fit(text, bodyPaint, contentW), startX, y + 4f, bodyPaint, startAlign)
        y += 22f
    }

    fun emptyLine(text: String) {
        if (!ensure(24f)) return
        drawText(text, startX, y + 4f, smallPaint, startAlign)
        y += 24f
    }

    // Category table columns (logical LTR x positions, mirrored for RTL):
    // name from margin, count centred 348, share centred 418, amount at end.
    fun tableHeader(cells: List<String>) {
        if (!ensure(24f)) return
        drawText(cells[0], startX + if (rtl) -16f else 16f, y + 4f, headerPaint, startAlign)
        drawText(cells[1], mirrorX(348f), y + 4f, headerPaint, Paint.Align.CENTER)
        drawText(cells[2], mirrorX(418f), y + 4f, headerPaint, Paint.Align.CENTER)
        drawText(cells[3], endX, y + 4f, headerPaint, endAlign)
        y += 10f
        linePaint.color = LINE
        canvas?.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
        y += 8f
    }

    fun tableRow(dotColorHex: String?, cells: List<String>): Boolean {
        if (!ensure(28f)) return false
        if (rowAlt) {
            fillPaint.color = ROW_ALT
            canvas?.drawRect(MARGIN, y - 6f, PAGE_W - MARGIN, y + 20f, fillPaint)
        }
        rowAlt = !rowAlt
        fillPaint.color = runCatching { AndroidColor.parseColor(dotColorHex ?: "#5A6C7D") }
            .getOrDefault(SLATE)
        val dotX = if (rtl) PAGE_W - MARGIN - 5f else MARGIN + 5f
        canvas?.drawCircle(dotX, y + 6f, 4.5f, fillPaint)
        val nameX = if (rtl) PAGE_W - MARGIN - 16f else MARGIN + 16f
        drawText(fit(cells[0], bodyPaint, 210f), nameX, y + 10f, bodyPaint, startAlign)
        drawText(cells[1], mirrorX(348f), y + 10f, bodyPaint, Paint.Align.CENTER)
        drawText(cells[2], mirrorX(418f), y + 10f, bodyPaint, Paint.Align.CENTER)
        drawText(fit(cells[3], bodyBoldPaint, 110f), endX, y + 10f, bodyBoldPaint, endAlign)
        y += 28f
        return true
    }

    fun expenseRow(date: String, label: String, category: String, amount: String): Boolean {
        if (!ensure(30f)) return false
        drawText(date, startX, y + 10f, smallPaint, startAlign)
        val labelX = if (rtl) PAGE_W - MARGIN - 78f else MARGIN + 78f
        drawText(fit(label, bodyPaint, 220f), labelX, y + 10f, bodyPaint, startAlign)
        drawText(fit(category, smallPaint, 110f), mirrorX(430f), y + 10f, smallPaint, Paint.Align.CENTER)
        drawText(fit(amount, bodyBoldPaint, 100f), endX, y + 10f, bodyBoldPaint, endAlign)
        y += 18f
        linePaint.color = LINE
        canvas?.drawLine(MARGIN, y, PAGE_W - MARGIN, y, linePaint)
        y += 12f
        return true
    }

    fun budgetRow(name: String, detail: String, fraction: Float, over: Boolean): Boolean {
        if (!ensure(46f)) return false
        drawText(fit(name, bodyBoldPaint, 200f), startX, y + 10f, bodyBoldPaint, startAlign)
        drawText(fit(detail, bodyPaint, 280f), endX, y + 10f, bodyPaint, endAlign)
        val barY = y + 18f
        fillPaint.color = LINE
        canvas?.drawRoundRect(RectF(MARGIN, barY, PAGE_W - MARGIN, barY + 7f), 3.5f, 3.5f, fillPaint)
        val fillW = contentW * fraction.coerceIn(0f, 1f)
        if (fillW > 0f) {
            fillPaint.color = when {
                over -> DANGER
                fraction >= 0.85f -> WARNING
                else -> PRIMARY
            }
            val left = if (rtl) PAGE_W - MARGIN - fillW else MARGIN
            canvas?.drawRoundRect(RectF(left, barY, left + fillW, barY + 7f), 3.5f, 3.5f, fillPaint)
        }
        y += 46f
        return true
    }
}
