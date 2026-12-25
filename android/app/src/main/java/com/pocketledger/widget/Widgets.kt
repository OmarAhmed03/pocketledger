package com.pocketledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.RemoteViews
import android.widget.Toast
import com.pocketledger.MainActivity
import com.pocketledger.R
import com.pocketledger.data.AppData
import com.pocketledger.data.Digits
import com.pocketledger.data.Fx
import com.pocketledger.data.Period
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.Repository
import com.pocketledger.data.Reports
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.data.Usage
import com.pocketledger.notify.AlarmCenter
import com.pocketledger.ui.S
import com.pocketledger.ui.fmtMoney
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.abs

/**
 * Home-screen widgets. All three read a fresh [Repository.snapshot] on every
 * update, so they never depend on the app process being alive. Design matches
 * the app: deep green surface, white text, no decoration.
 */

fun updateAllWidgets(ctx: Context) {
    val mgr = AppWidgetManager.getInstance(ctx)
    listOf(BalanceWidget::class.java, QuickAddWidget::class.java, BudgetWidget::class.java, TodayWidget::class.java)
        .forEach { cls ->
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) {
                ctx.sendBroadcast(
                    Intent(ctx, cls)
                        .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                )
            }
        }
}

fun hasTodayWidget(ctx: Context): Boolean = runCatching {
    AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, TodayWidget::class.java)).isNotEmpty()
}.getOrDefault(false)

private fun langOf(data: AppData): String = when (data.settings.language) {
    "ar" -> "ar"
    "en" -> "en"
    else -> if (Locale.getDefault().language == "ar") "ar" else "en"
}

private fun openAppIntent(ctx: Context, route: String, extras: Intent.() -> Unit = {}): PendingIntent {
    val intent = Intent(ctx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        // PendingIntent equality ignores extras, so the data URI keeps
        // "open" and "open add" from collapsing into one another.
        data = Uri.parse("pocketledger://widget/$route")
        extras()
    }
    return PendingIntent.getActivity(
        ctx, route.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** 1) Balance: total balance + this month's income and expenses. Tap to open. */
class BalanceWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val data = Repository.snapshot(ctx)
        val lang = langOf(data)
        val currency = data.settings.currency
        val summary = Reports.summary(data.transactions, Period.month())
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_balance)
            v.setTextViewText(R.id.wTitle, S.t("total_balance", lang))
            v.setTextViewText(
                R.id.wBalance,
                fmtMoney(Reports.totalBalance(data), currency, lang),
            )
            v.setTextViewText(
                R.id.wIn,
                "+ " + fmtMoney(summary.incomeCents, currency, lang),
            )
            v.setTextViewText(
                R.id.wOut,
                "- " + fmtMoney(summary.expenseCents, currency, lang),
            )
            v.setTextViewText(R.id.wInLabel, S.t("income", lang) + " · " + S.t("this_month", lang))
            v.setTextViewText(R.id.wOutLabel, S.t("expenses", lang) + " · " + S.t("this_month", lang))
            v.setOnClickPendingIntent(R.id.wRoot, openAppIntent(ctx, "open"))
            mgr.updateAppWidget(id, v)
        }
    }
}

/** A one-tap widget button: one of the user's usuals, or a plain amount until there are enough. */
private data class WidgetPreset(
    val label: String?,
    val amountCents: Long,
    val categoryId: String,
    val accountId: String?,
    val merchant: String,
)

/** The user's top fixed-amount expenses ("Coffee 85"), padded with 50/100/200. */
private fun widgetPresets(data: AppData): List<WidgetPreset> {
    val usuals = Usage.usuals(data, limit = 12)
        .filter { it.fixedAmount && it.type == TxType.EXPENSE }
        // A USD usual needs a rate before one tap can count it in the totals.
        .filter { Fx.rate(data.settings, Fx.accountCurrency(data, it.accountId)) != null }
        .take(3)
        .map { WidgetPreset(it.label, it.amountCents, it.categoryId, it.accountId, it.merchant.ifBlank { it.label }) }
    val plain = listOf(50L, 100L, 200L).map { WidgetPreset(null, it * 100, "cat_other", null, "") }
    return (usuals + plain).take(3)
}

/**
 * 2) Quick add: the three preset buttons are the user's own usuals (falling
 * back to plain amounts) and post the expense immediately, editable later in
 * the app; the + buttons open the add screen.
 */
class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val data = Repository.snapshot(ctx)
        val lang = langOf(data)
        val currency = data.settings.currency
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_quick)
            v.setTextViewText(R.id.qTitle, S.t("quick_add", lang))
            listOf(R.id.q50, R.id.q100, R.id.q200).zip(widgetPresets(data))
                .forEachIndexed { index, (viewId, preset) ->
                    val money = fmtMoney(preset.amountCents,
                        data.account(preset.accountId)?.currencyOr(currency) ?: currency, lang)
                    v.setTextViewText(viewId, if (preset.label != null) "${preset.label}\n$money" else "- $money")
                    val intent = Intent(ctx, QuickAddReceiver::class.java)
                        .setAction("com.pocketledger.QUICK_ADD")
                        // Distinct data per preset so PendingIntents never collapse.
                        .setData(Uri.parse(
                            "pocketledger://widget/quick/$index/${preset.amountCents}/" +
                                Uri.encode(preset.label ?: "") + "/" + preset.categoryId,
                        ))
                        .putExtra("amountCents", preset.amountCents)
                        .putExtra("categoryId", preset.categoryId)
                        .putExtra("accountId", preset.accountId)
                        .putExtra("merchant", preset.merchant)
                    v.setOnClickPendingIntent(
                        viewId,
                        PendingIntent.getBroadcast(
                            ctx, 100 + index, intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
            v.setTextViewText(R.id.qAdd, "+ " + S.t("add_expense", lang))
            v.setTextViewText(R.id.qIncome, "+ " + S.t("add_income", lang))
            v.setOnClickPendingIntent(
                R.id.qAdd,
                openAppIntent(ctx, "add-expense") {
                    putExtra("open_add", true)
                    putExtra("open_add_type", TxType.EXPENSE)
                    putExtra("quick", TxType.EXPENSE)
                },
            )
            v.setOnClickPendingIntent(
                R.id.qIncome,
                openAppIntent(ctx, "add-income") {
                    putExtra("open_add", true)
                    putExtra("open_add_type", TxType.INCOME)
                    putExtra("quick", TxType.INCOME)
                },
            )
            mgr.updateAppWidget(id, v)
        }
    }
}

class QuickAddReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val cents = intent.getLongExtra("amountCents", 0)
        if (cents <= 0) return
        val repo = Repository.get(ctx)
        val data = repo.data.value
        val lang = langOf(data)
        val active = data.accounts.filter { !it.archived }.map { it.id }.toSet()
        val main = Fx.code(data.settings.currency)
        // Plain presets are amounts in the main currency: never drop them on a USD account.
        val accountId = intent.getStringExtra("accountId")?.takeIf { it in active }
            ?: Usage.preferredAccountId(data, TxType.EXPENSE)?.takeIf { Fx.accountCurrency(data, it) == main }
            ?: Usage.rankedAccounts(data).firstOrNull { Fx.accountCurrency(data, it.id) == main }?.id
            ?: data.accounts.firstOrNull { it.id == "acc_cash" && !it.archived }?.id
            ?: data.accounts.firstOrNull { !it.archived }?.id
            ?: "acc_cash"
        val categoryId = intent.getStringExtra("categoryId")
            ?.takeIf { id -> data.categories.any { it.id == id && !it.archived } }
            ?: "cat_other"
        val merchant = intent.getStringExtra("merchant").orEmpty()
        repo.addTransaction(
            Transaction(
                type = TxType.EXPENSE,
                amountCents = cents,
                categoryId = categoryId,
                accountId = accountId,
                merchant = merchant,
                note = if (merchant.isBlank()) S.t("quick_add", lang) else "",
                source = "manual",
                baseCents = Fx.baseCentsFor(data, accountId, cents),
            )
        )
        Toast.makeText(
            ctx,
            S.t("saved_tx", lang) + " · " + (if (merchant.isBlank()) "" else "$merchant ") +
                "-" + fmtMoney(cents, Fx.accountCurrency(data, accountId), lang),
            Toast.LENGTH_SHORT,
        ).show()
        // The process may be stopped right after this returns.
        repo.flush()
        updateAllWidgets(ctx)
    }
}

/** 4) Today: next prayer with a live countdown, and the next thing planned. */
class TodayWidget : AppWidgetProvider() {
    override fun onEnabled(ctx: Context) { AlarmCenter.sync(ctx.applicationContext) }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val data = Repository.snapshot(ctx)
        val lang = langOf(data)
        val now = LocalDateTime.now()
        val next = PrayerTimes.next(data.life, now)
        val at = next.date.atStartOfDay().plusMinutes(next.minute.toLong())
        val left = Duration.between(now, at).toMillis()
        val minute = now.hour * 60 + now.minute
        val item = data.life.livePlan.filter { !it.done && it.epochDay == now.toLocalDate().toEpochDay() }
            .sortedBy { it.minute ?: 1440 }.firstOrNull { (it.minute ?: 1440) >= minute }
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_today)
            v.setTextViewText(R.id.tPrayer, "${Prayer.name(next.prayer, next.date, lang)} ${Digits.time(next.minute, lang)}")
            v.setTextViewText(R.id.tLeftLabel, if (lang == "ar") "بعد" else "in")
            v.setChronometerCountDown(R.id.tLeft, true)
            v.setChronometer(R.id.tLeft, SystemClock.elapsedRealtime() + left, null, true)
            v.setTextViewText(R.id.tNext, when {
                item == null -> if (lang == "ar") "مفيش حاجة تانية النهاردة" else "Nothing else planned today"
                item.minute != null -> "${Digits.time(item.minute, lang)} · ${item.title}"
                else -> item.title
            })
            v.setOnClickPendingIntent(R.id.tRoot, openAppIntent(ctx, "today") { putExtra("open", "TODAY") })
            v.setOnClickPendingIntent(R.id.tAdd, openAppIntent(ctx, "add-any") { putExtra("open", "ADD") })
            mgr.updateAppWidget(id, v)
        }
    }
}

/** 3) Budget: overall monthly budget progress, or month spending if none set. */
class BudgetWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val data = Repository.snapshot(ctx)
        val lang = langOf(data)
        val currency = data.settings.currency
        val overall = Reports.budgetStatuses(data)
            .firstOrNull { it.budget.categoryId == null }
        val summary = Reports.summary(data.transactions, Period.month())
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_budget)
            if (overall != null) {
                val pct = (overall.fraction * 100).toInt().coerceIn(0, 100)
                val remaining = overall.budget.amountCents - overall.spentCents
                v.setTextViewText(
                    R.id.bTitle,
                    S.t("monthly_budget", lang) + " · " + pct + "%",
                )
                v.setTextViewText(
                    R.id.bSub,
                    fmtMoney(overall.spentCents, currency, lang) + " " + S.t("of_budget", lang) +
                        " " + fmtMoney(overall.budget.amountCents, currency, lang) + " · " +
                        if (overall.over) {
                            S.t("over_budget", lang) + " " +
                                fmtMoney(abs(remaining), currency, lang)
                        } else {
                            fmtMoney(remaining, currency, lang) + " " + S.t("left", lang)
                        },
                )
                v.setProgressBar(R.id.bBar, 100, pct, false)
            } else {
                v.setTextViewText(
                    R.id.bTitle,
                    S.t("expenses", lang) + " · " + S.t("this_month", lang),
                )
                v.setTextViewText(
                    R.id.bSub,
                    fmtMoney(summary.expenseCents, currency, lang) + " " + S.t("spent", lang) +
                        " · " + S.t("no_budget", lang),
                )
                v.setProgressBar(R.id.bBar, 100, 0, false)
            }
            v.setOnClickPendingIntent(R.id.bRoot, openAppIntent(ctx, "open-budget"))
            mgr.updateAppWidget(id, v)
        }
    }
}
