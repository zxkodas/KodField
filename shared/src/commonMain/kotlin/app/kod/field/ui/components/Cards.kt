package app.kod.field.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import app.kod.field.jobs.JobStatus
import app.kod.field.ui.KodTheme

/**
 * The card container: white with a level-1 shadow on the light theme, a lighter tone without shadow
 * on the dark one. 12dp corners, capped at 640dp wide and centred on tablets.
 */
@Composable
fun KodCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: Boolean = true,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val inner: @Composable () -> Unit = {
        Column(if (contentPadding) Modifier.padding(horizontal = 16.dp, vertical = 14.dp) else Modifier, content = content)
    }
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val cardModifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
        val elevation = if (KodTheme.cardShadow) 1.dp else 0.dp
        if (onClick != null) {
            Surface(
                onClick = onClick,
                color = KodTheme.card,
                shape = MaterialTheme.shapes.medium,
                shadowElevation = elevation,
                border = border,
                modifier = cardModifier,
                content = inner,
            )
        } else {
            Surface(
                color = KodTheme.card,
                shape = MaterialTheme.shapes.medium,
                shadowElevation = elevation,
                border = border,
                modifier = cardModifier,
                content = inner,
            )
        }
    }
}

/**
 * A job in a list. Row 1: time window and status. Row 2: title. Row 3: [subtitle] ("Client ·
 * Technician"), with [progress] ("2/4") after it. [note] is an extra small line, such as "Waiting
 * to sync". Done and cancelled jobs are dimmed so the open work stands out. [current] marks the
 * worker's job of the moment: primary outline, large time, and the only card with a [footer].
 */
@Composable
fun JobCard(
    time: String,
    title: String,
    status: JobStatus,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progress: String? = null,
    note: String? = null,
    current: Boolean = false,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    KodCard(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 5.dp),
        onClick = onClick,
        border = if (current) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        val dim = if (status.isFinal) Modifier.alpha(0.65f) else Modifier
        Column(dim, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(time, style = if (current) KodTheme.type.timeLarge else KodTheme.type.time, modifier = Modifier.weight(1f))
                StatusChip(status)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(subtitle?.takeIf { it.isNotBlank() }, progress).joinToString(" · ")
            if (line.isNotEmpty()) {
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (footer != null) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = footer)
        }
    }
}

/** Label and value pairs in one card (Time, Technician, Note), separated by hairlines. */
@Composable
fun InfoRows(rows: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    KodCard(modifier = modifier, contentPadding = false) {
        rows.forEachIndexed { index, (label, value) ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * A row in a plain list (clients, team members): title, optional subtitle, optional leading and
 * trailing content. Tappable when [onClick] is set. At least 56dp tall.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val body: @Composable () -> Unit = {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            trailing?.invoke()
        }
    }
    if (onClick != null) {
        Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) { body() }
    } else {
        Box(modifier.fillMaxWidth()) { body() }
    }
}

/** A checklist step: checkbox and text in one 48dp touch row. Ticked steps recede. */
@Composable
fun ChecklistRow(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        trailing?.invoke()
    }
}

/** A section label ("Today, Thursday 4 December", "Checklist") with an optional count at the end. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
