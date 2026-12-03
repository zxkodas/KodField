package app.kod.field.jobs

import kotlin.time.Instant

data class Client(
    val id: String,
    val name: String,
    val phone: String?,
    val address: String?,
)

data class Job(
    val id: String,
    val clientId: String,
    val assignedTo: String?,
    val title: String,
    val description: String?,
    val start: Instant,
    val end: Instant,
    val status: JobStatus,
)

/** What the client form sends. Blank optional fields are saved as empty (null). */
data class ClientDraft(val name: String, val phone: String, val address: String) {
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
