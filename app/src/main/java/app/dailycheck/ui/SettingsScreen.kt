package app.dailycheck.ui

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.dailycheck.AppData
import app.dailycheck.BackupCrypto
import app.dailycheck.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(data: AppData) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings = data.settings

    // Re-check system permissions whenever the user comes back to the app.
    var resumeCount by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumeCount++
        onPauseOrDispose { }
    }
    val notificationsOn = remember(resumeCount) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val exactAlarmsOn = remember(resumeCount) {
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    var pickingSummaryTime by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf<String?>(null) }
    var askExportPassword by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImport by remember { mutableStateOf<AppData?>(null) }

    fun message(text: String) = scope.launch { snackbar.showSnackbar(text) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        val password = exportPassword
        exportPassword = null
        if (uri == null || password == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val blob = BackupCrypto.encrypt(Repo.data.value.toJson().encodeToByteArray(), password)
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(blob) }
                }.isSuccess
            }
            message(if (ok) "Backup saved" else "Could not save the backup")
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        importUri = uri
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = { TopAppBar(title = { Text("Settings") }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Section("Security")
            ListItem(
                headlineContent = { Text("App lock") },
                supportingContent = { Text("Ask for fingerprint, face or phone PIN to open the app") },
                trailingContent = {
                    Switch(
                        checked = settings.lockEnabled,
                        onCheckedChange = { on -> Repo.updateSettings { it.copy(lockEnabled = on) } },
                    )
                },
            )

            Section("Notifications")
            val summary = settings.summaryMinutes
            ListItem(
                headlineContent = { Text("Daily summary") },
                supportingContent = {
                    Text(
                        if (summary == null) "Off. One notification listing what's still unchecked."
                        else "At ${formatTime(summary)}, if anything is still unchecked. Tap to change."
                    )
                },
                trailingContent = {
                    Switch(
                        checked = summary != null,
                        onCheckedChange = { on ->
                            if (on) pickingSummaryTime = true
                            else Repo.updateSettings { it.copy(summaryMinutes = null) }
                        },
                    )
                },
                modifier = Modifier.clickable(enabled = summary != null) { pickingSummaryTime = true },
            )
            Text(
                "Reminders for a specific item are set when you edit that item (pencil on the Today tab).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (!notificationsOn) {
                ListItem(
                    headlineContent = { Text("Notifications are turned off") },
                    supportingContent = { Text("Reminders can't be shown until you allow them") },
                    trailingContent = {
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            )
                        }) { Text("Allow") }
                    },
                )
            }
            if (!exactAlarmsOn && Build.VERSION.SDK_INT >= 31) {
                ListItem(
                    headlineContent = { Text("Exact timing is off") },
                    supportingContent = { Text("Reminders may arrive a few minutes late") },
                    trailingContent = {
                        TextButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                            )
                        }) { Text("Allow") }
                    },
                )
            }

            Section("Backup")
            ListItem(
                headlineContent = { Text("Export encrypted backup") },
                supportingContent = { Text("Save a password-protected file with all your lists and history") },
                modifier = Modifier.clickable { askExportPassword = true },
            )
            ListItem(
                headlineContent = { Text("Restore from backup") },
                supportingContent = { Text("Replaces everything currently on this phone") },
                modifier = Modifier.clickable { importLauncher.launch(arrayOf("*/*")) },
            )

            Section("Privacy")
            Text(
                "Everything is stored only on this phone, encrypted with a key kept in the phone's " +
                    "secure hardware. The app has no internet permission and is excluded from Google " +
                    "cloud backups, so nothing ever leaves the device unless you export a backup.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }

    if (pickingSummaryTime) {
        TimePickerDialog(
            initialMinutes = settings.summaryMinutes ?: (20 * 60),
            onDismiss = { pickingSummaryTime = false },
            onConfirm = { minutes ->
                Repo.updateSettings { it.copy(summaryMinutes = minutes) }
                pickingSummaryTime = false
            },
        )
    }

    if (askExportPassword) {
        PasswordDialog(
            title = "Backup password",
            message = "You'll need this password to restore the backup. It can't be recovered if you forget it.",
            confirm = true,
            onDismiss = { askExportPassword = false },
            onConfirm = { password ->
                askExportPassword = false
                exportPassword = password
                exportLauncher.launch("daily-check-backup-${LocalDate.now()}.dcb")
            },
        )
    }

    importUri?.let { uri ->
        PasswordDialog(
            title = "Restore backup",
            message = "Enter the password you used when exporting this backup.",
            confirm = false,
            onDismiss = { importUri = null },
            onConfirm = { password ->
                importUri = null
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val blob = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                            AppData.fromJson(BackupCrypto.decrypt(blob, password).decodeToString())
                        }
                    }
                    result.onSuccess { pendingImport = it }
                    result.onFailure {
                        message(
                            if (it is BackupCrypto.WrongPasswordException) "Wrong password, or not a Daily Check backup"
                            else "Could not read that file"
                        )
                    }
                }
            },
        )
    }

    pendingImport?.let { imported ->
        ConfirmDialog(
            title = "Replace current data?",
            text = "The backup has ${imported.categories.size} categories and ${imported.items.size} items. " +
                "Everything on this phone will be replaced.",
            confirmLabel = "Replace",
            onDismiss = { pendingImport = null },
            onConfirm = {
                Repo.replaceAll(imported)
                pendingImport = null
                message("Backup restored")
            },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}
