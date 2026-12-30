package app.dailycheck.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dailycheck.Repo

@Composable
fun AppRoot() {
    val data by Repo.data.collectAsStateWithLifecycle()
    val today = rememberToday()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val hasReminders = data.settings.summaryMinutes != null || data.items.any { it.reminderMinutes != null }
    val problems = if (hasReminders) rememberReminderProblems() else emptyList()
    AskForNotifications(hasReminders)

    var startedOver by remember { mutableStateOf(Repo.startedOver) }
    if (startedOver) {
        val dismiss = {
            startedOver = false
            Repo.startedOver = false
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Your lists couldn't be opened") },
            text = { Text("DailyCheck had to start over. If you have a backup, you can restore it in Settings.") },
            confirmButton = { TextButton(onClick = dismiss) { Text("OK") } },
        )
    }

    val tabs = listOf(
        "Today" to Icons.Default.CheckCircle,
        "History" to Icons.Default.DateRange,
        "Settings" to Icons.Default.Settings,
    )
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { padding ->
        // Each screen draws its own top bar (which handles the status bar inset).
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (tab) {
                0 -> TodayScreen(data, today, problems)
                1 -> HistoryScreen(data, today)
                else -> SettingsScreen(data, problems)
            }
        }
    }
}
