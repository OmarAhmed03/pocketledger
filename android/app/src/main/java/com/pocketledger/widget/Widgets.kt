package com.pocketledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import android.widget.Toast
import com.pocketledger.MainActivity
import com.pocketledger.R
import com.pocketledger.data.AppData
import com.pocketledger.data.Period
import com.pocketledger.data.Repository
import com.pocketledger.data.Reports
import com.pocketledger.data.Transaction
import com.pocketledger.data.TxType
import com.pocketledger.ui.S
import com.pocketledger.ui.fmtMoney
import java.util.Locale
import kotlin.math.abs

/**
 * Home-screen widgets. All three read a fresh [Repository.snapshot] on every
 * update, so they never depend on the app process being alive. Design matches
 * the app: deep green surface, white text, no decoration.
 */

fun updateAllWidgets(ctx: Context) {
    val mgr = AppWidgetManager.getInstance(ctx)
    listOf(BalanceWidget::class.java, QuickAddWidget::class.java, BudgetWidget::class.java)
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

/**
 * 2) Quick add: preset amounts post an expense immediately (Cash / Other,
 * editable later in the app); the + buttons open the add screen.
 */
class QuickAddWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val data = Repository.snapshot(ctx)
        val lang = langOf(data)
        val currency = data.settings.currency
        ids.forEach { id ->
            val v = RemoteViews(ctx.packageName, R.layout.widget_quick)
            v.setTextViewText(R.id.qTitle, S.t("quick_add", lang))
            listOf(R.id.q50 to 50L, R.id.q100 to 100L, R.id.q200 to 200L)
                .forEach { (viewId, amount) ->
                    v.setTextViewText(viewId, "- " + fmtMoney(amount * 100, currency, lang))
                    val intent = Intent(ctx, QuickAddReceiver::class.java)
                        .setAction("com.pocketledger.QUICK_ADD")
                        .setData(Uri.parse("pocketledger://widget/quick/$amount"))
                        .putExtra("amountCents", amount * 100)
                    v.setOnClickPendingIntent(
                        viewId,
                        PendingIntent.getBroadcast(
                            ctx, amount.toInt(), intent,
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
        val accountId = data.accounts.firstOrNull { it.id == "acc_cash" && !it.archived }?.id
            ?: data.accounts.firstOrNull { !it.archived }?.id
            ?: "acc_cash"
        repo.addTransaction(
            Transaction(
                type = TxType.EXPENSE,
                amountCents = cents,
                categoryId = "cat_other",
                accountId = accountId,
                note = S.t("quick_add", lang),
                source = "manual",
            )
        )
        Toast.makeText(
            ctx,
            S.t("saved_tx", lang) + " · -" + fmtMoney(cents, data.settings.currency, lang),
            Toast.LENGTH_SHORT,
        ).show()
        updateAllWidgets(ctx)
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
