package app.kod.field.jobs

/** Errors the job and client screens show. Server errors are mapped by the stable keys in the jobs migration. */
enum class JobError(val message: String) {
    NotFound("That job is no longer available. It may have been reassigned."),
    StatusInvalid("That status change isn't allowed. The list has been refreshed."),
    NotOwner("Only the company owner can do that."),
    InvalidTitle("Give the job a short title (up to ${JobValidation.MAX_TITLE} characters)."),
    InvalidDescription("The notes are too long (up to ${JobValidation.MAX_DESCRIPTION} characters)."),
    InvalidWindow("The job has to end after it starts."),
    NoClient("Pick a client for the job, or add one first."),
    InvalidClientName("Give the client a name (up to ${JobValidation.MAX_CLIENT_NAME} characters)."),
    InvalidPhone("That phone number doesn't look right."),
    InvalidAddress("The address is too long (up to ${JobValidation.MAX_ADDRESS} characters)."),
    ClientInvalid("That client can't be used. It may have been removed."),
    AssigneeInvalid("That person isn't on the team anymore. Pick someone else."),
    SignedOut("Your session ended. Sign in again."),
    Network("Can't reach the server. Check your connection and try again."),
    Unknown("Something went wrong. Try again."),
    ;

    companion object {
        private val byKey = listOf(
            "job_not_found" to NotFound,
            "status_invalid" to StatusInvalid,
            "not_owner" to NotOwner,
            "invalid_title" to InvalidTitle,
            "invalid_description" to InvalidDescription,
            "invalid_window" to InvalidWindow,
            "invalid_client_name" to InvalidClientName,
            "invalid_phone" to InvalidPhone,
            "invalid_address" to InvalidAddress,
            "client_invalid" to ClientInvalid,
            "assignee_invalid" to AssigneeInvalid,
            "not_signed_in" to SignedOut,
        )

        /** Finds the error key in a server error's text. */
        fun fromServerMessage(message: String?): JobError {
            val text = message ?: return Unknown
            return byKey.firstOrNull { (key, _) -> text.contains(key) }?.second ?: Unknown
        }
    }
}
