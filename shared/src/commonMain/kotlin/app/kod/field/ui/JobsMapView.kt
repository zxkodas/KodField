package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.style.TextOverflow
import app.kod.field.map.MapPin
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
fun JobsMapView(state: JobsState, isOwner: Boolean, contentPadding: PaddingValues,
    onOpenJob: (Job) -> Unit,
    onSheetChange: (Boolean) -> Unit = {},
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = Clock.System.todayIn(zone)
    val (pins, unplaced) = remember(state.jobs, state.clients, state.members) { MapPins.forDay(state, today, zone) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var showUnplaced by rememberSaveable { mutableStateOf(false) }
    val selected = pins.firstOrNull { it.jobId == selectedId }
    val uriHandler = LocalUriHandler.current
    val sheetOpen = selected != null
    LaunchedEffect(sheetOpen) { onSheetChange(sheetOpen) }
    DisposableEffect(Unit) { onDispose { onSheetChange(false) } }

    Column(Modifier.fillMaxSize().padding(contentPadding)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            JobsMap(pins, selectedId, { selectedId = it }, Modifier.fillMaxSize())
            if (pins.isEmpty()) {
                KodCard(Modifier.align(Alignment.TopCenter).padding(16.dp)) {
                    Text(stringResource(Res.string.map_no_jobs), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val shown = remember { mutableStateOf<MapPin?>(null) }
            if (selected != null) shown.value = selected
            SheetHost(
                visible = selected != null,
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                shown.value?.let { pin ->
                    var dragged by remember { mutableStateOf(0f) }
                    Surface(
                        color = KodTheme.card,
                        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize),
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { dragged += it },
                                onDragStarted = { dragged = 0f },
                                onDragStopped = { velocity -> if (dragged > 80f || velocity > 600f) selectedId = null },
                            ),
                    ) {
                        Column(
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(bottom = 8.dp)
                                    .size(width = 32.dp, height = 4.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(pin.window, style = KodTheme.type.time, modifier = Modifier.weight(1f))
                                StatusChip(pin.status)
                            }
                            Text(pin.title, style = MaterialTheme.typography.titleMedium)
                            val line = if (isOwner) {
                                pin.clientName + " · " + (pin.workerName ?: stringResource(Res.string.job_unassigned))
                            } else {
                                pin.clientName
                            }
                            Text(
                                line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                SecondaryButton(
                                    stringResource(Res.string.map_navigate),
                                    icon = KodIcons.Directions,
                                    modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                                    onClick = {
                                        try {
                                            uriHandler.openUri(ContactLinks.navigate(pin.position.latitude, pin.position.longitude))
                                        } catch (_: Exception) {
                                        }
                                    },
                                )
                                PrimaryButton(
                                    stringResource(Res.string.map_open_job),
                                    busy = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = { state.job(pin.jobId)?.let(onOpenJob) },
                                )
                            }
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

/** Slides [content] up from the bottom edge and back down. A plain function, so it isn't inside a Column's scope. */
@Composable
private fun SheetHost(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
    ) { content() }
}
