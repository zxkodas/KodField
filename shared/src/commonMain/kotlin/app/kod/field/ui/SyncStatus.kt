package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.kod.field.get
import app.kod.field.jobs.RefusedGroup
import app.kod.field.jobs.SyncStatus
import app.kod.field.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The top bar's status: refused changes first (tap to see them), then changes on their way or
 * waiting for a connection, otherwise whether live updates are on.
 */
@Composable
fun SyncIndicator(live: Boolean, sync: SyncStatus, onOpenRefused: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    when {
        sync.refused.isNotEmpty() -> {
            val count = sync.refused.sumOf { it.items.size }
            Surface(
                color = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.clickable(onClick = onOpenRefused),
            ) {
                Text(
                    pluralStringResource(Res.plurals.sync_not_saved, count, count),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        sync.waiting > 0 && live -> Status(dot = null, text = stringResource(Res.string.sync_saving, sync.waiting), busy = true)
        sync.waiting > 0 -> Status(dot = colors.outline, text = stringResource(Res.string.sync_offline_waiting, sync.waiting), busy = false)
        else -> Status(dot = if (live) KodTheme.live else colors.outline, text = stringResource(if (live) Res.string.sync_live else Res.string.sync_offline), busy = false)
    }
}

/** A strip under the header while changes are refused or waiting without a connection. */
@Composable
fun SyncBanner(live: Boolean, sync: SyncStatus, onOpenRefused: () -> Unit) {
    when {
        sync.refused.isNotEmpty() -> {
            val count = sync.refused.sumOf { it.items.size }
            Banner(
                text = pluralStringResource(Res.plurals.sync_not_saved, count, count),
                icon = KodIcons.Error,
                tone = BannerTone.Error,
                actionLabel = stringResource(Res.string.refused_review),
                onAction = onOpenRefused,
            )
        }
        sync.waiting > 0 && !live -> Banner(stringResource(Res.string.sync_offline_waiting, sync.waiting), KodIcons.Offline)
    }
}

@Composable
private fun Status(dot: Color?, text: String, busy: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp)
        } else if (dot != null) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** Changes the server refused, by job, each with the likely reason and a button to forget them. */
@Composable
fun RefusedDialog(groups: List<RefusedGroup>, onDiscard: (String) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(Res.string.refused_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            ) {
                Text(
                    stringResource(Res.string.refused_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                groups.forEachIndexed { index, group ->
                    if (index > 0) HorizontalDivider()
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(group.jobTitle, style = MaterialTheme.typography.titleSmall)
                        Text(group.reason.get(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                        Text(
                            stringResource(Res.string.refused_not_saved, group.items.map { it.get() }.joinToString(", ")),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { onDiscard(group.jobId) }, modifier = Modifier.align(Alignment.End)) {
                            Text(stringResource(Res.string.action_discard))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(Res.string.action_close)) } },
    )
}

/** Asks before signing out would throw away changes the server doesn't have yet. */
@Composable
fun SignOutWarning(waiting: Int, onSignOut: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(Res.string.signout_title)) },
        text = { Text(pluralStringResource(Res.plurals.signout_body, waiting, waiting)) },
        confirmButton = {
            TextButton(onClick = onSignOut) { Text(stringResource(Res.string.signout_anyway), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(Res.string.signout_stay)) } },
    )
}
