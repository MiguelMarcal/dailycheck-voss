package app.dailycheck

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate

/** Single source of truth. Every change is written to the encrypted file right away. */
object Repo {
    private lateinit var appContext: Context
    private lateinit var file: File
    private val state = MutableStateFlow(AppData())
    val data: StateFlow<AppData> get() = state

    @Volatile
    private var ready = false

    /** The saved lists couldn't be read, so the app started over. Stays true until the user has been told. */
    var startedOver: Boolean
        get() = uiPrefs.getBoolean("startedOver", false)
        set(value) = uiPrefs.edit().putBoolean("startedOver", value).apply()
    private val uiPrefs get() = appContext.getSharedPreferences("ui", Context.MODE_PRIVATE)

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        appContext = context.applicationContext
        file = File(appContext.filesDir, "data.enc")
        state.value = load()
        ready = true
    }

    private fun load(): AppData {
        if (!file.exists()) return AppData.starter().also(::write)
        repeat(3) {
            try {
                return AppData.fromJson(LocalCrypto.decrypt(file.readBytes()).decodeToString())
            } catch (e: Exception) {
                // The keystore can fail for a moment, so try again before giving up.
                Log.e("DailyCheck", "Could not read data file", e)
                Thread.sleep(200)
            }
        }
        // Never silently destroy data: keep the unreadable file aside, start fresh and say so.
        file.renameTo(File(file.path + ".unreadable-" + System.currentTimeMillis()))
        startedOver = true
        return AppData.starter().also(::write)
    }

    private fun write(data: AppData) {
        val tmp = File(file.path + ".tmp")
        FileOutputStream(tmp).use {
            it.write(LocalCrypto.encrypt(data.toJson().encodeToByteArray()))
            it.fd.sync() // otherwise a power cut can leave an empty file behind
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    @Synchronized
    private fun update(change: (AppData) -> AppData) {
        val old = state.value
        val new = change(old)
        if (new == old) return
        write(new)
        state.value = new
        Reminders.sync(appContext, new, before = old)
    }

    // --- Checklist ---

    fun setDone(itemId: String, date: LocalDate, done: Boolean) {
        update { d ->
            val key = date.toString()
            val current = d.done[key].orEmpty()
            val next = if (done) current + itemId else current - itemId
            d.copy(done = if (next.isEmpty()) d.done - key else d.done + (key to next))
        }
        if (done && date == LocalDate.now()) {
            Reminders.cancelNotification(appContext, itemId)
            if (state.value.leftOn(date).isEmpty()) Reminders.cancelNotification(appContext, Reminders.SUMMARY)
        }
    }

    // --- Categories ---

    fun addCategory(name: String): String {
        val category = Category(newId(), name.trim())
        update { it.copy(categories = it.categories + category) }
        return category.id
    }

    fun renameCategory(id: String, name: String) = update { d ->
        d.copy(categories = d.categories.map { if (it.id == id) it.copy(name = name.trim()) else it })
    }

    fun deleteCategory(id: String) = update { d ->
        d.itemsIn(id).fold(d) { data, item -> data.without(item.id) }
            .copy(categories = d.categories.filterNot { it.id == id })
    }

    fun moveCategory(id: String, delta: Int) = update { d ->
        d.copy(categories = d.categories.swapped(d.categories.indexOfFirst { it.id == id }, delta))
    }

    // --- Items ---

    fun saveItem(item: Item) = update { d ->
        if (d.items.any { it.id == item.id }) {
            d.copy(items = d.items.map { if (it.id == item.id) item else it })
        } else {
            d.copy(items = d.items + item)
        }
    }

    fun deleteItem(id: String) = update { it.without(id) }

    private fun AppData.without(itemId: String) = copy(
        items = items.filterNot { it.id == itemId },
        done = done.mapValues { (_, ids) -> ids - itemId }.filterValues { it.isNotEmpty() },
    )

    /** Moves an item up (-1) or down (+1) within its own category. */
    fun moveItem(id: String, delta: Int) = update { d ->
        val item = d.items.firstOrNull { it.id == id } ?: return@update d
        val siblings = d.itemsIn(item.categoryId)
        val other = siblings.getOrNull(siblings.indexOf(item) + delta) ?: return@update d
        val list = d.items.toMutableList()
        val a = list.indexOf(item)
        val b = list.indexOf(other)
        list[a] = other
        list[b] = item
        d.copy(items = list)
    }

    // --- Settings & backup ---

    fun updateSettings(change: (AppSettings) -> AppSettings) =
        update { it.copy(settings = change(it.settings)) }

    fun replaceAll(data: AppData) = update { data }

    private fun <T> List<T>.swapped(index: Int, delta: Int): List<T> {
        val target = index + delta
        if (index !in indices || target !in indices) return this
        return toMutableList().also {
            val tmp = it[index]
            it[index] = it[target]
            it[target] = tmp
        }
    }
}
