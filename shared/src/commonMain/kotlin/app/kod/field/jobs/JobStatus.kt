package app.kod.field.jobs

import app.kod.field.data.Role

/**
 * A job's progress. Mirrors the database rules (see the jobs migration): the status only moves
 * forward, steps may be skipped, only owners cancel, and done and cancelled are final.
 */
enum class JobStatus(val key: String, val label: String) {
    Scheduled("scheduled", "Scheduled"),
    OnTheWay("on_the_way", "On the way"),
    InProgress("in_progress", "In progress"),
    Done("done", "Done"),
    Cancelled("cancelled", "Cancelled"),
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
    val actionLabel: String
        get() = when (this) {
            Scheduled -> "Schedule"
            OnTheWay -> "I'm on my way"
            InProgress -> "Start the job"
            Done -> "Finish the job"
            Cancelled -> "Cancel the job"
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
