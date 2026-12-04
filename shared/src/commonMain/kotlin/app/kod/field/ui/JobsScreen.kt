package app.kod.field.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kod.field.data.Role
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.Checklist
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobRules
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Schedule
import app.kod.field.map.mapsAvailable
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * The owner's dashboard (every job, filterable by status) or the worker's list (their
 * jobs, with a button for the next step). Both are grouped by day, update live, and open a job's
 * detail when tapped.
 */
@Composable
fun JobsScreen(
    state: JobsState,
    role: Role,
    userId: String,
    contentPadding: PaddingValues,
    onOpenJob: (Job) -> Unit,
    onSetStatus: (Job, JobStatus) -> Unit,
    onRetry: () -> Unit,
) {
    if (!mapsAvailable) {
        JobsList(state, role, userId, contentPadding, onOpenJob, onSetStatus, onRetry)
        return
    }
    var showMap by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedButton(selected = !showMap, onClick = { showMap = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(Res.string.jobs_list)) }
            SegmentedButton(selected = showMap, onClick = { showMap = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(Res.string.jobs_map)) }
        }
        val below = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        if (showMap) {
            JobsMapView(state, isOwner = role == Role.Owner, contentPadding = below, onOpenJob = onOpenJob)
        } else {
            JobsList(state, role, userId, below, onOpenJob, onSetStatus, onRetry)
        }
    }
}

@Composable
private fun JobsList(
    state: JobsState,
    role: Role,
    userId: String,
    contentPadding: PaddingValues,
    onOpenJob: (Job) -> Unit,
    onSetStatus: (Job, JobStatus) -> Unit,
    onRetry: () -> Unit,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = Clock.System.todayIn(zone)
    var filterKey by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = filterKey?.let { JobStatus.fromKey(it) }
    val isOwner = role == Role.Owner
    val shown = if (filter == null) state.jobs else state.jobs.filter { it.status == filter }
    val sections = Schedule.sections(shown, today, zone)

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.loadError?.let { error ->
            item(key = "error") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        error.message.get(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
                }
            }
        }

        if (isOwner && state.jobs.isNotEmpty()) {
            item(key = "filters") {
                val counts = Schedule.countsByStatus(state.jobs)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = filter == null,
                            onClick = { filterKey = null },
                            label = { Text(stringResource(Res.string.jobs_filter_all, state.jobs.size)) },
                        )
                    }
                    items(JobStatus.entries) { status ->
                        FilterChip(
                            selected = filter == status,
                            onClick = { filterKey = if (filter == status) null else status.key },
                            label = { Text(stringResource(Res.string.jobs_filter_status, stringResource(status.label), counts.getValue(status))) },
                        )
                    }
                }
            }
        }

        if (state.loading && state.jobs.isEmpty()) {
            item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        if (!state.loading && state.loadError == null && sections.isEmpty()) {
            item(key = "empty") {
                EmptyMessage(
                    when {
                        filter != null -> stringResource(filter.emptyLabel)
                        isOwner && state.clients.isEmpty() -> stringResource(Res.string.jobs_empty_no_clients)
                        isOwner -> stringResource(Res.string.jobs_empty_owner)
                        else -> stringResource(Res.string.jobs_empty_worker)
                    },
                )
            }
        }

        sections.forEach { section ->
            item(key = "day-${section.date}") {
                Text(
                    Schedule.dayLabel(section.date, today).get(),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            items(section.jobs, key = { it.id }) { job ->
                JobCard(
                    job = job,
                    state = state,
                    zone = zone,
                    isOwner = isOwner,
                    nextStep = job.status.next?.takeIf { JobRules.canChangeStatus(role, userId, job, it) },
                    onClick = { onOpenJob(job) },
                    onSetStatus = { onSetStatus(job, it) },
                )
            }
        }
    }
}

@Composable
private fun JobCard(
    job: Job,
    state: JobsState,
    zone: TimeZone,
    isOwner: Boolean,
    nextStep: JobStatus?,
    onClick: () -> Unit,
    onSetStatus: (JobStatus) -> Unit,
) {
    val client = state.client(job.clientId)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), contentAlignment = Alignment.TopCenter) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clickable(onClick = onClick),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        Schedule.timeWindow(job.start, job.end, zone),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Checklist.progress(state.checklistOf(job.id))?.let {
                        Text(
                            stringResource(Res.string.job_card_checklist, it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    StatusBadge(job.status)
                }
                Text(job.title, style = MaterialTheme.typography.titleMedium)
                if (job.id in state.waitingJobs) {
                    Text(
                        stringResource(Res.string.job_card_waiting),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
                val place = listOfNotNull(client?.name, client?.address).joinToString(" · ")
                if (place.isNotEmpty()) {
                    Text(
                        place,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isOwner) {
                    val worker = state.member(job.assignedTo)
                    Text(
                        worker?.displayName ?: stringResource(Res.string.job_unassigned),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (worker == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                } else {
                    client?.phone?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    job.description?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (nextStep != null && !isOwner) {
                    // Finishing with unticked steps goes through the detail page, which asks first.
                    val needsCheck = nextStep == JobStatus.Done && !Checklist.isComplete(state.checklistOf(job.id))
                    Button(
                        onClick = { if (needsCheck) onClick() else onSetStatus(nextStep) },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Text(stringResource(nextStep.actionLabel))
                    }
                }
            }
        }
    }
}

@Composable
fun StatusBadge(status: JobStatus) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (status) {
        JobStatus.Scheduled -> colors.surfaceContainerHighest to colors.onSurfaceVariant
        JobStatus.OnTheWay -> colors.tertiaryContainer to colors.onTertiaryContainer
        JobStatus.InProgress -> colors.primaryContainer to colors.onPrimaryContainer
        JobStatus.Done -> colors.secondaryContainer to colors.onSecondaryContainer
        JobStatus.Cancelled -> colors.errorContainer to colors.onErrorContainer
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(8.dp)) {
        Text(
            stringResource(status.label),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun EmptyMessage(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
    )
}
