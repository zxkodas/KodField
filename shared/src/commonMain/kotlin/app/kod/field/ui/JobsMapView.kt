package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.ContactLinks
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Schedule
import app.kod.field.map.JobsMap
import app.kod.field.map.MapPins
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** Today's jobs on a map. Jobs whose client has no pin are listed under it. */
@Composable
fun JobsMapView(state: JobsState, isOwner: Boolean, contentPadding: PaddingValues, onOpenJob: (Job) -> Unit) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = Clock.System.todayIn(zone)
    val (pins, unplaced) = remember(state.jobs, state.clients, state.members) { MapPins.forDay(state, today, zone) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showUnplaced by rememberSaveable { mutableStateOf(false) }
    val selected = pins.firstOrNull { it.jobId == selectedId }
    val uriHandler = LocalUriHandler.current

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            JobsMap(pins, selectedId, { selectedId = it }, Modifier.fillMaxSize())
            if (pins.isEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                ) {
                    Text(stringResource(Res.string.map_no_jobs), modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (selected != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(selected.title, style = MaterialTheme.typography.titleMedium)
                        Text(selected.window, style = MaterialTheme.typography.bodyMedium)
                        Text(selected.clientName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (isOwner) {
                            Text(
                                selected.workerName ?: stringResource(Res.string.job_unassigned),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedButton(onClick = { state.job(selected.jobId)?.let(onOpenJob) }) { Text(stringResource(Res.string.map_open_job)) }
                            OutlinedButton(onClick = {
                                try {
                                    uriHandler.openUri(ContactLinks.navigate(selected.position.latitude, selected.position.longitude))
                                } catch (_: Exception) {
                                }
                            }) { Text(stringResource(Res.string.map_navigate)) }
                        }
                    }
                }
            }
        }
        if (unplaced.isNotEmpty()) {
            TextButton(onClick = { showUnplaced = !showUnplaced }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(Res.string.map_not_placed, unplaced.size))
            }
            if (showUnplaced) {
                Column(Modifier.fillMaxWidth()) {
                    unplaced.forEach { job ->
                        Column(Modifier.fillMaxWidth().clickable { onOpenJob(job) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(job.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                (state.client(job.clientId)?.name ?: "") + " · " + Schedule.timeWindow(job.start, job.end, zone),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }
        }
    }
}
