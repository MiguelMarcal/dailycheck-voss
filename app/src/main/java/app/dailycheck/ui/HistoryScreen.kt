package app.dailycheck.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.dailycheck.AppData
import app.dailycheck.Item
import app.dailycheck.Repo
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private enum class DayStatus { NONE, ALL, PARTIAL, MISSED }

/** What the calendar is filtered to: everything, one category, or one task. */
private data class HistoryFilter(val categoryId: String? = null, val itemId: String? = null) {
    fun includes(item: Item) = when {
        itemId != null -> item.id == itemId
        categoryId != null -> item.categoryId == categoryId
        else -> true
    }
}

private fun AppData.itemsOn(date: LocalDate, filter: HistoryFilter) = itemsOn(date).filter(filter::includes)

private fun dayStatus(data: AppData, date: LocalDate, today: LocalDate, filter: HistoryFilter): DayStatus {
    if (date.isAfter(today) || date.isBefore(data.createdOn)) return DayStatus.NONE
    val items = data.itemsOn(date, filter)
    if (items.isEmpty()) return DayStatus.NONE
    val done = items.count { data.isDone(it.id, date) }
    return when {
        done == items.size -> DayStatus.ALL
        done > 0 -> DayStatus.PARTIAL
        date == today -> DayStatus.NONE // today isn't over yet
        else -> DayStatus.MISSED
    }
}

/** Days in a row with everything done. Today only counts once it's complete; empty days are skipped. */
private fun currentStreak(data: AppData, today: LocalDate, filter: HistoryFilter): Int {
    fun complete(d: LocalDate): Boolean? {
        val items = data.itemsOn(d, filter)
        return if (items.isEmpty()) null else items.all { data.isDone(it.id, d) }
    }
    var day = if (complete(today) == true) today else today.minusDays(1)
    var streak = 0
    while (!day.isBefore(data.createdOn)) {
        when (complete(day)) {
            true -> streak++
            false -> return streak
            null -> Unit
        }
        day = day.minusDays(1)
    }
    return streak
}

/** (days fully done, days that counted) in a month, up to today. Today counts only once complete. */
private fun monthStats(data: AppData, month: YearMonth, today: LocalDate, filter: HistoryFilter): Pair<Int, Int> {
    var done = 0
    var total = 0
    for (day in 1..month.lengthOfMonth()) {
        val date = month.atDay(day)
        val status = dayStatus(data, date, today, filter)
        if (status == DayStatus.NONE || (date == today && status != DayStatus.ALL)) continue
        total++
        if (status == DayStatus.ALL) done++
    }
    return done to total
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(data: AppData, today: LocalDate) {
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today)) }
    var selected by rememberSaveable { mutableStateOf(today) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var itemId by rememberSaveable { mutableStateOf<String?>(null) }

    // Drop the filter if its category or task was deleted.
    val category = data.categories.firstOrNull { it.id == categoryId }
    val item = data.items.firstOrNull { it.id == itemId && it.categoryId == category?.id }
    val filter = HistoryFilter(category?.id, item?.id)
    val singleTask = item != null

    val streak = remember(data, today, filter) { currentStreak(data, today, filter) }
    val (doneDays, countedDays) = remember(data, month, today, filter) { monthStats(data, month, today, filter) }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = { TopAppBar(title = { Text("History") }) },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChipRow {
                        FilterChip(
                            selected = category == null,
                            onClick = { categoryId = null; itemId = null },
                            label = { Text("All") },
                        )
                        data.categories.forEach { c ->
                            FilterChip(
                                selected = c.id == category?.id,
                                onClick = { categoryId = c.id; itemId = null },
                                label = { Text(c.name) },
                            )
                        }
                    }
                    if (category != null) {
                        ChipRow {
                            FilterChip(
                                selected = item == null,
                                onClick = { itemId = null },
                                label = { Text("All tasks") },
                            )
                            data.itemsIn(category.id).forEach { i ->
                                FilterChip(
                                    selected = i.id == item?.id,
                                    onClick = { itemId = i.id },
                                    label = { Text(i.name) },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            item?.name ?: category?.name ?: "Everything",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            if (streak == 1) "1 day streak" else "$streak day streak",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (countedDays == 0) "Nothing to count in ${month.format(monthName)} yet"
                            else "Done $doneDays of $countedDays days in ${month.format(monthName)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = month.minusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month")
                    }
                    Text(
                        month.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(enabled = month < YearMonth.from(today), onClick = { month = month.plusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
                MonthGrid(data, month, today, selected, filter) { selected = it }
                Legend(singleTask)
            }
            item { DayDetail(data, selected, today, filter) }
        }
    }
}

private val monthName: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM")

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun MonthGrid(
    data: AppData,
    month: YearMonth,
    today: LocalDate,
    selected: LocalDate,
    filter: HistoryFilter,
    onSelect: (LocalDate) -> Unit,
) {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val cells = offset + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    Column {
        Row {
            (1..7).forEach {
                Text(
                    shortDay(it).take(2),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                )
            }
        }
        repeat(rows) { row ->
            Row {
                repeat(7) { col ->
                    val dayNumber = row * 7 + col - offset + 1
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                        if (dayNumber in 1..month.lengthOfMonth()) {
                            val date = month.atDay(dayNumber)
                            DayCell(dayNumber, dayStatus(data, date, today, filter), date == today, date == selected) {
                                if (!date.isAfter(today)) onSelect(date)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusColors(status: DayStatus): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (status) {
        DayStatus.ALL -> c.primary to c.onPrimary
        DayStatus.PARTIAL -> c.primaryContainer to c.onPrimaryContainer
        DayStatus.MISSED -> c.errorContainer to c.onErrorContainer
        DayStatus.NONE -> Color.Transparent to c.onSurface
    }
}

@Composable
private fun DayCell(day: Int, status: DayStatus, isToday: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val (bg, fg) = statusColors(status)
    var modifier = Modifier.fillMaxSize().clip(CircleShape).background(bg)
    if (isSelected) {
        modifier = modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
    } else if (isToday) {
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
    }
    Box(modifier.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            day.toString(),
            color = fg,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isToday) FontWeight.Bold else null,
        )
    }
}

@Composable
private fun Legend(singleTask: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
    ) {
        val entries = if (singleTask) {
            listOf(DayStatus.ALL to "Done", DayStatus.MISSED to "Not done")
        } else {
            listOf(DayStatus.ALL to "All done", DayStatus.PARTIAL to "Some", DayStatus.MISSED to "None")
        }
        entries.forEach { (s, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(statusColors(s).first))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DayDetail(data: AppData, date: LocalDate, today: LocalDate, filter: HistoryFilter) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            if (date == today) "Today" else date.format(dayTitleFormat),
            style = MaterialTheme.typography.titleMedium,
        )
        val items = data.itemsOn(date, filter)
        if (items.isEmpty()) {
            Text(
                "Nothing was scheduled.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return
        }
        if (date != today) {
            Text(
                "Forgot to tick something? You can fix it here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        data.categories.forEach { category ->
            val inCategory = items.filter { it.categoryId == category.id }
            if (inCategory.isEmpty()) return@forEach
            Text(
                category.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp),
            )
            inCategory.forEach { item ->
                val done = data.isDone(item.id, date)
                Row(
                    Modifier.fillMaxWidth().clickable { Repo.setDone(item.id, date, !done) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = done, onCheckedChange = { Repo.setDone(item.id, date, it) })
                    Text(item.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}
