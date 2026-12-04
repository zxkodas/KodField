package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * A change made on this phone, queued until the server confirms it. Every change is safe to send
 * twice (see the offline sync migration), and the changes of one job are sent in the order they
 * were made, so a job is never finished before its photos and signature arrive.
 */
@Serializable
sealed interface Change {
    val jobId: String

    @Serializable @SerialName("status")
    data class SetStatus(override val jobId: String, val status: String) : Change

    @Serializable @SerialName("tick")
    data class SetItemDone(override val jobId: String, val itemId: String, val done: Boolean, val changedAt: String) : Change

    @Serializable @SerialName("add_item")
    data class AddItem(override val jobId: String, val itemId: String, val text: String, val position: Int) : Change

    @Serializable @SerialName("delete_item")
    data class DeleteItem(override val jobId: String, val itemId: String) : Change

    /** The file waits in the photo queue until it's uploaded. */
    @Serializable @SerialName("add_photo")
    data class AddPhoto(override val jobId: String, val photoId: String, val kind: String, val path: String) : Change

    @Serializable @SerialName("delete_photo")
    data class DeletePhoto(override val jobId: String, val photoId: String, val path: String) : Change

    @Serializable @SerialName("signature")
    data class SaveSignature(
        override val jobId: String,
        val signerName: String,
        val strokes: String,
        val aspect: Float,
        val signedAt: String,
    ) : Change

    /** How the change is listed when the server refuses it. */
    val label: UiText
        get() = when (this) {
            is SetStatus -> UiText(JobStatus.fromKey(status).actionLabel)
            is SetItemDone -> UiText(if (done) Res.string.change_tick else Res.string.change_untick)
            is AddItem -> UiText(Res.string.change_new_item, text)
            is DeleteItem -> UiText(Res.string.change_removed_item)
            is AddPhoto -> UiText(if (PhotoKind.fromKey(kind) == PhotoKind.Before) Res.string.change_photo_before else Res.string.change_photo_after)
            is DeletePhoto -> UiText(Res.string.change_deleted_photo)
            is SaveSignature -> UiText(Res.string.change_signature)
        }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun encode(change: Change): String = json.encodeToString(serializer(), change)
        fun decode(text: String): Change = json.decodeFromString(serializer(), text)
    }
}

enum class QueueState(val key: String) {
    /** Not sent yet, or sending failed for a reason that may pass (no signal). */
    Pending("pending"),
    /** The server confirmed it; kept on screen until the next reload includes it. */
    Sent("sent"),
    /** The server refused it for good; listed until the user dismisses it. */
    Refused("refused"),
    ;

    companion object {
        fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: Pending
    }
}

data class QueuedChange(
    val seq: Long,
    val change: Change,
    val state: QueueState,
    /** The job's title when the change was made, to list it even if the job is gone. */
    val jobTitle: String,
    /** Why the server refused it (a [JobError] name). */
    val error: String? = null,
)

/** What the server has, as last loaded. */
data class Snapshot(
    val jobs: List<Job> = emptyList(),
    val checklist: List<ChecklistItem> = emptyList(),
    val photos: List<Photo> = emptyList(),
    val signatures: List<Signature> = emptyList(),
)

/** Changes the server refused, for one job. */
data class RefusedGroup(val jobId: String, val jobTitle: String, val reason: UiText, val items: List<UiText>)

object OfflineRules {

    /**
     * The server's data with this phone's waiting changes on top, which is what the screens show.
     * [photoFiles] has the local file of each queued photo, by photo id.
     */
    fun applyQueued(base: Snapshot, queue: List<QueuedChange>, photoFiles: Map<String, String>): Snapshot =
        queue.asSequence()
            .filter { it.state != QueueState.Refused }
            .sortedBy { it.seq }
            .fold(base) { snapshot, queued -> snapshot.apply(queued.change, photoFiles) }

    private fun Snapshot.apply(change: Change, photoFiles: Map<String, String>): Snapshot = when (change) {
        is Change.SetStatus -> {
            val target = JobStatus.fromKey(change.status)
            // Forward only, like the server: a step the job is already past changes nothing.
            copy(jobs = jobs.map { if (it.id == change.jobId && it.status.canMoveTo(target)) it.copy(status = target) else it })
        }
        is Change.SetItemDone ->
            copy(checklist = checklist.map { if (it.id == change.itemId) it.copy(done = change.done) else it })
        is Change.AddItem ->
            if (checklist.any { it.id == change.itemId }) {
                this
            } else {
                copy(checklist = (checklist + ChecklistItem(change.itemId, change.jobId, change.text.trim(), false, change.position)))
            }
        is Change.DeleteItem -> copy(checklist = checklist.filterNot { it.id == change.itemId })
        is Change.AddPhoto ->
            if (photos.any { it.id == change.photoId }) {
                this
            } else {
                val photo = Photo(
                    id = change.photoId,
                    jobId = change.jobId,
                    kind = PhotoKind.fromKey(change.kind),
                    path = change.path,
                    url = null,
                    localFile = photoFiles[change.photoId],
                    waiting = true,
                )
                copy(photos = photos + photo)
            }
        is Change.DeletePhoto -> copy(photos = photos.filterNot { it.id == change.photoId })
        is Change.SaveSignature -> {
            val signedAt = Instant.parse(change.signedAt)
            val current = signatures.firstOrNull { it.jobId == change.jobId }
            if (current != null && current.signedAt >= signedAt) {
                this
            } else {
                val signature = Signature(change.jobId, change.signerName.trim(), SignaturePath.decode(change.strokes), change.aspect, signedAt)
                copy(signatures = signatures.filterNot { it.jobId == change.jobId } + signature)
            }
        }
    }

    /**
     * What to send next: per job, the waiting changes in the order they were made. Jobs don't wait
     * for each other.
     */
    fun lanes(queue: List<QueuedChange>): List<List<QueuedChange>> =
        queue.filter { it.state == QueueState.Pending }
            .sortedBy { it.seq }
            .groupBy { it.change.jobId }
            .values
            .toList()

    /** What happened to one attempt to send a change. */
    enum class Outcome { Saved, Refused, TryLater }

    /**
     * Sorts a failed attempt. No connection, timeouts, server trouble and an expired session pass
     * by themselves, so they're tried again. An error the database raised on purpose (one of its
     * stable keys) or another refusal won't change by retrying.
     */
    fun classify(networkError: Boolean, httpStatus: Int?, message: String?): Outcome {
        if (networkError) return Outcome.TryLater
        val text = message.orEmpty()
        if (JobError.fromServerMessage(text) != JobError.Unknown) {
            return if (JobError.fromServerMessage(text) == JobError.SignedOut) Outcome.TryLater else Outcome.Refused
        }
        // Storage refuses an upload to a closed job through its row-level security policy.
        if (text.contains("row-level security", ignoreCase = true)) return Outcome.Refused
        return when {
            httpStatus == null -> Outcome.TryLater
            httpStatus == 401 || httpStatus == 404 || httpStatus == 408 || httpStatus == 429 || httpStatus >= 500 -> Outcome.TryLater
            httpStatus in 400..499 -> Outcome.Refused
            else -> Outcome.TryLater
        }
    }

    /** True when a photo upload failed because the file is already there: a repeat of an upload that worked. */
    fun isDuplicateUpload(httpStatus: Int?, message: String?): Boolean {
        val text = message.orEmpty()
        return httpStatus == 409 || text.contains("Duplicate", ignoreCase = true) || text.contains("already exists", ignoreCase = true)
    }

    /**
     * Refused changes grouped by job, with the likeliest reason taken from what the server says
     * about the job now.
     */
    fun refusedGroups(queue: List<QueuedChange>, jobs: List<Job>): List<RefusedGroup> =
        queue.filter { it.state == QueueState.Refused }
            .sortedBy { it.seq }
            .groupBy { it.change.jobId }
            .map { (jobId, changes) ->
                val job = jobs.firstOrNull { it.id == jobId }
                val firstError = changes.firstNotNullOfOrNull { it.error }
                    ?.let { name -> JobError.entries.firstOrNull { it.name == name } }
                val reason = when {
                    job == null -> UiText(Res.string.refused_job_removed)
                    job.status == JobStatus.Cancelled -> UiText(Res.string.refused_cancelled)
                    job.status == JobStatus.Done -> UiText(Res.string.refused_done)
                    firstError != null -> firstError.message
                    else -> JobError.Unknown.message
                }
                RefusedGroup(jobId, job?.title ?: changes.first().jobTitle, reason, changes.map { it.change.label })
            }

    /**
     * The server's time now, given the gap measured at the last sync. Queued changes carry it, so
     * a phone with a wrong clock doesn't win or lose conflicts it shouldn't.
     */
    fun serverTime(deviceNow: Instant, offsetMillis: Long): Instant =
        Instant.fromEpochMilliseconds(deviceNow.toEpochMilliseconds() + offsetMillis)

    /** The gap between the server's clock and this phone's, from one request's start, end and answer. */
    fun clockOffset(sentAt: Instant, receivedAt: Instant, serverTime: Instant): Long {
        val middle = (sentAt.toEpochMilliseconds() + receivedAt.toEpochMilliseconds()) / 2
        return serverTime.toEpochMilliseconds() - middle
    }
}
