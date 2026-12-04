package app.kod.field.data.local

import app.kod.field.data.Member
import app.kod.field.data.Membership
import app.kod.field.data.Role
import app.kod.field.jobs.Change
import app.kod.field.jobs.ChecklistItem
import app.kod.field.jobs.Client
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.Photo
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.QueueState
import app.kod.field.jobs.QueuedChange
import app.kod.field.jobs.Signature
import app.kod.field.jobs.SignaturePath
import app.kod.field.jobs.Snapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** Everything the server last sent, plus the membership. */
data class Cached(
    val snapshot: Snapshot,
    val clients: List<Client>,
    val members: List<Member>,
    /** False until a full load from the server has finished once. */
    val loaded: Boolean,
)

/** The local database in the app's own types. */
class LocalStore(private val db: LocalDatabase) {
    private val cache = db.cache()
    private val outbox = db.outbox()

    val cached: Flow<Cached> = combine(
        combine(cache.jobs(), cache.checklist(), cache.photos(), cache.signatures()) { jobs, checklist, photos, signatures ->
            Snapshot(
                jobs = jobs.map { it.toJob() },
                checklist = checklist.map { ChecklistItem(it.id, it.jobId, it.text, it.done, it.position) },
                photos = photos.map { Photo(it.id, it.jobId, PhotoKind.fromKey(it.kind), it.path, it.url) },
                signatures = signatures.map {
                    Signature(it.jobId, it.signerName, SignaturePath.decode(it.strokes), it.aspect, Instant.parse(it.signedAt))
                },
            )
        },
        cache.clients(),
        cache.members(),
        cache.metaFlow(LOADED),
    ) { snapshot, clients, members, loaded ->
        Cached(
            snapshot = snapshot,
            clients = clients.map { Client(it.id, it.name, it.phone, it.address, it.latitude, it.longitude) },
            members = members.map { Member(it.userId, it.displayName, it.role.toRole()) },
            loaded = loaded != null,
        )
    }

    val queue: Flow<List<QueuedChange>> = outbox.queue().map { rows -> rows.map { it.toQueued() } }

    /** The local file of each queued photo, by photo id. */
    val photoFiles: Flow<Map<String, String>> = outbox.photos().map { rows -> rows.associate { it.photoId to it.file } }

    suspend fun queueOnce(): List<QueuedChange> = outbox.queueOnce().map { it.toQueued() }

    suspend fun replaceAll(
        jobs: List<Job>,
        clients: List<Client>,
        members: List<Member>,
        checklist: List<ChecklistItem>,
        photos: List<Photo>,
        signatures: List<Signature>,
    ) {
        cache.replaceAll(
            jobs = jobs.map {
                JobEntity(it.id, it.clientId, it.assignedTo, it.title, it.description, it.start.toString(), it.end.toString(), it.status.key, it.trackingToken)
            },
            clients = clients.map { ClientEntity(it.id, it.name, it.phone, it.address, it.latitude, it.longitude) },
            members = members.map { it.toEntity() },
            checklist = checklist.map { ChecklistEntity(it.id, it.jobId, it.text, it.done, it.position) },
            photos = photos.map { PhotoEntity(it.id, it.jobId, it.kind.key, it.path, it.url) },
            signatures = signatures.map {
                SignatureEntity(it.jobId, it.signerName, SignaturePath.encode(it.strokes), it.aspect, it.signedAt.toString())
            },
        )
        cache.putMeta(MetaEntity(LOADED, "1"))
    }

    // Membership ------------------------------------------------------------------------------

    /** The membership and team saved at the last online start, or null. */
    suspend fun membership(): Pair<Membership, List<Member>>? {
        val row = cache.membership() ?: return null
        val demo = cache.meta(DEMO_EXPIRES)?.takeIf { it.isNotEmpty() }
        val membership = Membership(row.userId, row.companyId, row.companyName, row.role.toRole(), row.displayName, demo)
        return membership to cache.membersOnce().map { Member(it.userId, it.displayName, it.role.toRole()) }
    }

    /** Saves the membership. A different user than last time starts from an empty database. */
    suspend fun saveMembership(membership: Membership, members: List<Member>, onNewUser: suspend () -> Unit) {
        val previous = cache.membership()
        if (previous != null && (previous.userId != membership.userId || previous.companyId != membership.companyId)) {
            onNewUser()
        }
        cache.putMembership(
            MembershipEntity(
                userId = membership.userId,
                companyId = membership.companyId,
                companyName = membership.companyName,
                role = if (membership.role == Role.Owner) "owner" else "worker",
                displayName = membership.displayName,
            ),
        )
        cache.putMeta(MetaEntity(DEMO_EXPIRES, membership.demoExpiresAt.orEmpty()))
        cache.replaceMembers(members.map { it.toEntity() })
    }

    // Business details ------------------------------------------------------------------------

    /** The business details from the last reload, or null before the first one. */
    val company: Flow<CompanyProfile?> = cache.metaFlow(COMPANY_PROFILE).map { it?.let(::decodeCompany) }

    suspend fun companyOnce(): CompanyProfile? = cache.meta(COMPANY_PROFILE)?.let(::decodeCompany)

    suspend fun saveCompany(profile: CompanyProfile) =
        cache.putMeta(MetaEntity(COMPANY_PROFILE, json.encodeToString(CompanyProfile.serializer(), profile)))

    /** The storage path of the logo file kept on this phone, or null. */
    suspend fun logoCachedPath(): String? = cache.meta(LOGO_CACHED_PATH)?.ifEmpty { null }

    suspend fun saveLogoCachedPath(path: String?) = cache.putMeta(MetaEntity(LOGO_CACHED_PATH, path.orEmpty()))

    private fun decodeCompany(text: String): CompanyProfile? =
        try {
            json.decodeFromString(CompanyProfile.serializer(), text)
        } catch (_: Exception) {
            null
        }

    // Clock -----------------------------------------------------------------------------------

    suspend fun clockOffset(): Long = cache.meta(CLOCK_OFFSET)?.toLongOrNull() ?: 0L

    suspend fun saveClockOffset(millis: Long) = cache.putMeta(MetaEntity(CLOCK_OFFSET, millis.toString()))

    // Outbox ----------------------------------------------------------------------------------

    suspend fun enqueue(change: Change, jobTitle: String) {
        outbox.insert(change.toEntity(jobTitle))
    }

    suspend fun enqueuePhoto(change: Change.AddPhoto, jobTitle: String, file: String) {
        outbox.enqueuePhoto(PhotoQueueEntity(change.photoId, change.jobId, file), change.toEntity(jobTitle))
    }

    suspend fun queuedPhoto(photoId: String): PhotoQueueEntity? = outbox.photo(photoId)

    suspend fun queuedPhotoFiles(): List<String> = outbox.photosOnce().map { it.file }

    suspend fun markUploaded(photoId: String) = outbox.markUploaded(photoId)

    suspend fun removeQueuedPhoto(photoId: String) = outbox.deletePhoto(photoId)

    suspend fun setState(seq: Long, state: QueueState, error: String? = null) = outbox.setState(seq, state.key, error)

    suspend fun delete(seqs: List<Long>) {
        if (seqs.isNotEmpty()) outbox.delete(seqs)
    }

    /** A small saved flag (for example "the notification question was asked"). */
    suspend fun flag(key: String): String? = cache.meta(key)

    suspend fun setFlag(key: String, value: String) = cache.putMeta(MetaEntity(key, value))

    /** Wipes everything: the copies, the queue and the membership. */
    suspend fun clearAll() {
        outbox.clearAll()
        cache.clearAll()
    }

    private fun Change.toEntity(jobTitle: String) =
        OutboxEntity(jobId = jobId, jobTitle = jobTitle, change = Change.encode(this), state = QueueState.Pending.key)

    private fun OutboxEntity.toQueued() =
        QueuedChange(seq, Change.decode(change), QueueState.fromKey(state), jobTitle, error)

    private fun JobEntity.toJob() = Job(
        id = id,
        clientId = clientId,
        assignedTo = assignedTo,
        title = title,
        description = description,
        start = Instant.parse(start),
        end = Instant.parse(end),
        status = JobStatus.fromKey(status),
        trackingToken = trackingToken,
    )

    private fun Member.toEntity() = MemberEntity(userId, displayName, if (role == Role.Owner) "owner" else "worker")

    private fun String.toRole() = if (this == "owner") Role.Owner else Role.Worker

    private companion object {
        const val LOADED = "loaded"
        const val DEMO_EXPIRES = "demo_expires_at"
        const val CLOCK_OFFSET = "clock_offset_ms"
        const val COMPANY_PROFILE = "company_profile"
        const val LOGO_CACHED_PATH = "logo_cached_path"
        val json = Json { ignoreUnknownKeys = true }
    }
}
