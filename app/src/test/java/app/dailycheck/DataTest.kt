package app.dailycheck

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class DataTest {
    private val monday = LocalDate.of(2026, 12, 14)

    @Test
    fun `a new item does not count for the days before it existed`() {
        val old = Item("old", "c", "old", createdOn = monday)
        val new = Item("new", "c", "new", createdOn = monday.plusDays(3))
        val data = AppData(items = listOf(old, new), createdOn = monday)
        assertEquals(listOf(old), data.itemsOn(monday.plusDays(2)))
        assertEquals(listOf(old, new), data.itemsOn(monday.plusDays(3)))
    }

    @Test
    fun `changing the days keeps the old schedule for the past`() {
        val friday = monday.plusDays(4)
        val item = Item("a", "c", "a", days = WEEKDAYS, createdOn = monday)
            .withDays(setOf(6), friday).withDays(setOf(7), friday)
        assertEquals(true, item.isScheduledOn(friday.minusDays(1)))
        assertEquals(false, item.isScheduledOn(friday))
        assertEquals(false, item.isScheduledOn(friday.plusDays(1)))
        assertEquals(true, item.isScheduledOn(friday.plusDays(2)))
    }

    @Test
    fun `data survives saving and loading`() {
        val item = Item("a", "c", "a", WEEKDAYS, 540, monday).withDays(setOf(1, 3), monday.plusDays(7))
        val data = AppData(
            listOf(Category("c", "Home")), listOf(item), mapOf(monday.toString() to setOf("a")),
            AppSettings(lockEnabled = false, summaryMinutes = 1200), monday,
        )
        assertEquals(data, AppData.fromJson(data.toJson()))
    }

    @Test
    fun `data from version 1_0 still loads`() {
        val data = AppData.fromJson(
            """{"version":1,"createdOn":"2026-12-14","categories":[{"id":"c","name":"Home"}],
            "items":[{"id":"a","categoryId":"c","name":"Water","days":[1,2],"reminder":540}],
            "done":{"2026-12-14":["a"]},"settings":{"lock":true}}""",
        )
        assertEquals(Item("a", "c", "Water", setOf(1, 2), 540, monday), data.items.single())
        assertEquals(true, data.isDone("a", monday))
    }

    @Test
    fun `backups open only with their password`() {
        val blob = BackupCrypto.encrypt("hello".toByteArray(), "secret1")
        assertArrayEquals("hello".toByteArray(), BackupCrypto.decrypt(blob, "secret1"))
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(blob, "secret2") }
        assertThrows(BackupCrypto.WrongPasswordException::class.java) { BackupCrypto.decrypt(ByteArray(99), "secret1") }
    }

    @Test
    fun `backups from version 1_0 still open`() {
        val blob = Base64.getDecoder().decode("RENCMQABAgMEBQYHCAkKCwwNDg8AAQIDBAUGBwgJCgvtOv7EHOJrhnSNHFFQNvzSeRyQ31w=")
        assertArrayEquals("hello".toByteArray(), BackupCrypto.decrypt(blob, "secret1"))
    }
}
