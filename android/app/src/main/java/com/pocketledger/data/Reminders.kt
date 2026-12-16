package com.pocketledger.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pocketledger.MainActivity
import java.time.LocalDate

/**
 * Due-date reminders for loans and installments.
 *
 * Deliberately lightweight: checked when the app opens, at most one
 * notification per day, no background work, no exact alarms, no wakelocks.
 * Overdue/due-soon items are also surfaced on Home and in the More hub.
 */
object Reminders {
    private const val CHANNEL_ID = "pocketledger_due"
    private const val NOTIF_ID = 4101

    data class DueSummary(val overdueCount: Int, val dueSoonCount: Int, val overdueCents: Long)

    fun summarize(data: AppData, today: LocalDate = LocalDate.now()): DueSummary {
        var overdue = 0; var soon = 0; var overdueCents = 0L
        for (loan in data.loans) {
            if (LoanMath.isOverdue(loan, data.repayments, today)) {
                overdue++; overdueCents += LoanMath.remainingCents(loan, data.repayments)
            } else if (LoanMath.isDueSoon(loan, data.repayments, today)) soon++
        }
        for (plan in data.installmentPlans) for (item in plan.items) {
            if (item.isOverdue(today)) { overdue++; overdueCents += item.amountCents }
            else if (!item.paid && !item.dueDate.isAfter(today.plusDays(7))) soon++
        }
        return DueSummary(overdue, soon, overdueCents)
    }

    fun maybeNotify(ctx: Context, data: AppData, lang: String) {
        if (!data.settings.notifyDue) return
        val summary = summarize(data)
        if (summary.overdueCount == 0 && summary.dueSoonCount == 0) return
        val prefs = ctx.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val today = LocalDate.now().toEpochDay()
        if (prefs.getLong("last_notified_day", -1) == today) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) return

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL_ID,
                if (lang == "ar") "مواعيد السداد" else "Payment due dates",
                NotificationManager.IMPORTANCE_DEFAULT))
        }
        val title = if (lang == "ar") "PocketLedger — مواعيد سداد" else "PocketLedger — payments due"
        val body = when {
            summary.overdueCount > 0 && lang == "ar" ->
                "عندك ${summary.overdueCount} سداد متأخر و${summary.dueSoonCount} قرب معاده"
            summary.overdueCount > 0 ->
                "${summary.overdueCount} overdue payment(s), ${summary.dueSoonCount} due soon"
            lang == "ar" -> "عندك ${summary.dueSoonCount} سداد قرب معاده"
            else -> "${summary.dueSoonCount} payment(s) due within a week"
        }
        val intent = PendingIntent.getActivity(ctx, 0,
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body)
            .setContentIntent(intent).setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIF_ID, notif) }
            .onSuccess { prefs.edit().putLong("last_notified_day", today).apply() }
    }
}
