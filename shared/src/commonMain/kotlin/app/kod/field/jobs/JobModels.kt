package app.kod.field.jobs

import app.kod.field.data.Role
import kotlin.time.Instant

data class Client(
    val id: String,
    val name: String,
    val phone: String?,
    val address: String?,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    val position: app.kod.field.map.LatLng? get() = if (latitude != null && longitude != null) app.kod.field.map.LatLng(latitude, longitude) else null
}

data class Job(
    val id: String,
    val clientId: String,
    val assignedTo: String?,
    val title: String,
    val description: String?,
    val start: Instant,
    val end: Instant,
    val status: JobStatus,
    val trackingToken: String? = null,
)

data class ChecklistItem(
    val id: String,
    val jobId: String,
    val text: String,
    val done: Boolean,
    val position: Int,
)

/** Checklist rules that mirror the database. */
object Checklist {
    const val MAX_TEXT = 200

    fun validate(text: String): JobError? =
        if (text.trim().length in 1..MAX_TEXT) null else JobError.InvalidItemText

    /** New items go at the end. */
    fun nextPosition(items: List<ChecklistItem>): Int = (items.maxOfOrNull { it.position } ?: -1) + 1

    /** "2/5", or null when the job has no checklist. */
    fun progress(items: List<ChecklistItem>): String? =
        if (items.isEmpty()) null else "${items.count { it.done }}/${items.size}"

    /** True when every item is ticked (or there are none). */
    fun isComplete(items: List<ChecklistItem>): Boolean = items.all { it.done }

    /** Whether this user may tick items on this job. The database checks the same. */
    fun canTick(isOwner: Boolean, userId: String, job: Job): Boolean =
        JobRules.canWorkOn(if (isOwner) Role.Owner else Role.Worker, userId, job)
}

/** What the client form sends. Blank optional fields are saved as empty (null). */
data class ClientDraft(
    val name: String,
    val phone: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    fun validate(): JobError? = when {
        name.trim().length !in 1..JobValidation.MAX_CLIENT_NAME -> JobError.InvalidClientName
        phone.trim().length > JobValidation.MAX_PHONE || !JobValidation.isValidPhone(phone) -> JobError.InvalidPhone
        address.trim().length > JobValidation.MAX_ADDRESS -> JobError.InvalidAddress
        else -> null
    }
}

/** What the job form sends. */
data class JobDraft(
    val clientId: String?,
    val assignedTo: String?,
    val title: String,
    val description: String,
    val start: Instant,
    val end: Instant,
) {
    fun validate(): JobError? = when {
        clientId == null -> JobError.NoClient
        title.trim().length !in 1..JobValidation.MAX_TITLE -> JobError.InvalidTitle
        description.trim().length > JobValidation.MAX_DESCRIPTION -> JobError.InvalidDescription
        end <= start -> JobError.InvalidWindow
        else -> null
    }
}

/** Limits that mirror the database checks, so most mistakes never reach the server. */
object JobValidation {
    const val MAX_CLIENT_NAME = 80
    const val MAX_PHONE = 40
    const val MAX_ADDRESS = 200
    const val MAX_TITLE = 120
    const val MAX_DESCRIPTION = 2000

    /** Empty, or digits with the usual separators: "+54 11 5555-0001", "(011) 4555 0001". */
    fun isValidPhone(phone: String): Boolean {
        val value = phone.trim()
        return value.isEmpty() ||
            (value.all { it.isDigit() || it in "+-() ." } && value.count { it.isDigit() } >= 6)
    }
}
