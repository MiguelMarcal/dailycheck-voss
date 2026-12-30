package app.dailycheck.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dailycheck.AppData
import app.dailycheck.AppLock
import app.dailycheck.BackupCrypto
import app.dailycheck.ReminderProblem
import app.dailycheck.Reminders
import app.dailycheck.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(data: AppData, problems: List<ReminderProblem>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings = data.settings

    var pickingSummaryTime by remember { mutableStateOf(false) }
    var exportUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var importUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingImport by remember { mutableStateOf<AppData?>(null) }
    var working by remember { mutableStateOf<String?>(null) }

    fun message(text: String) = scope.launch { snackbar.showSnackbar(text) }

    /** Runs [task] off the main thread. Turning the password into a key takes seconds on purpose, so say what's going on. */
    suspend fun <T> work(label: String, task: () -> T): Result<T> {
        working = label
        return withContext(Dispatchers.IO) { runCatching(task) }.also { working = null }
    }

    /**
     * The file picker creates an empty file, which must not be mistaken for a backup. A file with content stays:
     * the user may have picked an older backup.
     */
    fun discardIfEmpty(uri: Uri) = scope.launch(Dispatchers.IO) {
        runCatching {
            val empty = context.contentResolver.openInputStream(uri)!!.use { it.read() } == -1
            if (empty) DocumentsContract.deleteDocument(context.contentResolver, uri)
        }
    }

    // The file comes first and the password second, so that the password never has to outlive a trip to the picker.
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri -> exportUri = uri }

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
                        onCheckedChange = { on ->
                            AppLock.unlocked = true // the user is already in; lock from the next time on
                            Repo.updateSettings { it.copy(lockEnabled = on) }
                        },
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
            val next = remember(data) { Reminders.nextReminder(data) }
            ListItem(
                headlineContent = { Text("Send a test reminder") },
                supportingContent = {
                    Text(next?.let { "Next real reminder: ${it.format(dayTitleFormat)}, ${formatTime(it.hour * 60 + it.minute)}" } ?: "No reminders set yet")
                },
                modifier = Modifier.clickable {
                    Reminders.sendTest(context)
                    message("It should arrive in about 10 seconds, also if you leave the app")
                },
            )
            problems.forEach { ReminderProblemCard(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }

            Section("Backup")
            ListItem(
                headlineContent = { Text("Export encrypted backup") },
                supportingContent = { Text("Save a password-protected file with all your lists and history") },
                modifier = Modifier.clickable {
                    AppLock.allowTimeToPickFile()
                    exportLauncher.launch("dailycheck-backup-${LocalDate.now()}.dcb")
                },
            )
            ListItem(
                headlineContent = { Text("Restore from backup") },
                supportingContent = { Text("Replaces everything currently on this phone") },
                modifier = Modifier.clickable {
                    AppLock.allowTimeToPickFile()
                    importLauncher.launch(arrayOf("*/*"))
                },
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

    exportUri?.let { uri ->
        PasswordDialog(
            title = "Backup password",
            message = "You'll need this password to restore the backup. It can't be recovered if you forget it.",
            confirm = true,
            onDismiss = {
                exportUri = null
                discardIfEmpty(uri)
                message("No backup was saved")
            },
            onConfirm = { password ->
                exportUri = null
                scope.launch {
                    val saved = work("Saving the backup") {
                        val blob = BackupCrypto.encrypt(data.toJson().encodeToByteArray(), password)
                        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(blob) }
                    }.isSuccess
                    if (!saved) discardIfEmpty(uri)
                    message(if (saved) "Backup saved" else "Could not save the backup")
                }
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
                    val result = work("Opening the backup") {
                        val blob = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                        AppData.fromJson(BackupCrypto.decrypt(blob, password).decodeToString())
                    }
                    result.onSuccess { pendingImport = it }
                    result.onFailure {
                        message(
                            if (it is BackupCrypto.WrongPasswordException) "Wrong password, or not a DailyCheck backup"
                            else "Could not read that file"
                        )
                    }
                }
            },
        )
    }

    working?.let { label ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(label) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {},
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
