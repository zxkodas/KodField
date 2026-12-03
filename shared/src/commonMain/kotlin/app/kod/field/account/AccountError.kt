package app.kod.field.account

/** Errors the account screens show. Server errors are mapped by the stable keys the database and auth return. */
enum class AccountError(val message: String) {
    InvalidCredentials("Wrong email or password."),
    EmailTaken("There's already an account with this email. Sign in instead."),
    EmailNotConfirmed("Confirm your email first: open the link we sent you, then sign in."),
    WeakPassword("Pick a stronger password: at least ${Validation.MIN_PASSWORD_LENGTH} characters."),
    AlreadyMember("You're already part of a company."),
    NotOwner("Only the company owner can do that."),
    InviteInvalid("That code doesn't work. It may be wrong, already used, or expired. Ask for a new one."),
    InvalidName("Names can't be empty."),
    NameLooksLikeCode(
        "That business name looks like an invite code. To join a team, pick \"I have a code\". " +
            "To keep this name, tap Create again.",
    ),
    Network("Can't reach the server. Check your connection and try again."),
    Unknown("Something went wrong. Try again."),
    ;

    companion object {
        private val byKey = listOf(
            "invalid_credentials" to InvalidCredentials,
            "user_already_exists" to EmailTaken,
            "email_exists" to EmailTaken,
            "email_not_confirmed" to EmailNotConfirmed,
            "weak_password" to WeakPassword,
            "already_member" to AlreadyMember,
            "not_owner" to NotOwner,
            "invite_invalid" to InviteInvalid,
            "invalid_name" to InvalidName,
        )

        /** Finds the error key in a server error's text. */
        fun fromServerMessage(message: String?): AccountError {
            val text = message ?: return Unknown
            return byKey.firstOrNull { (key, _) -> text.contains(key) }?.second ?: Unknown
        }
    }
}
