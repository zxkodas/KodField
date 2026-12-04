package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/** Cards sit 16dp from the screen edges, like the job cards in the lists. */
private val Gutter = Modifier.padding(horizontal = 16.dp)

/**
 * One job: when and where, calling the client, the checklist, photos, the client's signature and
 * the status. Workers tick items, add photos, get the signature and move the status; owners also
 * edit the job, manage the checklist, delete photos and cancel. The next status step is the one
 * primary action, pinned at the bottom; the rest of the owner's actions live in the top bar menu.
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
    var menuOpen by remember { mutableStateOf(false) }

    fun open(uri: String) {
        try {
            uriHandler.openUri(uri)
        } catch (_: Exception) {
            // No app can open the link (rare); staying on the screen is all we can do.
        }
    }

    val canShareTracking = job.trackingToken != null && (isOwner || job.assignedTo == userId)
    val canCancel = isOwner && JobRules.canChangeStatus(role, userId, job, JobStatus.Cancelled)
    val isDone = job.status == JobStatus.Done
    val hasMenu = isOwner || canShareTracking || isDone

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title = stringResource(Res.string.title_job), onBack = onBack) {
                if (hasMenu) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            KodIcon(KodIcons.More, contentDescription = stringResource(Res.string.detail_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (isOwner) {
                                MenuItem(Res.string.detail_edit, KodIcons.Edit) { menuOpen = false; onEdit() }
                            }
                            if (canShareTracking) {
                                MenuItem(Res.string.detail_share_tracking, KodIcons.Share) { menuOpen = false; onShareTracking(job) }
                                if (isOwner) MenuItem(Res.string.detail_new_tracking, KodIcons.Sync) { menuOpen = false; confirmNewLink = true }
                            }
                            if (isDone) {
                                MenuItem(Res.string.detail_open_report, KodIcons.Pdf, enabled = !documents.busy) { menuOpen = false; onOpenReport(job) }
                            }
                            if (canCancel) {
                                MenuItem(Res.string.detail_cancel_this, KodIcons.Close, danger = true) { menuOpen = false; confirmCancel = true }
                            }
                        }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                ) {
                    // When, what, and where it stands
                    Column(Gutter.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val day = Schedule.dayLabel(job.start.toLocalDateTime(zone).date, Clock.System.todayIn(zone)).get()
                        Text(day, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Schedule.timeWindow(job.start, job.end, zone), style = KodTheme.type.timeLarge)
                        Text(job.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
                        StatusTrack(job.status, Modifier.padding(top = 12.dp))
                        if (job.status.isFinal) {
                            Text(
                                stringResource(if (isDone) Res.string.detail_finished else Res.string.detail_cancelled),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }

                    // Client and how to reach them
                    InfoRows(
                        buildList {
                            add(stringResource(Res.string.detail_client) to (client?.name ?: "-"))
                            client?.address?.let { add(stringResource(Res.string.detail_address) to it) }
                            client?.phone?.let { add(stringResource(Res.string.detail_phone) to it) }
                            if (isOwner) {
                                add(
                                    stringResource(Res.string.detail_technician) to
                                        (state.member(job.assignedTo)?.displayName ?: stringResource(Res.string.detail_assigned_nobody)),
                                )
                            }
                        },
                        Gutter.padding(top = 20.dp),
                    )
                    val call = ContactLinks.phone(client?.phone)
                    val position = client?.position
                    val map = if (position != null) ContactLinks.navigate(position.latitude, position.longitude) else ContactLinks.map(client?.address)
                    if (call != null || map != null) {
                        Row(Gutter.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            call?.let { SecondaryButton(stringResource(Res.string.detail_call), Modifier.weight(1f), KodIcons.Call) { open(it) } }
                            map?.let { SecondaryButton(stringResource(Res.string.detail_open_maps), Modifier.weight(1f), KodIcons.Directions) { open(it) } }
                        }
                    }

                    job.description?.let {
                        SectionHeader(stringResource(Res.string.detail_notes))
                        KodCard(Gutter) { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    }

                    if (isOwner) {
                        LaunchedEffect(job.id) { onLoadQuotes(job.id) }
                        QuotesSection(
                            quotes.takeIf { it.jobId == job.id } ?: QuotesState(job.id, loading = true),
                            onOpenQuote,
                            onRetryQuotes = { onLoadQuotes(job.id) },
                        )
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

                    documents.error?.let {
                        Text(
                            it.message.get(),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Gutter.padding(top = 16.dp),
                        )
                    }
                }
            }

            // The one primary action: the next status step, or the report once the job is done.
            val next = job.status.next?.takeIf { JobRules.canChangeStatus(role, userId, job, it) }
            Column(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
                if (next != null || isDone) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        if (next != null) {
                            PrimaryButton(
                                stringResource(if (isOwner) next.markAsLabel else next.actionLabel),
                                busy = false,
                                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                            ) {
                                if (next == JobStatus.Done && !Checklist.isComplete(items)) confirmFinish = true else onSetStatus(job, next)
                            }
                        } else {
                            PrimaryButton(
                                stringResource(Res.string.detail_share_report),
                                busy = documents.busy,
                                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                                icon = KodIcons.Share,
                            ) { onShareReport(job) }
                        }
                    }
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
                DangerButton(stringResource(Res.string.cancel_dialog_confirm)) {
                    confirmCancel = false
                    onSetStatus(job, JobStatus.Cancelled)
                }
            },
            dismissButton = { TextButton(onClick = { confirmCancel = false }) { Text(stringResource(Res.string.cancel_dialog_keep)) } },
        )
    }
}

@Composable
private fun MenuItem(
    label: org.jetbrains.compose.resources.StringResource,
    icon: org.jetbrains.compose.resources.DrawableResource,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(stringResource(label), color = color) },
        leadingIcon = { KodIcon(icon, contentDescription = null, tint = color) },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
    )
}

/** Owner only: the job's quotes ("Q-0007 · $ 12.345,67 · Draft") and a button for a new one. Needs a connection. */
@Composable
private fun QuotesSection(quotes: QuotesState, onOpen: (String?) -> Unit, onRetryQuotes: () -> Unit) {
    SectionHeader(stringResource(Res.string.quotes_title))
    when {
        quotes.error != null && quotes.quotes.isEmpty() ->
            ErrorState(quotes.error.message.get(), onRetry = onRetryQuotes, modifier = Gutter)
        quotes.loading && quotes.quotes.isEmpty() ->
            KodCard(Gutter) { LoadingState(label = stringResource(Res.string.quotes_loading)) }
        quotes.quotes.isEmpty() ->
            KodCard(Gutter, contentPadding = false) {
                EmptyState(
                    title = stringResource(Res.string.quotes_empty),
                    actionLabel = stringResource(Res.string.quotes_new),
                    compact = true,
                    onAction = { onOpen(null) },
                )
            }
        else -> KodCard(Gutter, contentPadding = false) {
            quotes.quotes.forEachIndexed { index, quote ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onOpen(quote.id) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        "${quote.label} · ${Money.format(quote.totals.totalCents, quote.currency)}",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Text(stringResource(quote.status.label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            QuietButton(stringResource(Res.string.quotes_new), Modifier.padding(horizontal = 8.dp)) { onOpen(null) }
        }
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
    // The delete icon sits next to the tick target, so a slip must not lose a step.
    var pendingDelete by remember { mutableStateOf<ChecklistItem?>(null) }
    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(Res.string.checklist_delete_title)) },
            text = { Text(item.text) },
            confirmButton = {
                DangerButton(stringResource(Res.string.checklist_remove)) {
                    pendingDelete = null
                    onDelete(item)
                }
            },
            dismissButton = { QuietButton(stringResource(Res.string.action_cancel)) { pendingDelete = null } },
        )
    }

    fun add() {
        if (onAdd(newItem)) newItem = ""
    }

    SectionHeader(stringResource(Res.string.checklist_title), trailing = Checklist.progress(items))
    KodCard(Gutter, contentPadding = false) {
        if (items.isEmpty()) {
            EmptyState(
                title = stringResource(Res.string.checklist_empty),
                compact = true,
            )
        }
        items.forEach { item ->
            ChecklistRow(
                text = item.text,
                checked = item.done,
                onCheckedChange = { onSetDone(item, it) },
                enabled = canTick,
                trailing = if (canEdit) {
                    {
                        IconButton(onClick = { pendingDelete = item }) {
                            KodIcon(KodIcons.Delete, contentDescription = stringResource(Res.string.checklist_remove))
                        }
                    }
                } else {
                    null
                },
            )
        }
        if (canEdit) {
            OutlinedTextField(
                value = newItem,
                onValueChange = { newItem = it },
                label = { Text(stringResource(Res.string.checklist_add_hint)) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                trailingIcon = { QuietButton(stringResource(Res.string.checklist_add), enabled = newItem.isNotBlank(), onClick = ::add) },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
        }
    }
}
