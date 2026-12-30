package app.dailycheck.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.dailycheck.ALL_DAYS
import app.dailycheck.AppData
import app.dailycheck.Category
import app.dailycheck.Item
import app.dailycheck.ReminderProblem
import app.dailycheck.Repo
import app.dailycheck.newId
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(data: AppData, today: LocalDate, problems: List<ReminderProblem>) {
    var editMode by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingItem by remember { mutableStateOf<Item?>(null) }
    var categoryDialog by remember { mutableStateOf<Category?>(null) } // id "" means new
    var deletingCategory by remember { mutableStateOf<Category?>(null) }

    val categories = data.categories
    val selectedIndex = categories.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    val category = categories.getOrNull(selectedIndex)

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (editMode) "Edit lists" else "Today")
                        Text(
                            today.format(dayTitleFormat),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (editMode) {
                        TextButton(onClick = { editMode = false }) { Text("Done") }
                    } else {
                        IconButton(onClick = { editMode = true }) { Icon(Icons.Default.Edit, "Edit lists") }
                    }
                },
            )
        },
        floatingActionButton = {
            if (editMode && category != null) {
                ExtendedFloatingActionButton(
                    onClick = { editingItem = Item(newId(), category.id, "") },
                    icon = { Icon(Icons.Default.Add, "Add item") },
                    text = { Text("Add item") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (!editMode) ReminderProblemBanner(problems, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (categories.isNotEmpty()) {
                ScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 8.dp) {
                    categories.forEachIndexed { index, c ->
                        val scheduled = data.itemsIn(c.id).filter { it.isScheduledOn(today) }
                        val doneCount = scheduled.count { data.isDone(it.id, today) }
                        val label = if (editMode || scheduled.isEmpty()) c.name else "${c.name}  $doneCount/${scheduled.size}"
                        Tab(
                            selected = index == selectedIndex,
                            onClick = { selectedId = c.id },
                            text = { Text(label) },
                        )
                    }
                    if (editMode) {
                        Tab(
                            selected = false,
                            onClick = { categoryDialog = Category("", "") },
                            icon = { Icon(Icons.Default.Add, "Add category") },
                        )
                    }
                }
            }

            when {
                category == null -> Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    EmptyHint("No categories yet. Create one, like \"Personal\" or \"Work\".")
                    Button(onClick = { categoryDialog = Category("", "") }) { Text("Create category") }
                }

                editMode -> EditList(
                    data = data,
                    category = category,
                    isFirst = selectedIndex == 0,
                    isLast = selectedIndex == categories.lastIndex,
                    onRename = { categoryDialog = category },
                    onDelete = { deletingCategory = category },
                    onEditItem = { editingItem = it },
                )

                else -> Checklist(data, category, today)
            }
        }
    }

    categoryDialog?.let { c ->
        val isNew = c.id.isEmpty()
        NameDialog(
            title = if (isNew) "New category" else "Rename category",
            initial = c.name,
            confirmLabel = if (isNew) "Create" else "Save",
            onDismiss = { categoryDialog = null },
            onConfirm = { name ->
                if (isNew) selectedId = Repo.addCategory(name) else Repo.renameCategory(c.id, name)
                categoryDialog = null
            },
        )
    }

    deletingCategory?.let { c ->
        val count = data.itemsIn(c.id).size
        ConfirmDialog(
            title = "Delete \"${c.name}\"?",
            text = if (count == 0) "This category is empty." else "Its $count item(s) will be deleted too.",
            confirmLabel = "Delete",
            onDismiss = { deletingCategory = null },
            onConfirm = {
                Repo.deleteCategory(c.id)
                deletingCategory = null
                selectedId = null
            },
        )
    }

    editingItem?.let { item ->
        ItemDialog(
            item = item,
            categories = categories,
            isNew = data.items.none { it.id == item.id },
            onDismiss = { editingItem = null },
            onSave = {
                Repo.saveItem(it)
                editingItem = null
            },
            onDelete = {
                Repo.deleteItem(item.id)
                editingItem = null
            },
        )
    }
}

@Composable
private fun Checklist(data: AppData, category: Category, today: LocalDate) {
    val all = data.itemsIn(category.id)
    val scheduled = all.filter { it.isScheduledOn(today) }
    val doneCount = scheduled.count { data.isDone(it.id, today) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (scheduled.isEmpty()) {
            item {
                EmptyHint(
                    if (all.isEmpty()) "No items here yet. Tap the pencil to add some."
                    else "Nothing scheduled for today."
                )
            }
        } else {
            item {
                Column(Modifier.padding(bottom = 4.dp)) {
                    Text(
                        if (doneCount == scheduled.size) "All done for today" else "$doneCount of ${scheduled.size} done",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { doneCount.toFloat() / scheduled.size },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(scheduled, key = { it.id }) { item ->
                val done = data.isDone(item.id, today)
                CheckRow(item, done) { Repo.setDone(item.id, today, !done) }
            }
        }
        val notToday = all.size - scheduled.size
        if (notToday > 0) {
            item {
                Text(
                    "$notToday more not scheduled today",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun CheckRow(item: Item, done: Boolean, onToggle: () -> Unit) {
    Card(
        onClick = onToggle,
        colors = CardDefaults.cardColors(
            containerColor = if (done) MaterialTheme.colorScheme.surfaceContainerHighest
            else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = done, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    item.name,
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                item.reminderMinutes?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Notifications, null, Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            formatTime(it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditList(
    data: AppData,
    category: Category,
    isFirst: Boolean,
    isLast: Boolean,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onEditItem: (Item) -> Unit,
) {
    val items = data.itemsIn(category.id)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(
                Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(category.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(enabled = !isFirst, onClick = { Repo.moveCategory(category.id, -1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Move category left")
                }
                IconButton(enabled = !isLast, onClick = { Repo.moveCategory(category.id, 1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Move category right")
                }
                IconButton(onClick = onRename) { Icon(Icons.Default.Edit, "Rename category") }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Delete category", tint = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider()
        }
        if (items.isEmpty()) item { EmptyHint("No items yet. Tap \"Add item\".") }
        itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
            ListItem(
                headlineContent = { Text(item.name) },
                supportingContent = { Text(scheduleText(item)) },
                trailingContent = {
                    Row {
                        IconButton(enabled = index > 0, onClick = { Repo.moveItem(item.id, -1) }) {
                            Icon(Icons.Default.KeyboardArrowUp, "Move up")
                        }
                        IconButton(enabled = index < items.lastIndex, onClick = { Repo.moveItem(item.id, 1) }) {
                            Icon(Icons.Default.KeyboardArrowDown, "Move down")
                        }
                    }
                },
                modifier = Modifier.clickable { onEditItem(item) },
            )
        }
        if (items.isNotEmpty()) {
            item {
                Text(
                    "Tap an item to edit it, change its days, set a reminder or delete it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemDialog(
    item: Item,
    categories: List<Category>,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (Item) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(item.name) }
    var categoryId by remember { mutableStateOf(item.categoryId) }
    var days by remember { mutableStateOf(item.days) }
    var reminder by remember { mutableStateOf(item.reminderMinutes) }
    var pickingTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "New item" else "Edit item") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (categories.size > 1) {
                    Text("Category", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { c ->
                            FilterChip(
                                selected = c.id == categoryId,
                                onClick = { categoryId = c.id },
                                label = { Text(c.name) },
                            )
                        }
                    }
                }

                Text("Repeat on", style = MaterialTheme.typography.labelLarge)
                FilterChip(
                    selected = days == ALL_DAYS,
                    onClick = { days = if (days == ALL_DAYS) emptySet() else ALL_DAYS },
                    label = { Text("Every day") },
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(
                            selected = d in days,
                            onClick = { days = if (d in days) days - d else days + d },
                            label = { Text(shortDay(d)) },
                        )
                    }
                }
                if (days.isEmpty()) {
                    Text(
                        "Pick at least one day",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Reminder", style = MaterialTheme.typography.labelLarge)
                        val r = reminder
                        Text(
                            if (r == null) "Off" else "At ${formatTime(r)} on the days above",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = reminder != null,
                        onCheckedChange = { on -> if (on) pickingTime = true else reminder = null },
                    )
                }
                if (reminder != null) {
                    TextButton(onClick = { pickingTime = true }) { Text("Change time") }
                }

                if (!isNew) {
                    TextButton(
                        onClick = { confirmDelete = true },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Default.Delete, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Delete item")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && days.isNotEmpty(),
                onClick = {
                    onSave(
                        item.withDays(days, LocalDate.now())
                            .copy(name = name.trim(), categoryId = categoryId, reminderMinutes = reminder)
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickingTime) {
        TimePickerDialog(
            initialMinutes = reminder ?: (9 * 60),
            onDismiss = { pickingTime = false },
            onConfirm = {
                reminder = it
                pickingTime = false
            },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete \"${item.name}\"?",
            text = "It will also disappear from your history.",
            confirmLabel = "Delete",
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete,
        )
    }
}
