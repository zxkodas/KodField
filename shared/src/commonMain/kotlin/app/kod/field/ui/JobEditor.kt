package app.kod.field.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kod.field.data.Member
import app.kod.field.data.Role
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobDraft
import app.kod.field.jobs.JobRules
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Schedule
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock

private enum class PickerOpen { Date, Start, End }

/** Owner only: create a job, or edit one and move its status. [job] is null for a new job. */
@Composable
fun JobEditor(
    state: JobsState,
    job: Job?,
    editor: EditorState,
    userId: String,
    onSave: (JobDraft) -> Unit,
    onSetStatus: (Job, JobStatus) -> Unit,
    onAddClient: () -> Unit,
    onBack: () -> Unit,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val defaults = remember(job?.id) { job?.let { windowOf(it, zone) } ?: defaultWindow(zone) }

    var clientId by rememberSaveable(job?.id) { mutableStateOf(job?.clientId) }
    var assignedTo by rememberSaveable(job?.id) { mutableStateOf(job?.assignedTo) }
    var title by rememberSaveable(job?.id) { mutableStateOf(job?.title.orEmpty()) }
    var notes by rememberSaveable(job?.id) { mutableStateOf(job?.description.orEmpty()) }
    var dateText by rememberSaveable(job?.id) { mutableStateOf(defaults.date.toString()) }
    var startText by rememberSaveable(job?.id) { mutableStateOf(defaults.start.toString()) }
    var endText by rememberSaveable(job?.id) { mutableStateOf(defaults.end.toString()) }
    var picker by remember { mutableStateOf<PickerOpen?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    val date = LocalDate.parse(dateText)
    val start = LocalTime.parse(startText)
    val end = LocalTime.parse(endText)

    fun submit() {
        if (editor.busy) return
        onSave(
            JobDraft(
                clientId = clientId,
                assignedTo = assignedTo,
                title = title,
                description = notes,
                start = Schedule.at(date, start, zone),
                end = Schedule.at(date, end, zone),
            ),
        )
    }

    EditorPage(title = if (job == null) "New job" else "Edit job", onBack = onBack) {
        if (state.clients.isEmpty()) {
            Text("Add a client first: jobs are always for a client.", style = MaterialTheme.typography.bodyLarge)
            PrimaryButton("Add a client", busy = false, onClick = onAddClient)
            return@EditorPage
        }

        MenuField(
            label = "Client",
            value = clientId?.let { state.client(it)?.name }.orEmpty(),
            options = state.clients,
            optionLabel = { it.name },
            onSelect = { clientId = it.id },
        )
        TextButton(onClick = onAddClient) { Text("Add a new client") }
        Field(title, { title = it }, "What needs doing", supportingText = "For example: Install split AC in the bedroom")

        DialogField("Day", Schedule.dayLabel(date, Clock.System.todayIn(zone)) + " · " + date, Modifier.fillMaxWidth()) {
            picker = PickerOpen.Date
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DialogField("From", Schedule.time(start), Modifier.weight(1f)) { picker = PickerOpen.Start }
            DialogField("To", Schedule.time(end), Modifier.weight(1f)) { picker = PickerOpen.End }
        }

        val unassigned = Member(userId = "", displayName = "Unassigned", role = Role.Worker)
        MenuField(
            label = "Assigned to",
            value = state.member(assignedTo)?.displayName ?: unassigned.displayName,
            options = listOf(unassigned) + state.members,
            optionLabel = { if (it.role == Role.Owner) "${it.displayName} (owner)" else it.displayName },
            onSelect = { assignedTo = it.userId.ifEmpty { null } },
        )
        Field(notes, { notes = it }, "Notes for the worker", singleLine = false)

        editor.error?.let {
            Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton(if (job == null) "Create job" else "Save changes", editor.busy, ::submit)

        if (job != null) {
            // The list's copy has the live status; the job passed in may be older.
            val current = state.job(job.id) ?: job
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Status", style = MaterialTheme.typography.titleSmall)
                StatusBadge(current.status)
            }
            current.status.next?.takeIf { JobRules.canChangeStatus(Role.Owner, userId, current, it) }?.let { next ->
                OutlinedButton(onClick = { onSetStatus(current, next) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Mark as ${next.label.lowercase()}")
                }
            }
            if (current.status.canMoveTo(JobStatus.Cancelled)) {
                TextButton(onClick = { confirmCancel = true }) {
                    Text("Cancel this job", color = MaterialTheme.colorScheme.error)
                }
            }
            if (confirmCancel) {
                AlertDialog(
                    onDismissRequest = { confirmCancel = false },
                    title = { Text("Cancel this job?") },
                    text = { Text("The worker will see it as cancelled. This can't be undone.") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmCancel = false
                            onSetStatus(current, JobStatus.Cancelled)
                        }) { Text("Cancel job", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text("Keep it") } },
                )
            }
        }
    }

    when (picker) {
        PickerOpen.Date -> DatePickerSheet(date, { dateText = it.toString() }, { picker = null })
        PickerOpen.Start -> TimePickerSheet("Starts at", start, { new ->
            // Keep the same length when the start moves.
            val length = end.toSecondOfDay() - start.toSecondOfDay()
            startText = new.toString()
            val newEnd = new.toSecondOfDay() + length.coerceAtLeast(30 * 60)
            if (newEnd < 24 * 3600) endText = LocalTime.fromSecondOfDay(newEnd).toString()
        }, { picker = null })
        PickerOpen.End -> TimePickerSheet("Ends at", end, { endText = it.toString() }, { picker = null })
        null -> Unit
    }
}

private data class Window(val date: LocalDate, val start: LocalTime, val end: LocalTime)

private fun windowOf(job: Job, zone: TimeZone): Window {
    val start = job.start.toLocalDateTime(zone)
    return Window(start.date, start.time, job.end.toLocalDateTime(zone).time)
}

/** A new job defaults to the next full hour, two hours long (tomorrow at 9:00 if that's too late). */
private fun defaultWindow(zone: TimeZone): Window {
    val now = Clock.System.now().toLocalDateTime(zone)
    val hour = now.hour + 1
    return if (hour <= 21) {
        Window(now.date, LocalTime(hour, 0), LocalTime(hour + 2, 0))
    } else {
        Window(now.date.plus(1, DateTimeUnit.DAY), LocalTime(9, 0), LocalTime(11, 0))
    }
}

