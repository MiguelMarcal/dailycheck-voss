package app.dailycheck.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.dailycheck.ReminderProblem
import app.dailycheck.Reminders

/** Checked again whenever the user comes back to the app, for example from the system settings. */
@Composable
fun rememberReminderProblems(): List<ReminderProblem> {
    val context = LocalContext.current
    var problems by remember { mutableStateOf(emptyList<ReminderProblem>()) }
    LifecycleResumeEffect(Unit) {
        problems = Reminders.problems(context)
        onPauseOrDispose { }
    }
    return problems
}

/** Asks as soon as there is a reminder to show. Android itself stops asking after two refusals. */
@Composable
fun AskForNotifications(hasReminders: Boolean) {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(hasReminders) {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (hasReminders && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            launcher.launch(permission)
        }
    }
}

/** The most serious problem as a card. The battery one is only advice, so it can be dismissed. */
@Composable
fun ReminderProblemBanner(problems: List<ReminderProblem>, modifier: Modifier = Modifier) {
    val prefs = LocalContext.current.getSharedPreferences("ui", Context.MODE_PRIVATE)
    var batteryDismissed by remember { mutableStateOf(prefs.getBoolean("batteryDismissed", false)) }
    val problem = problems.firstOrNull { it != ReminderProblem.BATTERY_OPTIMIZED || !batteryDismissed } ?: return
    ReminderProblemCard(
        problem,
        modifier,
        onDismiss = if (problem != ReminderProblem.BATTERY_OPTIMIZED) null else {
            {
                prefs.edit().putBoolean("batteryDismissed", true).apply()
                batteryDismissed = true
            }
        },
    )
}

@Composable
fun ReminderProblemCard(problem: ReminderProblem, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    val context = LocalContext.current
    val (title, text) = when (problem) {
        ReminderProblem.NOTIFICATIONS_OFF, ReminderProblem.CHANNEL_OFF ->
            "Notifications are turned off" to "Your reminders can't be shown until you allow them."
        ReminderProblem.BACKGROUND_RESTRICTED ->
            "Reminders are blocked" to "Battery use is set to Restricted. Open Battery and choose Unrestricted."
        ReminderProblem.INEXACT ->
            "Exact timing is off" to "Reminders may arrive late."
        ReminderProblem.BATTERY_OPTIMIZED ->
            "Your phone may delay reminders" to
                "Some phones stop apps in the background to save battery. Let DailyCheck keep running so reminders arrive."
    }
    val colors = MaterialTheme.colorScheme
    val advice = problem == ReminderProblem.BATTERY_OPTIMIZED
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (advice) colors.secondaryContainer else colors.errorContainer,
            contentColor = if (advice) colors.onSecondaryContainer else colors.onErrorContainer,
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.align(Alignment.End)) {
                onDismiss?.let { TextButton(onClick = it) { Text("Not now") } }
                TextButton(onClick = { context.startActivity(Reminders.settingsFor(context, problem)) }) { Text("Fix") }
            }
        }
    }
}
