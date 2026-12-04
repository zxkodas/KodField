package app.kod.field.data

import app.kod.field.data.local.LocalStore
import app.kod.field.data.local.LogoFile
import app.kod.field.data.local.PhotoFiles
import app.kod.field.data.local.networkAvailable
import app.kod.field.data.local.openLocalDatabase
import app.kod.field.jobs.Change
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.JobError
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.OfflineRules
import app.kod.field.jobs.OfflineRules.Outcome
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.QueueState
import app.kod.field.jobs.QueuedChange
import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Sends this phone's queued changes and keeps the local copy of the server's data current. It
 * lives as long as the app process, not a screen, so leaving a screen never stops a sync.
 *
 * Each job's changes go out in order, one at a time; different jobs go out side by side. A change
 * leaves the queue only after the server confirmed it and a reload shows it, so the screen never
 * flickers back, and a change sent again after a crash is harmless (every server call is safe to
 * repeat).
 */
class SyncEngine internal constructor(
    val membership: Membership,
    val repository: JobsRepository,
    private val store: LocalStore,
    private val files: PhotoFiles,
    private val logo: LogoFile,
    private val scope: CoroutineScope,
) {
    /** Quote and report PDFs. */
    val documents = Documents(repository, files, logo)

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val refreshLock = Mutex()
    private var loop: Job? = null

    /** Server time minus phone time, measured at each reload. */
    private var clockOffset = 0L

    private val _sending = MutableStateFlow(false)
    /** True while changes are going out. */
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    internal fun start() {
        if (loop != null) return
        loop = scope.launch {
            clockOffset = store.clockOffset()
            files.deleteAllExcept(store.queuedPhotoFiles())
            launch { networkAvailable().collect { kick() } }
            run()
        }
    }

    internal fun stop() {
        loop?.cancel()
        loop = null
    }

    /** Try sending now (a change was queued, or the connection came back). */
    fun kick() {
        wake.trySend(Unit)
    }

    /** The server's time now, as best this phone knows it. */
    fun now(): Instant = OfflineRules.serverTime(Clock.System.now(), clockOffset)

    suspend fun enqueue(change: Change, jobTitle: String) {
        store.enqueue(change, jobTitle)
        kick()
    }

    /** Saves the photo's file, then queues it. The file stays until the server has the photo. */
    suspend fun enqueuePhoto(jobId: String, jobTitle: String, kind: PhotoKind, jpeg: ByteArray) {
        val photoId = Uuid.random().toString()
        val file = files.write(photoId, jpeg)
        val change = Change.AddPhoto(jobId, photoId, kind.key, "${membership.companyId}/$jobId/$photoId.jpg")
        store.enqueuePhoto(change, jobTitle, file)
        kick()
    }

    /** Forgets the refused changes of a job, and the files of its refused photos. */
    suspend fun dismissRefused(jobId: String) {
        val refused = store.queueOnce().filter { it.state == QueueState.Refused && it.change.jobId == jobId }
        refused.forEach { forgetPhoto(it.change) }
        store.delete(refused.map { it.seq })
    }

    /**
     * Loads everything the user may see and replaces the local copy. Throws when the server
     * can't be reached; the copy stays as it was.
     */
    suspend fun refresh() = refreshLock.withLock {
        coroutineScope {
            // All at once: they don't depend on each other, and one at a time made startup slow.
            val jobs = async { repository.jobs() }
            val clients = async { repository.clients() }
            val members = async { repository.members(membership.companyId) }
            val checklist = async { repository.checklist() }
            val photos = async { repository.photos() }
            val signatures = async { repository.signatures() }
            // Business details are extra: failing to load them never fails the reload.
            val company = async { loadCompany() }
            val offset = async {
                val sentAt = Clock.System.now()
                val serverTime = repository.serverNow()
                OfflineRules.clockOffset(sentAt, Clock.System.now(), serverTime)
            }
            store.replaceAll(jobs.await(), clients.await(), members.await(), checklist.await(), photos.await(), signatures.await())
            clockOffset = offset.await()
            store.saveClockOffset(clockOffset)
            company.await()?.let { cacheCompany(it) }
        }
    }

    /** The logo file kept on this phone, or null. */
    suspend fun cachedLogo(): ByteArray? = logo.read()

    /** Reloads only the business details and logo (after the owner edits them). */
    suspend fun refreshCompany() {
        cacheCompany(repository.company(membership.companyId))
    }

    private suspend fun loadCompany(): CompanyProfile? =
        try {
            repository.company(membership.companyId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /** Saves the details and keeps the logo file in step with them. A failed logo download is tried at the next reload. */
    private suspend fun cacheCompany(profile: CompanyProfile) {
        store.saveCompany(profile)
        val path = profile.logoPath
        if (path == null) {
            logo.delete()
            store.saveLogoCachedPath(null)
            return
        }
        if (path == store.logoCachedPath() && logo.exists()) return
        try {
            logo.write(repository.downloadLogo(path))
            store.saveLogoCachedPath(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    // Sending -----------------------------------------------------------------------------------

    private suspend fun run() {
        var retryIn = RETRY_FIRST
        while (true) {
            val done = try {
                drain()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (done) {
                retryIn = RETRY_FIRST
                wake.receive()
            } else {
                withTimeoutOrNull(retryIn) { wake.receive() }
                retryIn = (retryIn * 2).coerceAtMost(RETRY_MAX)
            }
        }
    }

    /** Sends what's waiting. Returns false when something must be tried again later. */
    private suspend fun drain(): Boolean {
        val lanes = OfflineRules.lanes(store.queueOnce())
        var finished = true
        if (lanes.isNotEmpty()) {
            _sending.value = true
            try {
                finished = coroutineScope { lanes.map { lane -> async { sendLane(lane) } }.awaitAll() }.all { it }
            } finally {
                _sending.value = false
            }
        }
        val sent = store.queueOnce().filter { it.state == QueueState.Sent }
        if (sent.isNotEmpty()) {
            try {
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return false
            }
            // The reload has them now, so they can leave the queue.
            sent.forEach { cachePhoto(it.change) }
            store.delete(sent.map { it.seq })
        }
        return finished
    }

    /** One job's changes, in order. Stops at the first one that must wait for a connection. */
    private suspend fun sendLane(lane: List<QueuedChange>): Boolean {
        for (queued in lane) {
            val (outcome, error) = attempt(queued.change)
            when (outcome) {
                Outcome.Saved -> store.setState(queued.seq, QueueState.Sent)
                Outcome.Refused -> store.setState(queued.seq, QueueState.Refused, error?.name)
                Outcome.TryLater -> return false
            }
        }
        return true
    }

    private suspend fun attempt(change: Change): Pair<Outcome, JobError?> =
        try {
            send(change)
            Outcome.Saved to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: MissingPhotoFile) {
            Outcome.Refused to JobError.PhotoFailed
        } catch (e: Exception) {
            val network = e is HttpRequestException || e is HttpRequestTimeoutException
            val outcome = OfflineRules.classify(network, (e as? RestException)?.statusCode, e.message)
            val error = JobError.fromServerMessage(e.message).takeIf { it != JobError.Unknown }
                ?: if (e.message.orEmpty().contains("row-level security", ignoreCase = true)) JobError.JobClosed else JobError.Unknown
            outcome to error
        }

    private suspend fun send(change: Change) {
        when (change) {
            is Change.SetStatus -> repository.setStatus(change.jobId, JobStatus.fromKey(change.status))
            is Change.SetItemDone -> repository.setChecklistItemDone(change.itemId, change.done, Instant.parse(change.changedAt))
            is Change.AddItem -> repository.addChecklistItem(change.itemId, change.jobId, change.text, change.position)
            is Change.DeleteItem -> repository.deleteChecklistItem(change.itemId)
            is Change.AddPhoto -> sendPhoto(change)
            is Change.DeletePhoto -> repository.deletePhoto(change.photoId, change.path)
            is Change.SaveSignature -> repository.saveSignature(
                change.jobId,
                change.signerName,
                change.strokes,
                change.aspect,
                Instant.parse(change.signedAt),
            )
        }
    }

    /** Uploads the file (once), then records it. */
    private suspend fun sendPhoto(change: Change.AddPhoto) {
        val queued = store.queuedPhoto(change.photoId)
        if (queued != null && !queued.uploaded) {
            val jpeg = files.read(queued.file) ?: throw MissingPhotoFile()
            try {
                repository.uploadPhoto(change.path, jpeg)
            } catch (e: RestException) {
                if (!OfflineRules.isDuplicateUpload(e.statusCode, e.message)) throw e
            }
            store.markUploaded(change.photoId)
        }
        repository.recordPhoto(change.photoId, change.jobId, PhotoKind.fromKey(change.kind), change.path)
    }

    /** After an upload: keep the image in the image cache, then drop the local file. */
    private suspend fun cachePhoto(change: Change) {
        if (change !is Change.AddPhoto) return
        val queued = store.queuedPhoto(change.photoId) ?: return
        files.putInImageCache(change.path, queued.file)
        forgetPhoto(change)
    }

    private suspend fun forgetPhoto(change: Change) {
        if (change !is Change.AddPhoto) return
        store.queuedPhoto(change.photoId)?.let { files.delete(it.file) }
        store.removeQueuedPhoto(change.photoId)
    }

    private class MissingPhotoFile : Exception("The photo's file is missing")

    private companion object {
        const val RETRY_FIRST = 2_000L
        const val RETRY_MAX = 60_000L
    }
}

/** The local database, photo files and sync engine, one each for the whole app. */
object Offline {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store: LocalStore by lazy { LocalStore(openLocalDatabase()) }
    private val files: PhotoFiles by lazy { PhotoFiles() }
    private val logo: LogoFile by lazy { LogoFile() }
    private var engine: SyncEngine? = null

    /**
     * The engine for this membership, started. A different user or company gets a new one. Called
     * on the main thread only.
     */
    fun engine(membership: Membership): SyncEngine {
        val current = engine
        if (current != null && current.membership.userId == membership.userId && current.membership.companyId == membership.companyId) {
            return current
        }
        current?.stop()
        val created = SyncEngine(membership, JobsRepository(Backend.client), store, files, logo, scope)
        engine = created
        created.start()
        return created
    }

    /** Stops syncing and wipes everything on this phone (on sign-out or a different user). */
    suspend fun clear() {
        engine?.stop()
        engine = null
        store.clearAll()
        files.deleteAllExcept(emptyList())
        logo.delete()
    }
}
