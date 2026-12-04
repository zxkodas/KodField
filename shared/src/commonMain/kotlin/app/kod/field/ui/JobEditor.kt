package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kod.field.data.Member
import app.kod.field.data.Role
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobDraft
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

/** Owner only: create a job, or edit one. [job] is null for a new job. */
@Composable
fun JobEditor(
    state: JobsState,
    job: Job?,
    editor: EditorState,
    onSave: (JobDraft) -> Unit,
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

    val today = Clock.System.todayIn(zone)
    EditorPage(
        title = stringResource(if (job == null) Res.string.fab_new_job else Res.string.detail_edit),
        onBack = onBack,
        bottomBar = if (state.clients.isEmpty()) null else ({
            PrimaryButton(stringResource(if (job == null) Res.string.job_editor_create else Res.string.action_save_changes), editor.busy, onClick = ::submit)
        }),
    ) {
        if (state.clients.isEmpty()) {
            EmptyState(
                title = stringResource(Res.string.job_editor_add_client_first),
                actionLabel = stringResource(Res.string.job_editor_add_client),
                onAction = onAddClient,
            )
            return@EditorPage
        }

        val header = Modifier.padding(top = 8.dp, bottom = 8.dp)
        // One child, so the gaps between sections are the ones set here and not the page's.
        Column {
            FormSection(stringResource(Res.string.job_section_job), header)
            KodCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MenuField(
                        label = stringResource(Res.string.job_editor_client),
                        value = clientId?.let { state.client(it)?.name }.orEmpty(),
                        options = state.clients,
                        optionLabel = { it.name },
                        onSelect = { clientId = it.id },
                    )
                    QuietButton(stringResource(Res.string.job_editor_add_new_client), icon = KodIcons.Add, onClick = onAddClient)
                    Field(
                        title,
                        { title = it },
                        stringResource(Res.string.job_editor_title),
                        supportingText = stringResource(Res.string.job_editor_title_hint),
                    )
                    if (job == null) {
                        Text(
                            stringResource(Res.string.job_editor_checklist_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            FormSection(stringResource(Res.string.job_section_when), header)
            KodCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogField(stringResource(Res.string.job_editor_day), Schedule.dayHeader(date, today).get(), Modifier.fillMaxWidth()) {
                        picker = PickerOpen.Date
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogField(stringResource(Res.string.job_editor_from), Schedule.time(start), Modifier.weight(1f)) { picker = PickerOpen.Start }
                        DialogField(stringResource(Res.string.job_editor_to), Schedule.time(end), Modifier.weight(1f)) { picker = PickerOpen.End }
                    }
                }
            }

            FormSection(stringResource(Res.string.job_section_who), header)
            KodCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val unassigned = Member(userId = "", displayName = stringResource(Res.string.job_unassigned), role = Role.Worker)
                    MenuField(
                        label = stringResource(Res.string.job_editor_assigned_to),
                        value = state.member(assignedTo)?.displayName ?: unassigned.displayName,
                        options = listOf(unassigned) + state.members,
                        optionLabel = { if (it.role == Role.Owner) stringResource(Res.string.job_editor_owner_option, it.displayName) else it.displayName },
                        onSelect = { assignedTo = it.userId.ifEmpty { null } },
                    )
                    Field(notes, { notes = it }, stringResource(Res.string.job_editor_notes), singleLine = false)
                }
            }

            editor.error?.let {
                Text(
                    it.message.get(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }

    val startsAt = stringResource(Res.string.job_editor_starts_at)
    val endsAt = stringResource(Res.string.job_editor_ends_at)
    when (picker) {
        PickerOpen.Date -> DatePickerSheet(date, { dateText = it.toString() }, { picker = null })
        PickerOpen.Start -> TimePickerSheet(startsAt, start, { new ->
            // Keep the same length when the start moves.
            val length = end.toSecondOfDay() - start.toSecondOfDay()
            startText = new.toString()
            val newEnd = new.toSecondOfDay() + length.coerceAtLeast(30 * 60)
            if (newEnd < 24 * 3600) endText = LocalTime.fromSecondOfDay(newEnd).toString()
        }, { picker = null })
        PickerOpen.End -> TimePickerSheet(endsAt, end, { endText = it.toString() }, { picker = null })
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

