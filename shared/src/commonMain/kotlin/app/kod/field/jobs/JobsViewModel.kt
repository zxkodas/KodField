package app.kod.field.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kod.field.data.JobsRepository
import app.kod.field.data.LiveEvent
import app.kod.field.data.Member
import app.kod.field.data.Membership
import io.github.jan.supabase.exceptions.HttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class JobsState(
    val loading: Boolean = true,
    val jobs: List<Job> = emptyList(),
    val clients: List<Client> = emptyList(),
    val members: List<Member> = emptyList(),
    /** The last load failed; the list shows what was loaded before. */
    val loadError: JobError? = null,
    /** True while live updates are connected. */
    val live: Boolean = false,
    /** A one-off message for a snackbar, cleared with [JobsViewModel.messageShown]. */
    val message: JobError? = null,
) {
    fun client(id: String): Client? = clients.firstOrNull { it.id == id }
    fun member(userId: String?): Member? = userId?.let { id -> members.firstOrNull { it.userId == id } }
    fun job(id: String): Job? = jobs.firstOrNull { it.id == id }
}

/** State of the client or job form being saved. */
data class EditorState(val busy: Boolean = false, val error: JobError? = null)

/**
 * Jobs, clients and the team for one membership. Data loads while the screen is visible and
 * reloads on every live change, so all phones converge on what the database says.
 */
class JobsViewModel(
    private val repository: JobsRepository,
    val membership: Membership,
    initialMembers: List<Member>,
) : ViewModel() {

    private val data = MutableStateFlow(JobsState(members = initialMembers))

    /** Reload requests; CONFLATED merges a burst of changes into one reload. */
    private val reloads = Channel<Unit>(Channel.CONFLATED)

    /**
     * Collecting this (the screen being visible) keeps the live connection open. Five seconds after
     * the app goes to the background it closes; coming back reconnects and reloads.
     */
    val state: StateFlow<JobsState> = channelFlow {
        launch { data.collect { send(it) } }
        launch { for (request in reloads) load() }
        reloads.trySend(Unit)
        repository.companyChanges(membership.companyId)
            .retryWhen { _, attempt ->
                data.update { it.copy(live = false) }
                delay((1_000L shl attempt.coerceAtMost(5).toInt()))
                true
            }
            .collect { event ->
                when (event) {
                    LiveEvent.Connected -> {
                        data.update { it.copy(live = true) }
                        reloads.trySend(Unit)
                    }
                    LiveEvent.Disconnected -> data.update { it.copy(live = false) }
                    LiveEvent.Changed -> reloads.trySend(Unit)
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), data.value)

    private val _editor = MutableStateFlow(EditorState())
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    fun refresh() {
        reloads.trySend(Unit)
    }

    fun messageShown() = data.update { it.copy(message = null) }

    fun resetEditor() {
        _editor.value = EditorState()
    }

    fun saveClient(id: String?, draft: ClientDraft, onSaved: (Client?) -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveWith(onSaved) {
            if (id == null) {
                repository.createClient(draft)
            } else {
                repository.updateClient(id, draft)
                null
            }
        }
    }

    fun saveJob(id: String?, draft: JobDraft, onSaved: () -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveWith({ onSaved() }) {
            if (id == null) repository.createJob(draft) else repository.updateJob(id, draft)
            null
        }
    }

    /** Changes the status right away on screen, then on the server; undone if the server refuses. */
    fun setStatus(job: Job, target: JobStatus) {
        if (!JobRules.canChangeStatus(membership.role, membership.userId, job, target)) {
            data.update { it.copy(message = JobError.StatusInvalid) }
            return
        }
        data.update { state ->
            state.copy(jobs = state.jobs.map { if (it.id == job.id) it.copy(status = target) else it })
        }
        viewModelScope.launch {
            try {
                repository.setStatus(job.id, target)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data.update { it.copy(message = e.toJobError()) }
                reloads.trySend(Unit)
            }
        }
    }

    private suspend fun load() {
        try {
            val jobs = repository.jobs()
            val clients = repository.clients()
            val members = repository.members(membership.companyId)
            data.update {
                it.copy(loading = false, jobs = jobs, clients = clients, members = members, loadError = null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            data.update { it.copy(loading = false, loadError = e.toJobError()) }
        }
    }

    private fun <T> saveWith(onSaved: (T) -> Unit, action: suspend () -> T) {
        if (_editor.value.busy) return
        _editor.value = EditorState(busy = true)
        viewModelScope.launch {
            try {
                val result = action()
                _editor.value = EditorState()
                reloads.trySend(Unit)
                onSaved(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _editor.value = EditorState(error = e.toJobError())
            }
        }
    }

    private fun editorFailed(error: JobError) {
        _editor.value = EditorState(error = error)
    }

    private fun Exception.toJobError(): JobError = when (this) {
        is HttpRequestException, is HttpRequestTimeoutException -> JobError.Network
        else -> JobError.fromServerMessage(message)
    }
}
