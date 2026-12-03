package app.kod.field.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kod.field.data.JobsRepository
import app.kod.field.data.LiveEvent
import app.kod.field.data.Member
import app.kod.field.data.Membership
import app.kod.field.data.Role
import io.github.jan.supabase.exceptions.HttpRequestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class JobsState(
    val loading: Boolean = true,
    val jobs: List<Job> = emptyList(),
    val clients: List<Client> = emptyList(),
    val members: List<Member> = emptyList(),
    val checklist: List<ChecklistItem> = emptyList(),
    val photos: List<Photo> = emptyList(),
    val signatures: List<Signature> = emptyList(),
    /** Photos being compressed and uploaded, shown as placeholders until they arrive. */
    val uploads: List<PhotoUpload> = emptyList(),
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
    fun checklistOf(jobId: String): List<ChecklistItem> = checklist.filter { it.jobId == jobId }
    fun photosOf(jobId: String, kind: PhotoKind): List<Photo> = photos.filter { it.jobId == jobId && it.kind == kind }
    fun uploadsOf(jobId: String, kind: PhotoKind): Int = uploads.count { it.jobId == jobId && it.kind == kind }
    fun signatureOf(jobId: String): Signature? = signatures.firstOrNull { it.jobId == jobId }
}

data class PhotoUpload(val id: Long, val jobId: String, val kind: PhotoKind)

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

    /** [onSaved] gets the job's id (the new one when creating). */
    fun saveJob(id: String?, draft: JobDraft, onSaved: (String) -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveWith(onSaved) {
            if (id == null) {
                repository.createJob(draft)
            } else {
                repository.updateJob(id, draft)
                id
            }
        }
    }

    /** Changes the status right away on screen, then on the server; undone if the server refuses. */
    fun setStatus(job: Job, target: JobStatus) {
        if (!JobRules.canChangeStatus(membership.role, membership.userId, job, target)) {
            data.update { it.copy(message = JobError.StatusInvalid) }
            return
        }
        optimistic(
            change = { state -> state.copy(jobs = state.jobs.map { if (it.id == job.id) it.copy(status = target) else it }) },
            call = { repository.setStatus(job.id, target) },
        )
    }

    fun setItemDone(job: Job, item: ChecklistItem, done: Boolean) {
        if (!Checklist.canTick(membership.role == Role.Owner, membership.userId, job)) {
            data.update { it.copy(message = JobError.JobClosed) }
            return
        }
        optimistic(
            change = { state ->
                state.copy(checklist = state.checklist.map { if (it.id == item.id) it.copy(done = done) else it })
            },
            call = { repository.setChecklistItemDone(item.id, done) },
        )
    }

    /** Owners only. Returns false when the text is invalid, so the field keeps what was typed. */
    fun addItem(jobId: String, text: String): Boolean {
        Checklist.validate(text)?.let { error ->
            data.update { it.copy(message = error) }
            return false
        }
        val position = Checklist.nextPosition(data.value.checklistOf(jobId))
        optimistic(change = { it }, call = { repository.addChecklistItem(jobId, text, position) }, reloadAfter = true)
        return true
    }

    fun deleteItem(item: ChecklistItem) = optimistic(
        change = { state -> state.copy(checklist = state.checklist.filterNot { it.id == item.id }) },
        call = { repository.deleteChecklistItem(item.id) },
    )

    /**
     * Uploads a photo in the background; [readJpeg] compresses the picked file. A placeholder shows
     * until it's saved, and the upload carries on if the user leaves the job.
     */
    fun addPhoto(job: Job, kind: PhotoKind, readJpeg: suspend () -> ByteArray) {
        if (!JobRules.canWorkOn(membership.role, membership.userId, job)) {
            data.update { it.copy(message = JobError.JobClosed) }
            return
        }
        val upload = PhotoUpload(nextUploadId++, job.id, kind)
        data.update { it.copy(uploads = it.uploads + upload) }
        viewModelScope.launch {
            try {
                repository.addPhoto(membership.companyId, job.id, kind, readJpeg())
                load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toJobError()
                data.update { it.copy(message = if (error == JobError.Unknown) JobError.PhotoFailed else error) }
            } finally {
                data.update { it.copy(uploads = it.uploads - upload) }
            }
        }
    }

    /** Owners only. */
    fun deletePhoto(photo: Photo) = optimistic(
        change = { state -> state.copy(photos = state.photos.filterNot { it.id == photo.id }) },
        call = { repository.deletePhoto(photo) },
    )

    /** [aspect] is the pad's width divided by its height. */
    fun saveSignature(job: Job, signerName: String, strokes: List<List<Point>>, aspect: Float, onSaved: () -> Unit) {
        if (!JobRules.canWorkOn(membership.role, membership.userId, job)) return editorFailed(JobError.JobClosed)
        SignaturePath.validate(signerName, strokes)?.let { return editorFailed(it) }
        saveWith({ onSaved() }) { repository.saveSignature(job.id, signerName, SignaturePath.encode(strokes), aspect.coerceIn(0.2f, 5f)) }
    }

    private var nextUploadId = 0L

    /**
     * Shows [change] right away, then makes [call]. If the server refuses, the error is shown and
     * the lists reload, which undoes the change. Successful calls also reach every phone (this
     * one included) through the live connection.
     */
    private fun optimistic(change: (JobsState) -> JobsState, call: suspend () -> Unit, reloadAfter: Boolean = false) {
        data.update(change)
        viewModelScope.launch {
            try {
                call()
                if (reloadAfter) reloads.trySend(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                data.update { it.copy(message = e.toJobError()) }
                reloads.trySend(Unit)
            }
        }
    }

    /** One load at a time, so an older result never overwrites a newer one. */
    private val loadLock = Mutex()

    private suspend fun load() = loadLock.withLock {
        try {
            // All at once: they don't depend on each other, and one at a time made startup slow.
            val loaded = coroutineScope {
                val jobs = async { repository.jobs() }
                val clients = async { repository.clients() }
                val members = async { repository.members(membership.companyId) }
                val checklist = async { repository.checklist() }
                val photos = async { repository.photos() }
                val signatures = async { repository.signatures() }
                JobsState(
                    loading = false,
                    jobs = jobs.await(),
                    clients = clients.await(),
                    members = members.await(),
                    checklist = checklist.await(),
                    photos = photos.await(),
                    signatures = signatures.await(),
                )
            }
            // Keep what isn't loaded here: the live flag, uploads in progress and any message.
            data.update {
                loaded.copy(live = it.live, uploads = it.uploads, message = it.message)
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
