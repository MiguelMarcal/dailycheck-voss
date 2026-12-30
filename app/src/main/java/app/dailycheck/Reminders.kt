package app.dailycheck

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

object Reminders {
    const val SUMMARY = "summary"
    private const val NEXT = "next"
    private const val TEST = "test"
    private const val CHANNEL = "reminders"

    /**
     * Shows every reminder that came due since the last check and sets one alarm for the next one. Because it looks
     * back, a reminder isn't lost when its alarm is late or dropped (battery saving, phone off, app force-stopped).
     *
     * Call it with the old data in [before] when something changed, so that giving an item a time that has already
     * passed today doesn't set it off right away.
     */
    fun sync(
        context: Context,
        data: AppData = Repo.data.value,
        before: AppData = data,
        now: ZonedDateTime = ZonedDateTime.now(),
    ) {
        createChannel(context)
        val prefs = context.getSharedPreferences("alarms", Context.MODE_PRIVATE)
        val nowMillis = now.toInstant().toEpochMilli()
        val lastCheck = Instant.ofEpochMilli(prefs.getLong("lastCheck", nowMillis)).atZone(now.zone)
        dueBetween(before, lastCheck, now).forEach { show(context, data, it, now.toLocalDate()) }
        prefs.edit().putLong("lastCheck", nowMillis).apply()

        val next = nextReminder(data, now)
        if (next != null) setAlarm(context, NEXT, next.toInstant().toEpochMilli())
        else alarmManager(context).cancel(alarmIntent(context, NEXT))
    }

    /** Minute of the day and weekday check for each reminder: one per item, plus the daily summary. */
    private fun schedule(data: AppData): Map<String, Pair<Int, (LocalDate) -> Boolean>> = buildMap {
        data.items.forEach { item -> item.reminderMinutes?.let { put(item.id, it to item::isScheduledOn) } }
        data.settings.summaryMinutes?.let { put(SUMMARY, it to { true }) }
    }

    /** Ids of today's reminders after [lastCheck], up to and including [now]. */
    internal fun dueBetween(data: AppData, lastCheck: ZonedDateTime, now: ZonedDateTime): Set<String> {
        val today = now.toLocalDate()
        return schedule(data).filterValues { (minutes, isOn) ->
            val at = today.atMinute(minutes, now.zone)
            isOn(today) && at.isAfter(lastCheck) && !at.isAfter(now)
        }.keys
    }

    fun nextReminder(data: AppData, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? =
        schedule(data).values.mapNotNull { (minutes, isOn) ->
            (0L..7L).map { now.toLocalDate().plusDays(it) }
                .filter(isOn)
                .map { it.atMinute(minutes, now.zone) }
                .firstOrNull { it.isAfter(now) }
        }.minOrNull()

    private fun LocalDate.atMinute(minutes: Int, zone: ZoneId) = atTime(minutes / 60, minutes % 60).atZone(zone)

    private fun alarmManager(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun setAlarm(context: Context, id: String, at: Long) {
        val alarms = alarmManager(context)
        val pending = alarmIntent(context, id)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private fun alarmIntent(context: Context, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setData(Uri.parse("dailycheck://alarm/$id")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Shows a test notification in a few seconds, through the same kind of alarm as a real reminder. */
    fun sendTest(context: Context) = setAlarm(context, TEST, System.currentTimeMillis() + 10_000)

    fun onAlarm(context: Context, intent: Intent) {
        if (intent.data?.lastPathSegment == TEST) {
            val test = baseBuilder(context)
                .setContentTitle("Reminders are working")
                .setContentText("This is how DailyCheck will remind you")
            post(context, TEST, test.build())
        }
        sync(context)
    }

    private fun show(context: Context, data: AppData, id: String, today: LocalDate) {
        val left = data.leftOn(today)
        if (id == SUMMARY) {
            if (left.isNotEmpty()) showSummary(context, left)
        } else {
            val item = left.firstOrNull { it.id == id } ?: return
            showItem(context, item, data.categories.firstOrNull { it.id == item.categoryId }?.name.orEmpty(), today)
        }
    }

    private fun showItem(context: Context, item: Item, categoryName: String, today: LocalDate) {
        // The date is part of the button: tapped the next morning, it still ticks off the day it was for.
        val done = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, DoneReceiver::class.java).setData(Uri.parse("dailycheck://done/$today/${item.id}")),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = baseBuilder(context)
            .setContentTitle(item.name)
            .setContentText(categoryName)
            .setPublicVersion(publicVersion(context, "You have something to check off"))
            .addAction(R.drawable.ic_notification, "Done", done)
            .build()
        post(context, item.id, notification)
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
        post(context, SUMMARY, notification)
    }

    private fun baseBuilder(context: Context): NotificationCompat.Builder {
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

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: String, notification: Notification) {
        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) manager.notify(id.hashCode(), notification)
        else Log.w("DailyCheck", "A reminder is due, but notifications are turned off")
    }

    fun cancelNotification(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(id.hashCode())
    }

    /** What on this phone keeps reminders from arriving, or from arriving on time. */
    fun problems(context: Context): List<ReminderProblem> = buildList {
        val notifications = NotificationManagerCompat.from(context)
        val channel = notifications.getNotificationChannel(CHANNEL)
        when {
            !notifications.areNotificationsEnabled() -> add(ReminderProblem.NOTIFICATIONS_OFF)
            channel?.importance == NotificationManager.IMPORTANCE_NONE -> add(ReminderProblem.CHANNEL_OFF)
        }
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager(context).canScheduleExactAlarms()) {
            add(ReminderProblem.INEXACT)
        }
        when {
            context.getSystemService(ActivityManager::class.java).isBackgroundRestricted ->
                add(ReminderProblem.BACKGROUND_RESTRICTED)
            !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) ->
                add(ReminderProblem.BATTERY_OPTIMIZED)
        }
    }

    /** The system settings page that fixes a problem. */
    fun settingsFor(context: Context, problem: ReminderProblem): Intent {
        val app = Uri.parse("package:${context.packageName}")
        return when (problem) {
            ReminderProblem.NOTIFICATIONS_OFF -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            ReminderProblem.CHANNEL_OFF -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
            ReminderProblem.INEXACT -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)
            ReminderProblem.BACKGROUND_RESTRICTED -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
            ReminderProblem.BATTERY_OPTIMIZED -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
        }
    }
}

enum class ReminderProblem { NOTIFICATIONS_OFF, CHANNEL_OFF, INEXACT, BACKGROUND_RESTRICTED, BATTERY_OPTIMIZED }

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        Reminders.onAlarm(context, intent)
    }
}

class DoneReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        val (date, id) = intent.data?.pathSegments ?: return
        Repo.setDone(id, LocalDate.parse(date), true)
        Reminders.cancelNotification(context, id)
    }
}

/** Alarms are gone after a restart or an update, and wrong after a clock change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Repo.init(context)
        Reminders.sync(context)
    }
}
