package family.kandp.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import family.kandp.app.care.CareTask
import family.kandp.app.care.Repeat
import family.kandp.app.care.RepeatUnit
import family.kandp.app.care.niceDate
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun CareEditor(
    task: CareTask?,
    today: LocalDate,
    connected: Boolean,
    onClose: () -> Unit,
    onSave: suspend (CareTask) -> Boolean,
    onSkip: (CareTask) -> Unit,
    onDelete: suspend (String) -> Boolean,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun run(work: suspend () -> Boolean) {
        busy = true
        scope.launch {
            val ok = work()
            busy = false
            failed = !ok
            if (ok) onClose()
        }
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.fillMaxSize().background(K.bg).safeDrawingPadding()) {
            EditorContent(
                task = task, today = today, enabled = connected && !busy,
                message = when {
                    !connected -> "Not connected, so changes can't be saved right now."
                    failed -> "That didn't save. Please try again."
                    else -> null
                },
                onClose = onClose,
                onSave = { t -> run { onSave(t) } },
                onSkip = { t -> onSkip(t); onClose() },
                onDelete = { uid -> run { onDelete(uid) } },
            )
        }
    }
}

private val modes = listOf(
    "Just once",
    "Repeat after it's done",
    "Repeat by season (same time each time)",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorContent(
    task: CareTask?,
    today: LocalDate,
    enabled: Boolean,
    message: String?,
    onClose: () -> Unit,
    onSave: (CareTask) -> Unit,
    onSkip: (CareTask) -> Unit,
    onDelete: (String) -> Unit,
) {
    val r = task?.repeat
    var title by rememberSaveable { mutableStateOf(task?.title.orEmpty()) }
    var dueDay by rememberSaveable { mutableStateOf(task?.due?.toEpochDay()) }
    var mode by rememberSaveable { mutableIntStateOf(if (r == null) 0 else if (r.seasonal) 2 else 1) }
    var every by rememberSaveable { mutableStateOf((r?.every ?: 1).toString()) }
    var unit by rememberSaveable { mutableStateOf(r?.unit ?: RepeatUnit.MONTH) }
    var lead by rememberSaveable { mutableStateOf(task?.leadDays?.takeIf { it > 0 }?.toString().orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(task?.notes.orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val due = dueDay?.let(LocalDate::ofEpochDay)

    Page(if (task == null) "New" else "Edit", if (task == null) "Add a job" else "Job", action = {
        TextButton(onClick = onClose) { Text("Close", color = K.blue) }
    }) {
        if (message != null) Text(message, color = K.coralText, fontSize = 14.sp)
        OutlinedTextField(title, { title = it }, label = { Text("What needs doing?") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth())

        SectionLabel("Due")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { picking = true }) { Text(due?.let { niceDate(it, today) } ?: "Pick a date") }
            if (due != null && mode == 0) TextButton(onClick = { dueDay = null }) { Text("No date", color = K.blue) }
        }

        SectionLabel("Repeat")
        Column {
            modes.forEachIndexed { i, label ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .selectable(selected = mode == i, role = Role.RadioButton) {
                            if (i == 2 && mode != 2) { unit = RepeatUnit.YEAR; every = "1" }
                            mode = i
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == i, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(label, color = K.text, fontSize = 15.sp)
                }
            }
        }
        if (mode != 0) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NumberField("Every", every, 3) { every = it }
                RepeatUnit.entries.forEach { u ->
                    FilterChip(selected = unit == u, onClick = { unit = u }, label = { Text(u.word + "s") })
                }
            }
        }

        SectionLabel("Start early")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberField("Days", lead, 3) { lead = it }
            Text("days before it's due. Leave empty for small jobs.", color = K.muted, fontSize = 13.sp)
        }

        OutlinedTextField(notes, { notes = it }, label = { Text("Notes, such as sizes or part numbers") }, minLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth())
        task?.lastDone?.let { Text("Last done ${niceDate(it, today)}", color = K.muted, fontSize = 13.sp) }

        Button(
            enabled = enabled && title.isNotBlank() && (mode == 0 || (every.toIntOrNull() ?: 0) > 0),
            onClick = {
                onSave(CareTask(
                    uid = task?.uid,
                    title = title.trim(),
                    due = due ?: today.takeIf { mode != 0 },
                    repeat = if (mode == 0) null else Repeat(every.toInt(), unit, seasonal = mode == 2),
                    leadDays = (lead.toIntOrNull() ?: 0).coerceAtMost(365),
                    lastDone = task?.lastDone,
                    notes = notes.trim(),
                ))
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Save", fontSize = 15.sp) }

        if (task?.uid != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (task.repeat != null) TextButton(enabled = enabled, onClick = { onSkip(task) }) { Text("Skip this time") }
                TextButton(enabled = enabled, onClick = { if (confirmDelete) onDelete(task.uid) else confirmDelete = true }) {
                    Text(if (confirmDelete) "Tap again to delete" else "Delete", color = K.coralText)
                }
            }
        }
    }

    if (picking) {
        val state = rememberDatePickerState(initialSelectedDateMillis = (due ?: today).toEpochDay() * DAY_MS)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = { state.selectedDateMillis?.let { dueDay = it / DAY_MS }; picking = false }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun NumberField(label: String, value: String, digits: Int, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter(Char::isDigit).take(digits)) },
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(88.dp),
    )
}

private const val DAY_MS = 86_400_000L
