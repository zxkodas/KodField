package app.kod.field.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kod.field.jobs.JobStatus
import app.kod.field.resources.*
import app.kod.field.ui.KodTheme
import org.jetbrains.compose.resources.stringResource

/** A job's status as a word in its tint. The one status treatment in lists and details. */
@Composable
fun StatusChip(status: JobStatus, modifier: Modifier = Modifier) {
    val colors = KodTheme.status.of(status)
    // Live updates change statuses under the user's eyes: ease the colour instead of snapping.
    val container by animateColorAsState(colors.container, tween(200), label = "status")
    val content by animateColorAsState(colors.content, tween(200), label = "status-text")
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(
            stringResource(status.label),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * Where a job is in the normal flow: four segments, filled up to the current status, with the
 * step names underneath. A cancelled job has no place on the track, so it shows its chip instead.
 */
@Composable
fun StatusTrack(status: JobStatus, modifier: Modifier = Modifier) {
    if (status == JobStatus.Cancelled) {
        StatusChip(status, modifier)
        return
    }
    val steps = listOf(JobStatus.Scheduled, JobStatus.OnTheWay, JobStatus.InProgress, JobStatus.Done)
    val reached = steps.indexOf(status)
    val current = stringResource(status.label)
    Column(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = current },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            steps.forEachIndexed { index, _ ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .background(
                            if (index <= reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                            RoundedCornerShape(2.dp),
                        ),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            steps.forEachIndexed { index, step ->
                Text(
                    stringResource(step.label),
                    // Same style and alignment for all four, so the labels share one baseline; the
                    // current step only gets heavier and darker.
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (index == reached) FontWeight.Bold else null,
                    color = if (index == reached) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * The line in today's list between the jobs that have started and the ones that haven't, labelled
 * "Now 11:12". Place it with Schedule.nowIndex and refresh [time] every minute.
 */
@Composable
fun NowDivider(time: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(Res.string.now_line, time), style = MaterialTheme.typography.labelMedium, color = color)
        Box(Modifier.weight(1f).height(2.dp).background(color, RoundedCornerShape(1.dp)))
    }
}
