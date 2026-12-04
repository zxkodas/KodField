package app.kod.field.jobs

import app.kod.field.data.Role
import app.kod.field.resources.*
import org.jetbrains.compose.resources.StringResource

/**
 * A job's progress. Mirrors the database rules (see the jobs migration): the status only moves
 * forward, steps may be skipped, only owners cancel, and done and cancelled are final.
 */
enum class JobStatus(val key: String, val label: StringResource) {
    Scheduled("scheduled", Res.string.status_scheduled),
    OnTheWay("on_the_way", Res.string.status_on_the_way),
    InProgress("in_progress", Res.string.status_in_progress),
    Done("done", Res.string.status_done),
    Cancelled("cancelled", Res.string.status_cancelled),
    ;

    val isFinal: Boolean get() = this == Done || this == Cancelled

    fun canMoveTo(target: JobStatus): Boolean = when {
        isFinal || target == this -> false
        target == Cancelled -> true
        else -> target.ordinal > ordinal
    }

    /** The next step in the normal flow, or null once the job is finished. */
    val next: JobStatus?
        get() = when (this) {
            Scheduled -> OnTheWay
            OnTheWay -> InProgress
            InProgress -> Done
            Done, Cancelled -> null
        }

    /** The button that moves a job to this status. */
    val actionLabel: StringResource
        get() = when (this) {
            Scheduled -> Res.string.action_schedule
            OnTheWay -> Res.string.action_on_my_way
            InProgress -> Res.string.action_start_job
            Done -> Res.string.action_finish_job
            Cancelled -> Res.string.action_cancel_job
        }

    /** The owner's button: "Mark as done". */
    val markAsLabel: StringResource
        get() = when (this) {
            Scheduled -> Res.string.mark_as_scheduled
            OnTheWay -> Res.string.mark_as_on_the_way
            InProgress -> Res.string.mark_as_in_progress
            Done -> Res.string.mark_as_done
            Cancelled -> Res.string.mark_as_cancelled
        }

    /** What an empty list filtered by this status says. */
    val emptyLabel: StringResource
        get() = when (this) {
            Scheduled -> Res.string.jobs_empty_scheduled
            OnTheWay -> Res.string.jobs_empty_on_the_way
            InProgress -> Res.string.jobs_empty_in_progress
            Done -> Res.string.jobs_empty_done
            Cancelled -> Res.string.jobs_empty_cancelled
        }

    companion object {
        fun fromKey(key: String): JobStatus =
            entries.firstOrNull { it.key == key } ?: error("Unknown job status: $key")
    }
}

object JobRules {
    /**
     * Whether [userId] may add work to [job] (tick the checklist, add photos, get the signature):
     * owners always, the assigned worker while the job is open. The database checks the same.
     */
    fun canWorkOn(role: Role, userId: String, job: Job): Boolean =
        role == Role.Owner || (job.assignedTo == userId && !job.status.isFinal)

    /** Whether [userId] with [role] may move [job] to [target]. The database checks the same. */
    fun canChangeStatus(role: Role, userId: String, job: Job, target: JobStatus): Boolean {
        if (!job.status.canMoveTo(target)) return false
        return when (role) {
            Role.Owner -> true
            Role.Worker -> job.assignedTo == userId && target != JobStatus.Cancelled
        }
    }
}
