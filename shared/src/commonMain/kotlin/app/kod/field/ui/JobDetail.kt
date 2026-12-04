package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.kod.field.jobs.Checklist
import app.kod.field.jobs.ChecklistItem
import app.kod.field.jobs.ContactLinks
import app.kod.field.jobs.DocumentState
import app.kod.field.jobs.Job
import app.kod.field.jobs.Money
import app.kod.field.jobs.QuotesState
import app.kod.field.jobs.JobRules
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Photo
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.Schedule
import app.kod.field.data.Role
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/**
 * One job: when and where, calling the client, the checklist, photos, the client's signature and
 * the status. Workers tick items, add photos, get the signature and move the status; owners also
 * edit the job, manage the checklist, delete photos and cancel.
 */
@Composable
fun JobDetail(
    state: JobsState,
    job: Job,
    role: Role,
    userId: String,
    onEdit: () -> Unit,
    onSetStatus: (Job, JobStatus) -> Unit,
    onSetItemDone: (Job, ChecklistItem, Boolean) -> Unit,
    onAddItem: (jobId: String, text: String) -> Boolean,
    onDeleteItem: (ChecklistItem) -> Unit,
    onAddPhoto: (Job, PhotoKind, suspend () -> ByteArray) -> Unit,
    onDeletePhoto: (Photo) -> Unit,
    onSign: () -> Unit,
    quotes: QuotesState,
    documents: DocumentState,
    onLoadQuotes: (jobId: String) -> Unit,
    /** A quote's id, or null for a new one. */
    onOpenQuote: (String?) -> Unit,
    onShareReport: (Job) -> Unit,
    onOpenReport: (Job) -> Unit,
    onShareTracking: (Job) -> Unit,
    onNewTrackingLink: (Job) -> Unit,
    onBack: () -> Unit,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val isOwner = role == Role.Owner
    val client = state.client(job.clientId)
    val items = state.checklistOf(job.id)
    val uriHandler = LocalUriHandler.current
    var confirmCancel by remember { mutableStateOf(false) }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmNewLink by remember { mutableStateOf(false) }

    fun open(uri: String) {
        try {
            uriHandler.openUri(uri)
        } catch (_: Exception) {
            // No app can open the link (rare); staying on the screen is all we can do.
        }
    }

    EditorPage(title = job.title, onBack = onBack) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusChip(job.status)
            val day = Schedule.dayLabel(job.start.toLocalDateTime(zone).date, Clock.System.todayIn(zone)).get()
            Text(
                "$day · ${Schedule.timeWindow(job.start, job.end, zone)}",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isOwner) {
            Text(
                state.member(job.assignedTo)?.displayName.let {
                    if (it == null) stringResource(Res.string.detail_assigned_nobody) else stringResource(Res.string.detail_assigned_to, it)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        // Client and how to reach them
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(client?.name ?: stringResource(Res.string.detail_client), style = MaterialTheme.typography.titleMedium)
                client?.address?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                client?.phone?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val call = ContactLinks.phone(client?.phone)
                val position = client?.position
                val map = if (position != null) ContactLinks.navigate(position.latitude, position.longitude) else ContactLinks.map(client?.address)
                if (call != null || map != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        call?.let { OutlinedButton(onClick = { open(it) }) { Text(stringResource(Res.string.detail_call)) } }
                        map?.let { OutlinedButton(onClick = { open(it) }) { Text(stringResource(Res.string.detail_open_maps)) } }
                    }
                }
            }
        }

        // The client's tracking page: the owner and the assigned worker can share it.
        if (job.trackingToken != null && (isOwner || job.assignedTo == userId)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onShareTracking(job) }) { Text(stringResource(Res.string.detail_share_tracking)) }
                if (isOwner) OutlinedButton(onClick = { confirmNewLink = true }) { Text(stringResource(Res.string.detail_new_tracking)) }
            }
        }

        job.description?.let {
            Text(stringResource(Res.string.detail_notes), style = MaterialTheme.typography.titleSmall)
            Text(it, style = MaterialTheme.typography.bodyLarge)
        }

        if (isOwner) {
            LaunchedEffect(job.id) { onLoadQuotes(job.id) }
            QuotesSection(quotes.takeIf { it.jobId == job.id } ?: QuotesState(job.id, loading = true), onOpenQuote, onRetryQuotes = { onLoadQuotes(job.id) })
        }

        ChecklistSection(
            items = items,
            canTick = Checklist.canTick(isOwner, userId, job),
            canEdit = isOwner,
            onSetDone = { item, done -> onSetItemDone(job, item, done) },
            onAdd = { text -> onAddItem(job.id, text) },
            onDelete = onDeleteItem,
        )

        val canWork = JobRules.canWorkOn(role, userId, job)
        PhotosSection(
            photos = { state.photosOf(job.id, it) },
            uploads = { state.uploadsOf(job.id, it) },
            canAdd = canWork,
            canDelete = isOwner,
            onAdd = { kind, read -> onAddPhoto(job, kind, read) },
            onDelete = onDeletePhoto,
        )

        val signature = state.signatureOf(job.id)
        SignatureSection(
            signature = signature,
            signedAt = signature?.let {
                val at = it.signedAt.toLocalDateTime(zone)
                Schedule.dayLabel(at.date, Clock.System.todayIn(zone)).get() + " " + Schedule.time(at.time)
            },
            canSign = canWork,
            onSign = onSign,
        )

        // Status
        HorizontalDivider()
        job.status.next?.takeIf { JobRules.canChangeStatus(role, userId, job, it) }?.let { next ->
            Button(
                onClick = {
                    if (next == JobStatus.Done && !Checklist.isComplete(items)) confirmFinish = true else onSetStatus(job, next)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(if (isOwner) next.markAsLabel else next.actionLabel))
            }
        }
        if (job.status.isFinal) {
            Text(
                stringResource(if (job.status == JobStatus.Done) Res.string.detail_finished else Res.string.detail_cancelled),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (job.status == JobStatus.Done) {
            PrimaryButton(stringResource(Res.string.detail_share_report), documents.busy) { onShareReport(job) }
            OutlinedButton(onClick = { onOpenReport(job) }, enabled = !documents.busy, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.detail_open_report))
            }
            documents.error?.let {
                Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (isOwner) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.detail_edit)) }
            if (JobRules.canChangeStatus(role, userId, job, JobStatus.Cancelled)) {
                TextButton(onClick = { confirmCancel = true }) {
                    Text(stringResource(Res.string.detail_cancel_this), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmFinish) {
        val left = items.count { !it.done }
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text(stringResource(Res.string.finish_dialog_title)) },
            text = { Text(pluralStringResource(Res.plurals.finish_dialog_body, left, left)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    onSetStatus(job, JobStatus.Done)
                }) { Text(stringResource(Res.string.finish_anyway)) }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text(stringResource(Res.string.action_go_back)) } },
        )
    }

    if (confirmNewLink) {
        AlertDialog(
            onDismissRequest = { confirmNewLink = false },
            title = { Text(stringResource(Res.string.new_link_title)) },
            text = { Text(stringResource(Res.string.new_link_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmNewLink = false
                    onNewTrackingLink(job)
                }) { Text(stringResource(Res.string.new_link_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmNewLink = false }) { Text(stringResource(Res.string.action_go_back)) } },
        )
    }

    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(Res.string.cancel_dialog_title)) },
            text = { Text(stringResource(Res.string.cancel_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    onSetStatus(job, JobStatus.Cancelled)
                }) { Text(stringResource(Res.string.cancel_dialog_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(Res.string.cancel_dialog_keep)) } },
        )
    }
}

/** Owner only: the job's quotes ("Q-0007 · $ 12.345,67 · Draft") and a button for a new one. Needs a connection. */
@Composable
private fun QuotesSection(quotes: QuotesState, onOpen: (String?) -> Unit, onRetryQuotes: () -> Unit) {
    Text(stringResource(Res.string.quotes_title), style = MaterialTheme.typography.titleSmall)
    when {
        quotes.error != null && quotes.quotes.isEmpty() -> {
            Text(quotes.error.message.get(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onRetryQuotes) { Text(stringResource(Res.string.action_try_again)) }
        }
        quotes.loading && quotes.quotes.isEmpty() ->
            Text(stringResource(Res.string.quotes_loading), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> Column {
            quotes.quotes.forEach { quote ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { onOpen(quote.id) }.padding(vertical = 12.dp),
                ) {
                    Text(
                        "${quote.label} · ${Money.format(quote.totals.totalCents, quote.currency)}",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(stringResource(quote.status.label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (quotes.error == null || quotes.quotes.isNotEmpty()) {
        OutlinedButton(onClick = { onOpen(null) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.quotes_new)) }
    }
}

@Composable
private fun ChecklistSection(
    items: List<ChecklistItem>,
    canTick: Boolean,
    canEdit: Boolean,
    onSetDone: (ChecklistItem, Boolean) -> Unit,
    onAdd: (String) -> Boolean,
    onDelete: (ChecklistItem) -> Unit,
) {
    if (items.isEmpty() && !canEdit) return
    var newItem by rememberSaveable { mutableStateOf("") }

    fun add() {
        if (onAdd(newItem)) newItem = ""
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.checklist_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Checklist.progress(items)?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Column {
        items.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (canTick) Modifier.clickable { onSetDone(item, !item.done) } else Modifier),
            ) {
                // A read-only checkbox drops its touch padding; keep it so locked rows line up the same.
                Checkbox(
                    checked = item.done,
                    onCheckedChange = if (canTick) ({ onSetDone(item, it) }) else null,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                )
                Text(
                    item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (canEdit) {
                    TextButton(onClick = { onDelete(item) }) { Text(stringResource(Res.string.checklist_remove)) }
                }
            }
        }
    }
    if (canEdit) {
        OutlinedTextField(
            value = newItem,
            onValueChange = { newItem = it },
            label = { Text(stringResource(Res.string.checklist_add_hint)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { TextButton(onClick = ::add, enabled = newItem.isNotBlank()) { Text(stringResource(Res.string.checklist_add)) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
