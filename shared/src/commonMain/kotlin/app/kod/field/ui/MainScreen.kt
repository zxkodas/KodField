package app.kod.field.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kod.field.account.FormState
import app.kod.field.data.Role
import app.kod.field.jobs.JobsViewModel

private enum class Tab(val label: String) { Jobs("Jobs"), Clients("Clients"), Team("Team") }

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
) {
    val membership = jobsVm.membership
    val isOwner = membership.role == Role.Owner
    val state by jobsVm.state.collectAsStateWithLifecycle()
    val editor by jobsVm.editor.collectAsStateWithLifecycle()
    val tabs = if (isOwner) Tab.entries else listOf(Tab.Jobs, Tab.Team)
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = tabs[tabIndex.coerceIn(tabs.indices)]
    // What is open over the tabs: "job:new", "job:<id>", "client:new", "client:<id>", or null.
    var route by rememberSaveable { mutableStateOf<String?>(null) }
    // Where to go after saving a new client: back to the job form if that's where it was opened.
    var returnTo by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it.message)
            jobsVm.messageShown()
        }
    }

    fun open(newRoute: String?) {
        jobsVm.resetEditor()
        route = newRoute
    }

    val current = route
    if (current != null) {
        val (kind, id) = current.split(":", limit = 2).let { it[0] to it[1].takeIf { id -> id != "new" } }
        val close = {
            open(returnTo)
            returnTo = null
        }
        BackHandler(onBack = close)
        Box(Modifier.fillMaxSize()) {
            when (kind) {
                "job" -> JobEditor(
                    state = state,
                    job = id?.let { state.job(it) },
                    editor = editor,
                    userId = membership.userId,
                    onSave = { draft -> jobsVm.saveJob(id, draft) { open(null) } },
                    onSetStatus = jobsVm::setStatus,
                    onAddClient = {
                        returnTo = current
                        open("client:new")
                    },
                    onBack = close,
                )
                else -> ClientEditor(
                    client = id?.let { state.client(it) },
                    editor = editor,
                    onSave = { draft -> jobsVm.saveClient(id, draft) { close() } },
                    onBack = close,
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
        }
        return
    }

    Scaffold(
        topBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                Header(
                    company = membership.companyName,
                    subtitle = "${membership.displayName} · ${membership.role.label()}",
                    live = state.live,
                )
                PrimaryTabRow(selectedTabIndex = tabs.indexOf(tab)) {
                    tabs.forEachIndexed { index, item ->
                        Tab(
                            selected = item == tab,
                            onClick = { tabIndex = index },
                            text = { Text(item.label) },
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            when {
                isOwner && tab == Tab.Jobs -> ExtendedFloatingActionButton(onClick = { open("job:new") }) { Text("New job") }
                isOwner && tab == Tab.Clients -> ExtendedFloatingActionButton(onClick = { open("client:new") }) { Text("New client") }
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
                onOpenJob = { open("job:${it.id}") },
                onSetStatus = jobsVm::setStatus,
                onRetry = jobsVm::refresh,
            )
            Tab.Clients -> ClientsScreen(state, padding) { open("client:${it.id}") }
            Tab.Team -> TeamScreen(
                membership = membership,
                members = state.members,
                form = accountForm,
                newInviteCode = newInviteCode,
                contentPadding = padding,
                onCreateInvite = onCreateInvite,
                onDismissInvite = onDismissInvite,
                onSignOut = onSignOut,
            )
        }
    }
}

@Composable
private fun Header(company: String, subtitle: String, live: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(company, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiveIndicator(live)
    }
}

/** A dot that says whether changes from other phones arrive right now. */
@Composable
private fun LiveIndicator(live: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .size(8.dp)
                .background(if (live) LiveGreen else MaterialTheme.colorScheme.outline, CircleShape),
        )
        Text(
            if (live) "Live" else "Offline",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val LiveGreen = androidx.compose.ui.graphics.Color(0xFF2E9D57)

/** A full-screen form with a back button and a title, used by the editors. */
@Composable
fun EditorPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack) { Text("← Back") }
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            FormPage(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)), content = content)
        }
    }
}
