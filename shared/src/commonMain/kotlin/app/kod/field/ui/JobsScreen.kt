package app.kod.field.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalUriHandler
import app.kod.field.jobs.ContactLinks
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kod.field.data.Role
import app.kod.field.get
import app.kod.field.resources.*
import app.kod.field.ui.components.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.Checklist
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobRules
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Schedule
import app.kod.field.map.mapsAvailable
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.datetime.toLocalDateTime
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
    onNewJob: () -> Unit,
    onMapSheetChange: (Boolean) -> Unit = {},
) {
    if (!mapsAvailable) {
        JobsList(state, role, userId, contentPadding, onOpenJob, onSetStatus, onRetry, onNewJob)
        return
    }
    var showMap by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(top = contentPadding.calculateTopPadding())) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            SegmentedButton(
                selected = !showMap,
                onClick = { showMap = false },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { KodIcon(KodIcons.List, contentDescription = null, modifier = Modifier.padding(0.dp)) },
            ) { Text(stringResource(Res.string.jobs_list)) }
            SegmentedButton(
                selected = showMap,
                onClick = { showMap = true },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { KodIcon(KodIcons.Map, contentDescription = null) },
            ) { Text(stringResource(Res.string.jobs_map)) }
        }
        val below = PaddingValues(bottom = contentPadding.calculateBottomPadding())
        if (showMap) {
            JobsMapView(state, isOwner = role == Role.Owner, contentPadding = below, onOpenJob = onOpenJob, onSheetChange = onMapSheetChange)
        } else {
            JobsList(state, role, userId, below, onOpenJob, onSetStatus, onRetry, onNewJob)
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
    onNewJob: () -> Unit,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = Clock.System.todayIn(zone)
    // Refreshed every minute so the now line moves.
    var now by remember { mutableStateOf(Clock.System.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = Clock.System.now()
        }
    }
    var filterKey by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = filterKey?.let { JobStatus.fromKey(it) }
    val isOwner = role == Role.Owner
    val shown = if (filter == null) state.jobs else state.jobs.filter { it.status == filter }
    val sections = Schedule.sections(shown, today, zone)

    LazyColumn(
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 4.dp,
            bottom = contentPadding.calculateBottomPadding() + 96.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.loadError?.let { error ->
            item(key = "error") { ErrorState(error.message.get(), onRetry) }
        }

        if (isOwner && state.jobs.isNotEmpty()) {
            item(key = "filters") {
                val counts = Schedule.countsByStatus(state.jobs)
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = filter == null,
                            onClick = { filterKey = null },
                            shape = MaterialTheme.shapes.small,
                            label = { Text(stringResource(Res.string.jobs_filter_all, state.jobs.size)) },
                        )
                    }
                    items(JobStatus.entries) { status ->
                        FilterChip(
                            selected = filter == status,
                            onClick = { filterKey = if (filter == status) null else status.key },
                            shape = MaterialTheme.shapes.small,
                            label = { Text(stringResource(Res.string.jobs_filter_status, stringResource(status.label), counts.getValue(status))) },
                        )
                    }
                }
            }
        }

        if (state.loading && state.jobs.isEmpty()) {
            item(key = "loading") { LoadingState() }
        }

        if (!state.loading && state.loadError == null && sections.isEmpty()) {
            item(key = "empty") {
                val canCreate = isOwner && filter == null && state.clients.isNotEmpty()
                EmptyState(
                    title = when {
                        filter != null -> stringResource(filter.emptyLabel)
                        isOwner && state.clients.isEmpty() -> stringResource(Res.string.jobs_empty_no_clients)
                        isOwner -> stringResource(Res.string.jobs_empty_owner)
                        else -> stringResource(Res.string.jobs_empty_worker)
                    },
                    actionLabel = if (canCreate) stringResource(Res.string.fab_new_job) else null,
                    onAction = if (canCreate) onNewJob else null,
                )
            }
        }

        // The worker's list moves one job forward at a time: only the current job gets buttons.
        val current = if (isOwner) null else Schedule.currentJob(state.jobs, today, zone)
        sections.forEach { section ->
            item(key = "day-${section.date}") {
                SectionHeader(Schedule.dayHeader(section.date, today).get())
            }
            // Before the first job the line sits at the top: the day hasn't started yet.
            val nowAt = if (section.date == today && filter == null) Schedule.nowIndex(section.jobs, now) else -1
            section.jobs.forEachIndexed { index, job ->
                if (index == nowAt) {
                    item(key = "now-${section.date}") { NowDivider(Schedule.time(now.toLocalDateTime(zone).time)) }
                }
                item(key = job.id) {
                    JobRow(
                        job = job,
                        state = state,
                        zone = zone,
                        isOwner = isOwner,
                        isCurrent = job.id == current?.id,
                        nextStep = job.status.next?.takeIf { JobRules.canChangeStatus(role, userId, job, it) },
                        onClick = { onOpenJob(job) },
                        onSetStatus = { onSetStatus(job, it) },
                    )
                }
            }
            if (nowAt == section.jobs.size && nowAt > 0) {
                item(key = "now-${section.date}") { NowDivider(Schedule.time(now.toLocalDateTime(zone).time)) }
            }
        }
    }
}

@Composable
private fun JobRow(
    job: Job,
    state: JobsState,
    zone: TimeZone,
    isOwner: Boolean,
    isCurrent: Boolean,
    nextStep: JobStatus?,
    onClick: () -> Unit,
    onSetStatus: (JobStatus) -> Unit,
) {
    val client = state.client(job.clientId)
    // Owners scan for who is where: client and technician. Workers need the place.
    val subtitle = if (isOwner) {
        listOfNotNull(client?.name, state.member(job.assignedTo)?.displayName ?: stringResource(Res.string.job_unassigned))
    } else {
        listOfNotNull(client?.name, client?.address)
    }.joinToString(" · ")
    val needsCheck = nextStep == JobStatus.Done && !Checklist.isComplete(state.checklistOf(job.id))
    val uriHandler = LocalUriHandler.current
    val position = client?.position
    val directions = if (position != null) ContactLinks.navigate(position.latitude, position.longitude) else ContactLinks.map(client?.address)
    JobCard(
        time = Schedule.timeWindow(job.start, job.end, zone),
        title = job.title,
        status = job.status,
        subtitle = subtitle,
        onClick = onClick,
        current = isCurrent,
        progress = Checklist.progress(state.checklistOf(job.id))?.let { stringResource(Res.string.job_card_checklist, it) },
        note = if (job.id in state.waitingJobs) stringResource(Res.string.job_card_waiting) else null,
        footer = if (isCurrent && nextStep != null) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    directions?.let {
                        SecondaryButton(stringResource(Res.string.job_card_directions), Modifier.weight(1f).heightIn(min = 52.dp)) {
                            try {
                                uriHandler.openUri(it)
                            } catch (_: Exception) {
                                // No app can open the link; staying on the list is all we can do.
                            }
                        }
                    }
                    // Finishing with unticked steps goes through the detail page, which asks first.
                    PrimaryButton(
                        text = stringResource(nextStep.actionLabel),
                        busy = false,
                        // Wider than directions: it's the main action and its label is longer
                        // ("Terminar el trabajo").
                        modifier = Modifier.weight(1.5f),
                        onClick = { if (needsCheck) onClick() else onSetStatus(nextStep) },
                    )
                }
            }
        } else null,
    )
}
