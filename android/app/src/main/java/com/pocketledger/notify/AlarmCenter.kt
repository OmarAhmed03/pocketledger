package com.pocketledger.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.pocketledger.MainActivity
import com.pocketledger.R
import com.pocketledger.data.Alert
import com.pocketledger.data.Alerts
import com.pocketledger.data.AppData
import com.pocketledger.data.Digits
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerStatus
import com.pocketledger.data.PrayerTimes
import com.pocketledger.data.Repository
import com.pocketledger.widget.hasTodayWidget
import com.pocketledger.widget.updateAllWidgets
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * One alarm at a time: the next prayer, task or timer. When it fires, whatever
 * came due is shown and the next one is set. No background service, no polling.
 */
object AlarmCenter {
    private const val PREFS = "alarms"
    private const val LAST = "last_checked"
    private const val SIGNATURE = "what_is_on"
    private const val PRAYERS = "prayers"
    private const val PLAN = "plan"
    private const val FOCUS = "focus"

    /** Show what came due since the last look, then set the alarm for what is next. */
    @Synchronized
    fun sync(ctx: Context) {
        val data = Repository.snapshot(ctx)
        val life = data.life
        val now = LocalDateTime.now()
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Just switched on: start from now instead of announcing what already passed.
        val signature = life.notifyPrayers.sorted().joinToString() + "|" + life.notifyPlan
        val last = prefs.getLong(LAST, 0L)
        val from = if (last == 0L || prefs.getString(SIGNATURE, null) != signature) now
            else LocalDateTime.ofInstant(Instant.ofEpochMilli(last), ZoneId.systemDefault())
        prefs.edit().putLong(LAST, millis(now)).putString(SIGNATURE, signature).commit()
        Alerts.due(life, from, now).forEach { runCatching { show(ctx, data, it) } }

        val next = Alerts.upcoming(life, now).firstOrNull()?.at
        // The widget counts down to a prayer, so it needs a refresh when that prayer comes in.
        val tick = if (hasTodayWidget(ctx)) PrayerTimes.next(life, now).let {
            it.date.atStartOfDay().plusMinutes(it.minute.toLong()) } else null
        schedule(ctx, listOfNotNull(next, tick).minOrNull())
    }

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun schedule(ctx: Context, at: LocalDateTime?) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(ctx, 1, Intent(ctx, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (at == null) return
        val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(at), pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis(at), pi)
    }

    fun canNotify(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED)

    fun lang(data: AppData): String = when (data.settings.language) {
        "ar" -> "ar"; "en" -> "en"; else -> if (Locale.getDefault().language == "ar") "ar" else "en"
    }

    private fun channels(ctx: Context, ar: Boolean) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        fun ch(id: String, name: String) = nm.createNotificationChannel(
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH))
        ch(PRAYERS, if (ar) "مواقيت الصلاة" else "Prayer times")
        ch(PLAN, if (ar) "المهام والمواعيد" else "Tasks and appointments")
        ch(FOCUS, if (ar) "مؤقت التركيز" else "Focus timer")
    }

    private fun open(ctx: Context, where: String): PendingIntent = PendingIntent.getActivity(ctx, where.hashCode(),
        Intent(ctx, MainActivity::class.java).setData(Uri.parse("companion://open/$where")).putExtra("open", where)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun show(ctx: Context, data: AppData, alert: Alert) {
        val lang = lang(data); val ar = lang == "ar"
        if (alert is Alert.FocusEnd) Repository.get(ctx).let { repo ->
            val day = Instant.ofEpochMilli(alert.focus.startedAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            repo.updateLife { it.finishFocus(System.currentTimeMillis(), day) }
        }
        if (!canNotify(ctx)) return
        channels(ctx, ar)
        val b = NotificationCompat.Builder(ctx, when (alert) { is Alert.PrayerTime -> PRAYERS; is Alert.ItemSoon -> PLAN
            is Alert.FocusEnd -> FOCUS }).setSmallIcon(R.drawable.ic_notify).setColor(0xFF14532D.toInt()).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        val id: Int
        when (alert) {
            is Alert.PrayerTime -> {
                val date = alert.at.toLocalDate()
                val minute = alert.at.hour * 60 + alert.at.minute
                id = notificationId(alert.prayer, date)
                b.setContentTitle("${Prayer.name(alert.prayer, date, lang)} ${Digits.time(minute, lang)}")
                    .setContentText(if (ar) "دخل وقت الصلاة" else "It's time to pray")
                    .setCategory(NotificationCompat.CATEGORY_REMINDER).setContentIntent(open(ctx, "WORSHIP"))
                listOf(PrayerStatus.JAMAA, PrayerStatus.ON_TIME).forEach { s ->
                    b.addAction(0, PrayerStatus.name(s, lang), logIntent(ctx, alert.prayer, date, s)) }
            }
            is Alert.ItemSoon -> {
                id = alert.item.id.hashCode()
                b.setContentTitle(alert.item.title).setContentText(
                    if (ar) "بعد ١٠ دقايق، ${Digits.time(alert.item.minute ?: 0, lang)}" else "In 10 minutes, ${Digits.time(alert.item.minute ?: 0, lang)}")
                    .setContentIntent(open(ctx, "TODAY"))
            }
            is Alert.FocusEnd -> {
                id = 4200
                val min = Digits.of(alert.focus.targetMin, lang)
                b.setContentTitle(if (ar) "خلصت $min دقيقة تركيز" else "$min minutes of focus done")
                    .setContentText(alert.focus.title.ifBlank { if (ar) "خد راحة قصيرة" else "Take a short break" })
                    .setContentIntent(open(ctx, "TODAY"))
            }
        }
        try { NotificationManagerCompat.from(ctx).notify(id, b.build()) } catch (_: SecurityException) { }
    }

    fun notificationId(prayer: String, date: LocalDate): Int = 4300 + Prayer.all.indexOf(prayer) + (date.toEpochDay() % 100).toInt() * 10

    fun logIntent(ctx: Context, prayer: String, date: LocalDate, status: String): PendingIntent {
        val i = Intent(ctx, LogPrayerReceiver::class.java).setData(Uri.parse("companion://log/${date.toEpochDay()}/$prayer/$status"))
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        AlarmCenter.sync(app)
        updateAllWidgets(app)
        Repository.get(app).flush()
    }
}

/** Alarms are lost on restart and wrong after a clock or time-zone change. */
class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AlarmCenter.sync(ctx.applicationContext)
        updateAllWidgets(ctx.applicationContext)
    }
}

/** "In group" / "On time" straight from the notification. */
class LogPrayerReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val parts = intent.data?.pathSegments ?: return
        if (parts.size != 3) return
        val day = parts[0].toLongOrNull() ?: return
        val (prayer, status) = parts[1] to parts[2]
        if (prayer !in Prayer.all || status !in PrayerStatus.all) return
        val repo = Repository.get(ctx)
        repo.updateLife { it.withPrayer(day, prayer, status) }
        repo.flush()
        NotificationManagerCompat.from(ctx).cancel(AlarmCenter.notificationId(prayer, LocalDate.ofEpochDay(day)))
    }
}
