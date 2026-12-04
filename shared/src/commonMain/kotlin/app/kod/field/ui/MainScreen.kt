package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kod.field.account.FormState
import app.kod.field.data.Role
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import app.kod.field.jobs.JobsViewModel
import app.kod.field.push.NotificationPermissionEffect
import app.kod.field.push.OpenRequests
import kotlin.uuid.Uuid

private enum class Tab(val label: StringResource, val icon: DrawableResource, val selectedIcon: DrawableResource) {
    Jobs(Res.string.tab_jobs, KodIcons.Jobs, KodIcons.JobsFilled),
    Clients(Res.string.tab_clients, KodIcons.Clients, KodIcons.ClientsFilled),
    Team(Res.string.tab_team, KodIcons.Team, KodIcons.TeamFilled),
}

/**
 * Everything after sign-in. Owners get Jobs, Clients and Team; workers get their jobs and the
 * team. Editors open over the tabs, and the system back gesture closes them.
 */
@Composable
fun MainScreen(
    jobsVm: JobsViewModel,
    accountForm: FormState,
    newInviteCode: String?,
    onCreateInvite: () -> Unit,
    onDismissInvite: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchDemo: (unsent: Int) -> Unit,
) {
    val membership = jobsVm.membership
    val isOwner = membership.role == Role.Owner
    val state by jobsVm.state.collectAsStateWithLifecycle()
    val editor by jobsVm.editor.collectAsStateWithLifecycle()
    val quotes by jobsVm.quotes.collectAsStateWithLifecycle()
    val documents by jobsVm.documents.collectAsStateWithLifecycle()
    NotificationPermissionEffect()
    val openJob by OpenRequests.openJob.collectAsStateWithLifecycle()
    val tabs = if (isOwner) Tab.entries else listOf(Tab.Jobs, Tab.Team)
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = tabs[tabIndex.coerceIn(tabs.indices)]
    // Screens open over the tabs, as a back stack joined by "|" so it survives rotation.
    var stackText by rememberSaveable { mutableStateOf("") }
    val stack = stackText.split("|").filter { it.isNotEmpty() }
    val snackbar = remember { SnackbarHostState() }
    // Keeps each screen's saved state (scroll position, typed text) while another one is on top.
    val screens = rememberSaveableStateHolder()
    var mapSheetOpen by remember { mutableStateOf(false) }
    var showRefused by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf<Int?>(null) }
    val refusedNotice = stringResource(Res.string.refused_snackbar)
    val messageText = state.message?.message?.get()

    // Tell once when the server refuses something; the top bar keeps showing it until dismissed.
    val refusedCount = state.sync.refused.sumOf { it.items.size }
    var seenRefused by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(refusedCount) {
        if (refusedCount == 0) showRefused = false
        val more = refusedCount > seenRefused
        seenRefused = refusedCount
        if (more) snackbar.showSnackbar(refusedNotice)
    }

    LaunchedEffect(state.message) {
        if (messageText != null) {
            snackbar.showSnackbar(messageText)
            jobsVm.messageShown()
        }
    }

    fun setStack(routes: List<String>) {
        jobsVm.resetEditor()
        jobsVm.documentErrorShown()
        (stack - routes.toSet()).forEach(screens::removeState)
        stackText = routes.joinToString("|")
    }
    fun push(route: String) = setStack(stack + route)
    fun pop() = setStack(stack.dropLast(1))
    fun replaceTop(route: String) = setStack(stack.dropLast(1) + route)

    // A tapped notification opens its job on top of whatever is showing.
    LaunchedEffect(openJob) {
        openJob?.let {
            OpenRequests.openJob.value = null
            setStack(listOf("detail:$it"))
        }
    }

    // Routes: "detail:<job id>", "sign:<job id>", "job:<job id>" or "job:new" (form), "client:<id>" or
    // "client:new", "pin:<client id>".
    val current = stack.lastOrNull()
    if (current != null) {
        val (kind, id) = current.split(":", limit = 2).let { it[0] to it[1].takeIf { id -> id != "new" } }
        BackHandler(onBack = ::pop)
        Box(Modifier.fillMaxSize()) {
            screens.SaveableStateProvider(current) {
                when (kind) {
                    "detail" -> {
                        val job = id?.let { state.job(it) }
                        if (job == null) {
                            // Gone (reassigned or deleted) or not loaded yet.
                            EditorPage(title = stringResource(Res.string.title_job), onBack = ::pop) {
                                if (state.loading) CenteredProgress() else EmptyMessage(stringResource(Res.string.job_gone))
                            }
                        } else {
                            JobDetail(
                                state = state,
                                job = job,
                                role = membership.role,
                                userId = membership.userId,
                                onEdit = { push("job:${job.id}") },
                                onSetStatus = jobsVm::setStatus,
                                onSetItemDone = jobsVm::setItemDone,
                                onAddItem = jobsVm::addItem,
                                onDeleteItem = jobsVm::deleteItem,
                                onAddPhoto = jobsVm::addPhoto,
                                onDeletePhoto = jobsVm::deletePhoto,
                                onSign = { push("sign:${job.id}") },
                                quotes = quotes,
                                documents = documents,
                                onLoadQuotes = jobsVm::loadQuotes,
                                onOpenQuote = { quoteId -> push("quote:${job.id}/${quoteId ?: "new"}") },
                                onShareReport = jobsVm::shareReport,
                                onOpenReport = jobsVm::openReport,
                                onShareTracking = jobsVm::shareTrackingLink,
                                onNewTrackingLink = { jobsVm.newTrackingLink(it) },
                                onBack = ::pop,
                            )
                        }
                    }
                    "quote" -> {
                        // "quote:<job id>/<quote id>", or ".../new": a new quote gets its id here,
                        // kept across rotation, so saving it twice still makes one quote.
                        val (jobId, quoteRef) = current.removePrefix("quote:").split("/", limit = 2).let { it[0] to it.getOrElse(1) { "new" } }
                        val newId = rememberSaveable { Uuid.random().toString() }
                        val quoteId = if (quoteRef == "new") newId else quoteRef
                        val job = state.job(jobId)
                        val quote = quotes.takeIf { it.jobId == jobId }?.quote(quoteId)
                        when {
                            job == null -> EditorPage(title = stringResource(Res.string.title_quote), onBack = ::pop) { EmptyMessage(stringResource(Res.string.job_gone)) }
                            quoteRef != "new" && quote == null -> EditorPage(title = stringResource(Res.string.title_quote), onBack = ::pop) {
                                if (quotes.loading) CenteredProgress() else EmptyMessage(stringResource(Res.string.quote_gone))
                            }
                            else -> QuoteEditor(
                                job = job,
                                quoteId = quoteId,
                                quote = quote,
                                companyCurrency = jobsVm.companyProfile.currency,
                                editor = editor,
                                documents = documents,
                                onSave = { draft -> jobsVm.saveQuote(quoteId, draft) { replaceTop("quote:$jobId/$quoteId") } },
                                onSetStatus = jobsVm::setQuoteStatus,
                                onShare = jobsVm::shareQuote,
                                onOpen = jobsVm::openQuote,
                                onDelete = { jobsVm.deleteQuote(it) { pop() } },
                                onBack = ::pop,
                            )
                        }
                    }
                    "settings" -> SettingsScreen(
                        membership = membership,
                        companyName = state.company?.name ?: membership.companyName,
                        onSignOut = {
                            val unsent = state.sync.waiting + state.sync.refused.sumOf { it.items.size }
                            if (unsent > 0) confirmSignOut = unsent else onSignOut()
                        },
                        onBack = ::pop,
                    )
                    "business" -> BusinessEditor(
                        company = jobsVm.companyProfile,
                        editor = editor,
                        loadLogo = jobsVm::cachedLogo,
                        onSave = { draft, logo ->
                            jobsVm.saveCompany(
                                draft = draft,
                                newLogo = (logo as? LogoChange.Replace)?.png,
                                logoIsPng = true,
                                removeLogo = logo == LogoChange.Remove,
                                onSaved = ::pop,
                            )
                        },
                        onBack = ::pop,
                    )
                    "sign" -> {
                        val job = id?.let { state.job(it) }
                        if (job == null) {
                            EditorPage(title = stringResource(Res.string.title_signature), onBack = ::pop) { EmptyMessage(stringResource(Res.string.job_gone)) }
                        } else {
                            SignaturePad(
                                job = job,
                                clientName = state.client(job.clientId)?.name,
                                editor = editor,
                                onSave = { name, strokes, aspect -> jobsVm.saveSignature(job, name, strokes, aspect, ::pop) },
                                onBack = ::pop,
                            )
                        }
                    }
                    "job" -> JobEditor(
                        state = state,
                        job = id?.let { state.job(it) },
                        editor = editor,
                        // A new job opens its detail page next, where the checklist is added.
                        onSave = { draft -> jobsVm.saveJob(id, draft) { savedId -> if (id == null) replaceTop("detail:$savedId") else pop() } },
                        onAddClient = { push("client:new") },
                        onBack = ::pop,
                    )
                    "pin" -> {
                        val client = id?.let { state.client(it) }
                        if (client == null) {
                            EditorPage(title = stringResource(Res.string.title_set_pin), onBack = ::pop) { EmptyMessage(stringResource(Res.string.client_gone)) }
                        } else {
                            PinPage(client = client, editor = editor, onSave = { jobsVm.setClientPosition(client, it, ::pop) }, onBack = ::pop)
                        }
                    }
                    else -> ClientEditor(
                        client = id?.let { state.client(it) },
                        editor = editor,
                        onSave = { draft -> jobsVm.saveClient(id, draft) { pop() } },
                        onSetPin = { client -> push("pin:${client.id}") },
                        onBack = ::pop,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
        }
        return
    }

    screens.SaveableStateProvider("tabs") {
        Scaffold(
            topBar = {
                Column {
                    AppHeader(
                        title = state.company?.name ?: membership.companyName,
                        subtitle = "${membership.displayName} · ${membership.role.label()}",
                        demo = membership.isDemo,
                        action = {
                            IconButton(onClick = { push("settings:me") }) {
                                KodIcon(KodIcons.Settings, contentDescription = stringResource(Res.string.action_settings))
                            }
                        },
                        indicator = { SyncIndicator(state.live, state.sync, onOpenRefused = { showRefused = true }) },
                    )
                    SyncBanner(state.live, state.sync, onOpenRefused = { showRefused = true })
                }
            },
            bottomBar = {
                val navItems = tabs.map { NavItem(stringResource(it.label), it.icon, it.selectedIcon) }
                KodNavigationBar(navItems, tabs.indexOf(tab), onSelect = { tabIndex = it })
            },
            snackbarHost = { SnackbarHost(snackbar) },
            floatingActionButton = {
                when {
                    isOwner && tab == Tab.Jobs && !mapSheetOpen -> Fab(stringResource(Res.string.fab_new_job)) { push("job:new") }
                    isOwner && tab == Tab.Clients -> Fab(stringResource(Res.string.fab_new_client)) { push("client:new") }
                    else -> Unit
                }
            },
        ) { padding ->
            when (tab) {
                Tab.Jobs -> JobsScreen(
                    state = state,
                    role = membership.role,
                    userId = membership.userId,
                    contentPadding = padding,
                    onOpenJob = { push("detail:${it.id}") },
                    onSetStatus = jobsVm::setStatus,
                    onRetry = jobsVm::refresh,
                    onNewJob = { push("job:new") },
                    onMapSheetChange = { mapSheetOpen = it },
                )
                Tab.Clients -> ClientsScreen(state, padding) { push("client:${it.id}") }
                Tab.Team -> TeamScreen(
                    membership = membership,
                    members = state.members,
                    form = accountForm,
                    newInviteCode = newInviteCode,
                    contentPadding = padding,
                    onCreateInvite = onCreateInvite,
                    onDismissInvite = onDismissInvite,
                    onOpenBusiness = { push("business:me") },
                    onSwitchDemo = { onSwitchDemo(state.sync.waiting + state.sync.refused.sumOf { it.items.size }) },
                )
            }
        }
    }

    if (showRefused && state.sync.refused.isNotEmpty()) {
        RefusedDialog(state.sync.refused, onDiscard = jobsVm::dismissRefused, onClose = { showRefused = false })
    }
    confirmSignOut?.let { unsent ->
        SignOutWarning(
            waiting = unsent,
            onSignOut = {
                confirmSignOut = null
                onSignOut()
            },
            onCancel = { confirmSignOut = null },
        )
    }
}


@Composable
private fun Fab(label: String, onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.large,
        icon = { KodIcon(KodIcons.Add, contentDescription = null) },
        text = { Text(label, style = MaterialTheme.typography.labelLarge) },
    )
}
