package app.dailycheck

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

/** ISO day numbers: 1 = Monday ... 7 = Sunday. */
val ALL_DAYS: Set<Int> = (1..7).toSet()
val WEEKDAYS: Set<Int> = (1..5).toSet()

fun newId(): String = UUID.randomUUID().toString()

data class Category(val id: String, val name: String)

data class Item(
    val id: String,
    val categoryId: String,
    val name: String,
    val days: Set<Int> = ALL_DAYS,
    /** Minutes after midnight, or null for no reminder. */
    val reminderMinutes: Int? = null,
) {
    fun isScheduledOn(date: LocalDate) = date.dayOfWeek.value in days
}

data class AppSettings(
    val lockEnabled: Boolean = true,
    /** Daily "what's left" summary, minutes after midnight, or null when off. */
    val summaryMinutes: Int? = null,
)

data class AppData(
    val categories: List<Category> = emptyList(),
    val items: List<Item> = emptyList(),
    /** ISO date ("2026-12-14") -> ids of the items ticked off that day. */
    val done: Map<String, Set<String>> = emptyMap(),
    val settings: AppSettings = AppSettings(),
    /** First day the app was used; history before it is shown as empty. */
    val createdOn: LocalDate = LocalDate.now(),
) {
    fun isDone(itemId: String, date: LocalDate) = done[date.toString()]?.contains(itemId) == true

    fun itemsIn(categoryId: String) = items.filter { it.categoryId == categoryId }

    /** Items that count for a day: scheduled that weekday, plus anything ticked off that day. */
    fun itemsOn(date: LocalDate): List<Item> {
        val ticked = done[date.toString()].orEmpty()
        return items.filter { it.isScheduledOn(date) || it.id in ticked }
    }

    fun toJson(): String = JSONObject().apply {
        put("version", 1)
        put("createdOn", createdOn.toString())
        put("categories", JSONArray().apply {
            categories.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
        })
        put("items", JSONArray().apply {
            items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("categoryId", item.categoryId)
                    put("name", item.name)
                    put("days", JSONArray(item.days.sorted()))
                    item.reminderMinutes?.let { put("reminder", it) }
                })
            }
        })
        put("done", JSONObject().apply {
            done.forEach { (date, ids) -> put(date, JSONArray(ids.toList())) }
        })
        put("settings", JSONObject().apply {
            put("lock", settings.lockEnabled)
            settings.summaryMinutes?.let { put("summary", it) }
        })
    }.toString()

    companion object {
        fun fromJson(text: String): AppData {
            val o = JSONObject(text)
            val categories = o.getJSONArray("categories").objects().map {
                Category(it.getString("id"), it.getString("name"))
            }
            val items = o.getJSONArray("items").objects().map {
                val days = it.getJSONArray("days")
                Item(
                    id = it.getString("id"),
                    categoryId = it.getString("categoryId"),
                    name = it.getString("name"),
                    days = (0 until days.length()).map { i -> days.getInt(i) }.toSet(),
                    reminderMinutes = if (it.has("reminder")) it.getInt("reminder") else null,
                )
            }
            val doneJson = o.getJSONObject("done")
            val done = doneJson.keys().asSequence().associateWith { key ->
                val arr = doneJson.getJSONArray(key)
                (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            val s = o.getJSONObject("settings")
            return AppData(
                categories = categories,
                items = items,
                done = done,
                settings = AppSettings(
                    lockEnabled = s.optBoolean("lock", true),
                    summaryMinutes = if (s.has("summary")) s.getInt("summary") else null,
                ),
                createdOn = LocalDate.parse(o.getString("createdOn")),
            )
        }

        /** Starter content for the first launch; everything is editable. */
        fun starter(): AppData {
            val personal = Category(newId(), "Personal")
            val work = Category(newId(), "Work")
            return AppData(
                categories = listOf(personal, work),
                items = listOf(
                    Item(newId(), personal.id, "Drink a glass of water", reminderMinutes = 9 * 60),
                    Item(newId(), personal.id, "Go for a walk"),
                    Item(newId(), work.id, "Plan the day", days = WEEKDAYS),
                ),
            )
        }

        private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    }
}
