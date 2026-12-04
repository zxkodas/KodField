package app.kod.field.jobs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.kod.field.UiText
import app.kod.field.data.DocumentException
import app.kod.field.data.LiveEvent
import app.kod.field.pdf.openPdf
import app.kod.field.pdf.sharePdf
import app.kod.field.resolve
import app.kod.field.resources.*
import app.kod.field.data.Member
import app.kod.field.data.Membership
import app.kod.field.data.Offline
import app.kod.field.data.Role
import app.kod.field.data.SyncEngine
import app.kod.field.map.LatLng
import app.kod.field.map.geocode
import app.kod.field.map.mapsAvailable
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

data class JobsState(
    val loading: Boolean = true,
    val jobs: List<Job> = emptyList(),
    val clients: List<Client> = emptyList(),
    val members: List<Member> = emptyList(),
    val checklist: List<ChecklistItem> = emptyList(),
    val photos: List<Photo> = emptyList(),
    val signatures: List<Signature> = emptyList(),
    /** Photos being compressed, shown as placeholders until they're saved on the phone. */
    val uploads: List<PhotoUpload> = emptyList(),
    /** Nothing was ever loaded and the last try failed. */
    val loadError: JobError? = null,
    /** True while live updates are connected. */
    val live: Boolean = false,
    /** A one-off message for a snackbar, cleared with [JobsViewModel.messageShown]. */
    val message: JobError? = null,
    /** Jobs with changes on this phone that the server doesn't have yet. */
    val waitingJobs: Set<String> = emptySet(),
    val sync: SyncStatus = SyncStatus(),
    /** The business details from the last reload (null before the first one). */
    val company: CompanyProfile? = null,
) {
    fun client(id: String): Client? = clients.firstOrNull { it.id == id }
    fun member(userId: String?): Member? = userId?.let { id -> members.firstOrNull { it.userId == id } }
    fun job(id: String): Job? = jobs.firstOrNull { it.id == id }
    fun checklistOf(jobId: String): List<ChecklistItem> = checklist.filter { it.jobId == jobId }
    fun photosOf(jobId: String, kind: PhotoKind): List<Photo> = photos.filter { it.jobId == jobId && it.kind == kind }
    fun uploadsOf(jobId: String, kind: PhotoKind): Int = uploads.count { it.jobId == jobId && it.kind == kind }
    fun signatureOf(jobId: String): Signature? = signatures.firstOrNull { it.jobId == jobId }
}

/** What the sync indicator shows. */
data class SyncStatus(
    /** Changes not yet confirmed by the server. */
    val waiting: Int = 0,
    val sending: Boolean = false,
    val refused: List<RefusedGroup> = emptyList(),
)

data class PhotoUpload(val id: Long, val jobId: String, val kind: PhotoKind)

/** State of the client or job form being saved. */
data class EditorState(val busy: Boolean = false, val error: JobError? = null)

/** One job's quotes (owners only; loaded from the server each time the job opens). */
data class QuotesState(
    val jobId: String? = null,
    val quotes: List<Quote> = emptyList(),
    val loading: Boolean = false,
    val error: JobError? = null,
) {
    fun quote(id: String): Quote? = quotes.firstOrNull { it.id == id }
}

/** A PDF being made, or why the last one failed. */
data class DocumentState(val busy: Boolean = false, val error: JobError? = null)

/** What only this screen knows, as opposed to what's stored on the phone. */
private data class ScreenState(
    val live: Boolean = false,
    val message: JobError? = null,
    val uploads: List<PhotoUpload> = emptyList(),
    val loadError: JobError? = null,
)

/**
 * Jobs, clients and the team for one membership. The screens show the phone's copy of the
 * server's data with this phone's queued changes on top, so everything works without a
 * connection. Work on site (status, checklist, photos, signature) is queued and sent by the
 * [SyncEngine]; creating and editing jobs and clients needs a connection.
 */
class JobsViewModel(
    private val engine: SyncEngine,
    private val initialMembers: List<Member>,
) : ViewModel() {

    val membership: Membership get() = engine.membership
    private val repository get() = engine.repository
    private val store = Offline.store

    private val screen = MutableStateFlow(ScreenState())

    /** Reload requests; CONFLATED merges a burst of changes into one reload. */
    private val reloads = Channel<Unit>(Channel.CONFLATED)

    private val cachedWithCompany = combine(store.cached, store.company) { cached, company -> cached to company }

    private val stored = combine(cachedWithCompany, store.queue, store.photoFiles, engine.sending, screen) { (cached, company), queue, files, sending, ui ->
        val view = OfflineRules.applyQueued(cached.snapshot, queue, files)
        val waiting = queue.filter { it.state == QueueState.Pending }
        JobsState(
            loading = !cached.loaded && ui.loadError == null,
            jobs = view.jobs,
            clients = cached.clients,
            members = cached.members.ifEmpty { initialMembers },
            checklist = view.checklist,
            photos = view.photos,
            signatures = view.signatures,
            uploads = ui.uploads,
            loadError = ui.loadError.takeIf { !cached.loaded },
            live = ui.live,
            message = ui.message,
            waitingJobs = waiting.mapTo(HashSet()) { it.change.jobId },
            sync = SyncStatus(waiting.size, sending, OfflineRules.refusedGroups(queue, cached.snapshot.jobs)),
            company = company,
        )
    }

    /**
     * Collecting this (the screen being visible) keeps the live connection open. Five seconds after
     * the app goes to the background it closes; coming back reconnects and reloads.
     */
    val state: StateFlow<JobsState> = channelFlow {
        launch { stored.collect { send(it) } }
        launch { for (request in reloads) load() }
        reloads.trySend(Unit)
        repository.companyChanges(membership.companyId)
            .retryWhen { _, attempt ->
                screen.update { it.copy(live = false) }
                delay((1_000L shl attempt.coerceAtMost(5).toInt()))
                true
            }
            .collect { event ->
                when (event) {
                    LiveEvent.Connected -> {
                        screen.update { it.copy(live = true) }
                        engine.kick()
                        reloads.trySend(Unit)
                    }
                    LiveEvent.Disconnected -> screen.update { it.copy(live = false) }
                    LiveEvent.Changed -> reloads.trySend(Unit)
                }
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JobsState(members = initialMembers))

    private val _editor = MutableStateFlow(EditorState())
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    fun refresh() {
        reloads.trySend(Unit)
        engine.kick()
    }

    fun messageShown() = screen.update { it.copy(message = null) }

    fun resetEditor() {
        _editor.value = EditorState()
    }

    fun saveClient(id: String?, draft: ClientDraft, onSaved: (Client?) -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveOnline(onSaved) {
            val full = withPosition(id?.let { state.value.client(it) }, draft)
            if (id == null) {
                repository.createClient(full)
            } else {
                repository.updateClient(id, full)
                null
            }
        }
    }

    /**
     * Keeps the client's pin, or looks the address up when it changed or has no pin yet. When the
     * lookup finds nothing the client is saved anyway, without a pin, and the owner is told.
     */
    private suspend fun withPosition(existing: Client?, draft: ClientDraft): ClientDraft {
        val address = draft.address.trim()
        val changed = existing == null || existing.address.orEmpty().trim() != address
        val kept = if (changed) null else existing?.position
        if (address.isEmpty()) return draft.copy(latitude = null, longitude = null)
        if (kept != null) return draft.copy(latitude = kept.latitude, longitude = kept.longitude)
        if (!mapsAvailable) return draft.copy(latitude = null, longitude = null)
        val found = geocode(address)
        if (found == null) showMessage(JobError.NotPlaced)
        return draft.copy(latitude = found?.latitude, longitude = found?.longitude)
    }

    /** Moves a client's pin (owners, online). */
    fun setClientPosition(client: Client, position: LatLng, onSaved: () -> Unit) {
        saveOnline({ _: Unit -> onSaved() }) {
            repository.updateClient(
                client.id,
                ClientDraft(client.name, client.phone.orEmpty(), client.address.orEmpty(), position.latitude, position.longitude),
            )
        }
    }

    /** Owners only: turns the old link off and returns the new one in [onDone]. */
    fun newTrackingLink(job: Job, onDone: () -> Unit = {}) {
        saveOnline({ _: String -> onDone() }) { repository.newTrackingLink(job.id) }
    }

    /** Opens the share sheet with the tracking link and a short message. Works from the local copy. */
    fun shareTrackingLink(job: Job) {
        val token = job.trackingToken ?: return showMessage(JobError.Unknown)
        val company = state.value.company?.name ?: membership.companyName
        val message = ContactLinks.trackingMessage(state.value.client(job.clientId)?.name, company, ContactLinks.tracking(token))
        viewModelScope.launch { shareText(message.resolve()) }
    }

    /** [onSaved] gets the job's id (the new one when creating). */
    fun saveJob(id: String?, draft: JobDraft, onSaved: (String) -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveOnline(onSaved) {
            if (id == null) {
                repository.createJob(draft)
            } else {
                repository.updateJob(id, draft)
                id
            }
        }
    }

    fun setStatus(job: Job, target: JobStatus) {
        if (!JobRules.canChangeStatus(membership.role, membership.userId, job, target)) {
            return showMessage(JobError.StatusInvalid)
        }
        queue(job, Change.SetStatus(job.id, target.key))
    }

    fun setItemDone(job: Job, item: ChecklistItem, done: Boolean) {
        if (!Checklist.canTick(membership.role == Role.Owner, membership.userId, job)) return showMessage(JobError.JobClosed)
        queue(job, Change.SetItemDone(job.id, item.id, done, engine.now().toString()))
    }

    /** Owners only. Returns false when the text is invalid, so the field keeps what was typed. */
    fun addItem(jobId: String, text: String): Boolean {
        Checklist.validate(text)?.let { error ->
            showMessage(error)
            return false
        }
        val job = state.value.job(jobId) ?: return false
        val position = Checklist.nextPosition(state.value.checklistOf(jobId))
        queue(job, Change.AddItem(jobId, Uuid.random().toString(), text.trim(), position))
        return true
    }

    fun deleteItem(item: ChecklistItem) {
        val job = state.value.job(item.jobId) ?: return
        queue(job, Change.DeleteItem(item.jobId, item.id))
    }

    /**
     * Saves a photo on the phone and queues its upload; [readJpeg] compresses the picked file. A
     * placeholder shows while it's compressed.
     */
    fun addPhoto(job: Job, kind: PhotoKind, readJpeg: suspend () -> ByteArray) {
        if (!JobRules.canWorkOn(membership.role, membership.userId, job)) return showMessage(JobError.JobClosed)
        val upload = PhotoUpload(nextUploadId++, job.id, kind)
        screen.update { it.copy(uploads = it.uploads + upload) }
        viewModelScope.launch {
            try {
                engine.enqueuePhoto(job.id, job.title, kind, readJpeg())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                showMessage(JobError.PhotoFailed)
            } finally {
                screen.update { it.copy(uploads = it.uploads - upload) }
            }
        }
    }

    /** Owners only. */
    fun deletePhoto(photo: Photo) {
        val job = state.value.job(photo.jobId) ?: return
        queue(job, Change.DeletePhoto(photo.jobId, photo.id, photo.path))
    }

    /** [aspect] is the pad's width divided by its height. */
    fun saveSignature(job: Job, signerName: String, strokes: List<List<Point>>, aspect: Float, onSaved: () -> Unit) {
        if (!JobRules.canWorkOn(membership.role, membership.userId, job)) return editorFailed(JobError.JobClosed)
        SignaturePath.validate(signerName, strokes)?.let { return editorFailed(it) }
        val change = Change.SaveSignature(
            jobId = job.id,
            signerName = signerName.trim(),
            strokes = SignaturePath.encode(strokes),
            aspect = aspect.coerceIn(0.2f, 5f),
            signedAt = engine.now().toString(),
        )
        queue(job, change)
        onSaved()
    }

    // Quotes (owners, online) -------------------------------------------------------------------

    private val _quotes = MutableStateFlow(QuotesState())
    val quotes: StateFlow<QuotesState> = _quotes.asStateFlow()

    /** The business details to print, falling back to the company's name before the first reload. */
    val companyProfile: CompanyProfile get() = state.value.company ?: CompanyProfile(membership.companyName)

    fun loadQuotes(jobId: String) {
        if (membership.role != Role.Owner) return
        _quotes.update { if (it.jobId == jobId) it.copy(loading = true, error = null) else QuotesState(jobId, loading = true) }
        viewModelScope.launch {
            try {
                val list = repository.quotes(jobId)
                _quotes.update { if (it.jobId == jobId) QuotesState(jobId, list) else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toJobError().let { if (it == JobError.Network) JobError.NeedsConnection else it }
                _quotes.update { if (it.jobId == jobId) it.copy(loading = false, error = error) else it }
            }
        }
    }

    /** [id] was made when the form opened, so saving twice saves one quote. [onSaved] gets its number. */
    fun saveQuote(id: String, draft: QuoteDraft, onSaved: (Int) -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        saveOnline({ number: Int ->
            loadQuotes(draft.jobId)
            onSaved(number)
        }) { repository.saveQuote(id, draft) }
    }

    fun setQuoteStatus(quote: Quote, status: QuoteStatus) {
        quoteAction(quote.jobId) { repository.setQuoteStatus(quote.id, status) }
    }

    fun deleteQuote(quote: Quote, onDeleted: () -> Unit) {
        quoteAction(quote.jobId, onDeleted) { repository.deleteQuote(quote.id) }
    }

    private fun quoteAction(jobId: String, onDone: () -> Unit = {}, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toJobError()
                showMessage(if (error == JobError.Network) JobError.NeedsConnection else error)
            }
            loadQuotes(jobId)
        }
    }

    // Business details (owners, online) ---------------------------------------------------------

    /**
     * Saves the details. A [newLogo] is uploaded first under a new name, then the row points to it,
     * then the old file is deleted, so a failure never leaves the company without its logo.
     */
    fun saveCompany(draft: CompanyDraft, newLogo: ByteArray?, logoIsPng: Boolean, removeLogo: Boolean, onSaved: () -> Unit) {
        draft.validate()?.let { return editorFailed(it) }
        val companyId = membership.companyId
        val oldLogo = state.value.company?.logoPath
        saveOnline({ _: Unit -> onSaved() }) {
            val logoPath = when {
                newLogo != null -> repository.uploadLogo(companyId, newLogo, logoIsPng)
                removeLogo -> null
                else -> oldLogo
            }
            repository.updateCompany(companyId, draft, logoPath)
            if (oldLogo != null && oldLogo != logoPath) repository.deleteLogo(oldLogo)
            engine.refreshCompany()
        }
    }

    /** The logo as kept on this phone, for the business details form. */
    suspend fun cachedLogo(): ByteArray? = engine.cachedLogo()

    // PDFs --------------------------------------------------------------------------------------

    private val _documents = MutableStateFlow(DocumentState())
    val documents: StateFlow<DocumentState> = _documents.asStateFlow()

    fun documentErrorShown() = _documents.update { it.copy(error = null) }

    /** Shares the quote's PDF; sharing a draft marks it as sent. */
    fun shareQuote(quote: Quote) = makeQuote(quote, share = true)

    fun openQuote(quote: Quote) = makeQuote(quote, share = false)

    private fun makeQuote(quote: Quote, share: Boolean) {
        val job = state.value.job(quote.jobId) ?: return
        makeDocument(share, subject = UiText(Res.string.share_subject_quote, quote.label)) {
            engine.documents.quotePdf(companyProfile, quote, job, state.value.client(job.clientId))
        }?.let { sharing ->
            if (share && quote.status == QuoteStatus.Draft) {
                viewModelScope.launch {
                    sharing.join()
                    if (_documents.value.error == null) {
                        try {
                            repository.setQuoteStatus(quote.id, QuoteStatus.Sent)
                            loadQuotes(quote.jobId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // Only a label; the quote was shared either way.
                        }
                    }
                }
            }
        }
    }

    fun shareReport(job: Job) {
        makeDocument(share = true, subject = UiText(Res.string.share_subject_report, job.title)) {
            engine.documents.reportPdf(companyProfile, state.value, job)
        }
    }

    fun openReport(job: Job) {
        makeDocument(share = false, subject = null) { engine.documents.reportPdf(companyProfile, state.value, job) }
    }

    private fun makeDocument(share: Boolean, subject: UiText?, make: suspend () -> String): kotlinx.coroutines.Job? {
        if (_documents.value.busy) return null
        _documents.value = DocumentState(busy = true)
        return viewModelScope.launch {
            val error = try {
                val path = make()
                if (share) {
                    sharePdf(path, subject?.resolve().orEmpty())
                    null
                } else if (openPdf(path)) {
                    null
                } else {
                    JobError.NoPdfApp
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DocumentException) {
                e.error
            } catch (_: Exception) {
                JobError.PdfFailed
            }
            _documents.value = DocumentState(error = error)
        }
    }

    /** Forgets the changes the server refused for a job. */
    fun dismissRefused(jobId: String) {
        viewModelScope.launch { engine.dismissRefused(jobId) }
    }

    private var nextUploadId = 0L

    /** Queues a change; the screen shows it as soon as it's stored, and the engine sends it. */
    private fun queue(job: Job, change: Change) {
        viewModelScope.launch { engine.enqueue(change, job.title) }
    }

    private fun showMessage(error: JobError) = screen.update { it.copy(message = error) }

    private suspend fun load() {
        try {
            engine.refresh()
            screen.update { it.copy(loadError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            screen.update { it.copy(loadError = e.toJobError()) }
        }
    }

    private fun <T> saveOnline(onSaved: (T) -> Unit, action: suspend () -> T) {
        if (_editor.value.busy) return
        _editor.value = EditorState(busy = true)
        viewModelScope.launch {
            try {
                val result = action()
                // Reload before leaving the form, so the next screen already shows the change.
                load()
                _editor.value = EditorState()
                onSaved(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = e.toJobError()
                _editor.value = EditorState(error = if (error == JobError.Network) JobError.NeedsConnection else error)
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
