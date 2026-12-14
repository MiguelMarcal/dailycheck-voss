package app.dailycheck

import android.Manifest
import android.annotation.SuppressLint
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
import java.time.LocalDate
import java.time.ZonedDateTime

object Reminders {
    private const val SUMMARY = "summary"
    private const val CHANNEL = "reminders"
    private const val SUMMARY_NOTIFICATION_ID = 1

    /** Sets one alarm per item reminder (plus the daily summary) for its next occurrence. */
    fun rescheduleAll(
        context: Context,
        data: AppData = Repo.data.value,
        from: ZonedDateTime = ZonedDateTime.now(),
    ) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val wanted = buildMap {
            data.items.forEach { item ->
                val minutes = item.reminderMinutes
                if (minutes != null && item.days.isNotEmpty()) put(item.id, minutes to item.days)
            }
            data.settings.summaryMinutes?.let { put(SUMMARY, it to ALL_DAYS) }
        }
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        wanted.forEach { (id, schedule) ->
            val at = nextTrigger(schedule.first, schedule.second, from) ?: return@forEach
            val pending = alarmIntent(context, id)
            if (exact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
        val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
        val previous = prefs.getStringSet("ids", emptySet()).orEmpty()
        (previous - wanted.keys).forEach { alarms.cancel(alarmIntent(context, it)) }
        prefs.edit().putStringSet("ids", wanted.keys.toSet()).apply()
    }

    private fun nextTrigger(minutes: Int, days: Set<Int>, from: ZonedDateTime): Long? {
        for (offset in 0L..7L) {
            val date = from.toLocalDate().plusDays(offset)
            if (date.dayOfWeek.value !in days) continue
            val at = date.atTime(minutes / 60, minutes % 60).atZone(from.zone)
            if (at.isAfter(from)) return at.toInstant().toEpochMilli()
        }
        return null
    }

    private fun alarmIntent(context: Context, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setData(Uri.parse("dailycheck://alarm/$id")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun onAlarm(context: Context, id: String) {
        val data = Repo.data.value
        val today = LocalDate.now()
        if (id == SUMMARY) {
            val left = data.items.filter { it.isScheduledOn(today) && !data.isDone(it.id, today) }
            if (left.isNotEmpty()) showSummary(context, left)
        } else {
            val item = data.items.firstOrNull { it.id == id } ?: return
            if (item.isScheduledOn(today) && !data.isDone(item.id, today)) {
                val category = data.categories.firstOrNull { it.id == item.categoryId }?.name.orEmpty()
                showItem(context, item, category)
            }
        }
    }

    private fun showItem(context: Context, item: Item, categoryName: String) {
        val done = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, DoneReceiver::class.java).setData(Uri.parse("dailycheck://done/${item.id}")),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = baseBuilder(context)
            .setContentTitle(item.name)
            .setContentText(categoryName)
            .setPublicVersion(publicVersion(context, "You have something to check off"))
            .addAction(R.drawable.ic_notification, "Done", done)
            .build()
        post(context, item.id.hashCode(), notification)
    }

    private fun showSummary(context: Context, left: List<Item>) {
        val title = if (left.size == 1) "1 thing left today" else "${left.size} things left today"
        val style = NotificationCompat.InboxStyle()
        left.take(6).forEach { style.addLine(it.name) }
        val notification = baseBuilder(context)
            .setContentTitle(title)
            .setContentText(left.joinToString(", ") { it.name })
            .setStyle(style)
            .setPublicVersion(publicVersion(context, "You still have things to check off today"))
            .build()
        post(context, SUMMARY_NOTIFICATION_ID, notification)
    }

    private fun baseBuilder(context: Context): NotificationCompat.Builder {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // On the lock screen only the public (generic) version is shown.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
    }

    private fun publicVersion(context: Context, text: String) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(openApp(context))
            .build()

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    fun cancelNotification(context: Context, itemId: String) {
        NotificationManagerCompat.from(context).cancel(itemId.hashCode())
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        val id = intent.data?.lastPathSegment ?: return
        Reminders.onAlarm(context, id)
        // Schedule the next occurrence (a minute ahead so this one isn't re-fired).
        Reminders.rescheduleAll(context, from = ZonedDateTime.now().plusMinutes(1))
    }
}

class DoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        val id = intent.data?.lastPathSegment ?: return
        Repo.setDone(id, LocalDate.now(), true)
        Reminders.cancelNotification(context, id)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        Reminders.rescheduleAll(context)
    }
}
