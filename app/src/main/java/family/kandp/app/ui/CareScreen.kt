package family.kandp.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import family.kandp.app.care.Bucket
import family.kandp.app.care.CareTask
import family.kandp.app.care.Reminders
import family.kandp.app.care.careSummary
import family.kandp.app.care.niceDate
import family.kandp.app.care.openTasks
import family.kandp.app.care.whenText
import family.kandp.app.ha.Conn
import family.kandp.app.ha.HomeAssistant
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun CareRoute(ha: HomeAssistant, snackbar: SnackbarHostState) {
    val tasks by ha.care.collectAsStateWithLifecycle()
    val conn by ha.conn.collectAsStateWithLifecycle()
    val starterPending by ha.starterPending.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val reminders = remember { Reminders(context.applicationContext) }
    var allowed by remember { mutableStateOf(reminders.allowed) }
    var remindOn by remember { mutableStateOf(reminders.on) }
    var minute by remember { mutableIntStateOf(reminders.minuteOfDay) }
    var settingTime by rememberSaveable { mutableStateOf(false) }
    // null = closed, "" = new job, otherwise the job's id
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val today = LocalDate.now()

    LifecycleResumeEffect(Unit) {
        allowed = reminders.allowed
        onPauseOrDispose { }
    }

    fun openNotificationSettings() = context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        // Android stops showing the question after two refusals; only its settings page helps then.
        if (!ok && Build.VERSION.SDK_INT >= 33 &&
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false
        ) openNotificationSettings()
    }

    fun change(old: CareTask, new: CareTask, message: String) {
        scope.launch {
            if (!ha.careSave(new)) return@launch
            val r = snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) ha.careSave(old)
        }
    }

    CareContent(
        tasks = tasks,
        today = today,
        connected = conn == Conn.Connected,
        starterPending = starterPending,
        needsPermission = remindOn && !allowed,
        reminderText = if (remindOn) "Reminder at ${clock(minute)}" else "Reminders are off",
        onAllow = {
            if (Build.VERSION.SDK_INT >= 33) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else openNotificationSettings()
        },
        onReminder = { settingTime = true },
        onStarter = { ha.careLoadStarter() },
        onAdd = { editing = "" },
        onOpen = { editing = it.uid },
        onDone = { t ->
            val next = t.done(today)
            change(t, next, next.due?.takeIf { t.repeat != null }
                ?.let { "Done. Next: ${niceDate(it, today)}" } ?: "Done")
        },
    )

    editing?.let { id ->
        val task = tasks?.firstOrNull { it.uid == id }
        if (id.isEmpty() || task != null) {
            CareEditor(
                task = task,
                today = today,
                connected = conn == Conn.Connected,
                onClose = { editing = null },
                onSave = { ha.careSave(it) },
                onSkip = { t -> t.skipped(today).let { change(t, it, "Skipped. Next: ${niceDate(it.due ?: today, today)}") } },
                onDelete = { ha.careDelete(it) },
            )
        }
    }
    if (settingTime) {
        ReminderDialog(remindOn, minute, onClose = { settingTime = false }) { on, m ->
            reminders.on = on; reminders.minuteOfDay = m
            remindOn = on; minute = m; settingTime = false
        }
    }
}

private fun clock(minute: Int) =
    LocalTime.of(minute / 60, minute % 60).format(DateTimeFormatter.ofPattern("h:mm a"))

@Composable
fun CareContent(
    tasks: List<CareTask>?,
    today: LocalDate,
    connected: Boolean,
    starterPending: Boolean,
    needsPermission: Boolean,
    reminderText: String,
    onAllow: () -> Unit,
    onReminder: () -> Unit,
    onStarter: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (CareTask) -> Unit,
    onDone: (CareTask) -> Unit,
) {
    Page(
        kicker = if (tasks == null) (if (connected) "Loading…" else "Not connected yet") else careSummary(tasks, today),
        title = "Home care",
        action = {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (connected) K.blue else K.surface2)
                    .clickable(enabled = connected, role = Role.Button, onClick = onAdd)
                    .semantics { contentDescription = "Add a job" },
                contentAlignment = Alignment.Center,
            ) { Icon(KIcons.plus, null, tint = if (connected) K.bg else K.muted, modifier = Modifier.size(22.dp)) }
        },
    ) {
        if (tasks != null && (tasks.none { !it.completed } || starterPending)) {
            KCard {
                Text(if (starterPending) "The starter list isn't complete" else "Start with a ready-made list",
                    color = K.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("18 common jobs, from air filters to winterizing the hose bibs. Edit or delete any of them afterwards.",
                    color = K.muted, fontSize = 14.sp)
                Button(onClick = onStarter, enabled = connected) {
                    Text(if (starterPending) "Finish loading" else "Load starter list")
                }
            }
        }
        if (needsPermission && !tasks.isNullOrEmpty()) {
            KCard {
                Text("Get a reminder in the morning", color = K.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("One notification, only on days when something is due.", color = K.muted, fontSize = 14.sp)
                Button(onClick = onAllow) { Text("Allow notifications") }
            }
        }
        openTasks(tasks.orEmpty(), today).forEach { (bucket, list) ->
            SectionLabel(bucket.label, when (bucket) {
                Bucket.OVERDUE -> K.coralText
                Bucket.START -> K.green
                else -> K.text2
            })
            list.forEach { TaskRow(it, bucket, today, connected, onOpen, onDone) }
        }
        if (!tasks.isNullOrEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reminderText, color = K.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onReminder) { Text("Change", color = K.blue) }
            }
        }
    }
}

@Composable
private fun TaskRow(
    t: CareTask, bucket: Bucket, today: LocalDate, connected: Boolean,
    onOpen: (CareTask) -> Unit, onDone: (CareTask) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(K.surface).border(1.dp, K.line, shape)
            .clickable(onClickLabel = "Edit") { onOpen(t) }
            .padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.title, color = K.text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                t.whenText(today), fontSize = 12.sp,
                color = when (bucket) { Bucket.OVERDUE -> K.coralText; Bucket.START -> K.green; else -> K.muted },
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(48.dp).clip(CircleShape).border(1.dp, if (connected) K.lineStrong else K.line, CircleShape)
                .clickable(enabled = connected, role = Role.Button) { onDone(t) }
                .semantics { contentDescription = "Mark ${t.title} done" },
            contentAlignment = Alignment.Center,
        ) { Icon(KIcons.check, null, tint = if (connected) K.text else K.lineStrong, modifier = Modifier.size(20.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderDialog(on: Boolean, minute: Int, onClose: () -> Unit, onSave: (Boolean, Int) -> Unit) {
    var enabled by rememberSaveable { mutableStateOf(on) }
    val time = rememberTimePickerState(minute / 60, minute % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = K.surface,
        title = { Text("Morning reminder") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Remind me on this phone", modifier = Modifier.weight(1f))
                    Switch(enabled, { enabled = it })
                }
                if (enabled) { Spacer(Modifier.height(16.dp)); TimeInput(time) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(enabled, time.hour * 60 + time.minute) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
