package app.dailycheck

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class RemindersTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val monday = LocalDate.of(2026, 12, 14)

    @Before
    fun setUp() {
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun at(hour: Int, minute: Int = 0, day: LocalDate = monday): ZonedDateTime =
        day.atTime(hour, minute).atZone(ZoneId.of("Europe/Lisbon"))

    private fun item(name: String, hour: Int, minute: Int = 0, days: Set<Int> = ALL_DAYS) =
        Item(name, "c", name, days, hour * 60 + minute, createdOn = monday)

    private fun data(vararg items: Item) = AppData(listOf(Category("c", "Home")), items.toList(), createdOn = monday)

    private fun shown() = notifications.allNotifications.map { it.extras.getString("android.title") }.toSet()

    private fun assertNextAlarm(expected: ZonedDateTime) =
        assertEquals(expected.toInstant().toEpochMilli(), alarms.scheduledAlarms.single().triggerAtMs)

    @Test
    fun `reminders at the same minute and a minute apart are all shown`() {
        val data = data(item("a", 9), item("b", 9), item("c", 9, 1))
        Reminders.sync(context, data, now = at(8))
        assertNextAlarm(at(9))
        Reminders.sync(context, data, now = at(9).plusSeconds(1))
        assertEquals(setOf("a", "b"), shown())
        assertNextAlarm(at(9, 1))
        Reminders.sync(context, data, now = at(9, 1).plusSeconds(1))
        assertEquals(setOf("a", "b", "c"), shown())
    }

    @Test
    fun `a reminder whose alarm never came is shown at the next check`() {
        val data = data(item("a", 9))
        Reminders.sync(context, data, now = at(8))
        Reminders.sync(context, data, now = at(13))
        assertEquals(setOf("a"), shown())
        assertNextAlarm(at(9, day = monday.plusDays(1)))
    }

    @Test
    fun `a reminder is shown once and not again the next time the app opens`() {
        val data = data(item("a", 9))
        Reminders.sync(context, data, now = at(8))
        Reminders.sync(context, data, now = at(9))
        Reminders.cancelNotification(context, "a")
        Reminders.sync(context, data, now = at(10))
        assertEquals(emptySet<String>(), shown())
    }

    @Test
    fun `a time that already passed today waits for the next day`() {
        val before = data()
        val after = data(item("a", 9))
        Reminders.sync(context, before, now = at(8))
        Reminders.sync(context, after, before, at(15))
        assertEquals(emptySet<String>(), shown())
        assertNextAlarm(at(9, day = monday.plusDays(1)))
    }

    @Test
    fun `ticked off and unscheduled items stay quiet`() {
        val data = data(item("done", 9), item("tuesday", 9, days = setOf(2)))
            .copy(done = mapOf(monday.toString() to setOf("done")))
        Reminders.sync(context, data, now = at(8))
        Reminders.sync(context, data, now = at(9))
        assertEquals(emptySet<String>(), shown())
        assertNextAlarm(at(9, day = monday.plusDays(1)))
    }

    @Test
    fun `the summary lists what is left`() {
        val data = data(item("a", 9), item("b", 10)).copy(
            settings = AppSettings(summaryMinutes = 20 * 60),
            done = mapOf(monday.toString() to setOf("a")),
        )
        Reminders.sync(context, data, now = at(19))
        Reminders.sync(context, data, now = at(20))
        assertEquals(setOf("1 thing left today"), shown())
    }

    @Test
    fun `a clock that was ahead does not silence later reminders`() {
        val data = data(item("a", 9))
        Reminders.sync(context, data, now = at(8, day = monday.plusYears(1)))
        Reminders.sync(context, data, now = at(8))
        assertNextAlarm(at(9))
        Reminders.sync(context, data, now = at(9))
        assertEquals(setOf("a"), shown())
    }

    @Test
    fun `no reminders means no alarm`() {
        Reminders.sync(context, data(item("a", 9)), now = at(8))
        Reminders.sync(context, data(), now = at(8))
        assertEquals(0, alarms.scheduledAlarms.size)
    }

    @Test
    fun `blocked notifications are reported`() {
        Reminders.sync(context, data(), now = at(8))
        assertEquals(false, ReminderProblem.NOTIFICATIONS_OFF in Reminders.problems(context))
        notifications.setNotificationsEnabled(false)
        assertEquals(true, ReminderProblem.NOTIFICATIONS_OFF in Reminders.problems(context))
    }
}
