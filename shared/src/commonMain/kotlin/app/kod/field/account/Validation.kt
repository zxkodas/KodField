package app.kod.field.account

/** Input rules shared by the screens. They mirror the database checks so most mistakes never reach the server. */
object Validation {
    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_COMPANY_NAME = 80
    const val MAX_PERSON_NAME = 60

    /** Same 32 symbols the database uses for invite codes: no I, O, 0 or 1. */
    private val inviteCode = Regex("^[A-HJ-NP-Z2-9]{8}$")

    fun isValidEmail(email: String): Boolean {
        val value = email.trim()
        val at = value.indexOf('@')
        return at > 0 &&
            at == value.lastIndexOf('@') &&
            value.indexOf('.', startIndex = at + 2) in (at + 2) until value.length - 1 &&
            value.none { it.isWhitespace() }
    }

    fun isValidPassword(password: String): Boolean = password.length >= MIN_PASSWORD_LENGTH

    fun isValidName(name: String, maxLength: Int): Boolean = name.trim().length in 1..maxLength

    /** Uppercases and drops spaces and dashes, so "abcd-efgh" and "ABCD EFGH" both work. */
    fun normalizeInviteCode(code: String): String = code.filter { it.isLetterOrDigit() }.uppercase()

    fun isValidInviteCode(code: String): Boolean = inviteCode.matches(normalizeInviteCode(code))

    /**
     * True when a business name would also be a valid invite code ("ykec-q343"). Someone typing that
     * as a business name most likely meant to join a team instead.
     */
    fun looksLikeInviteCode(name: String): Boolean = isValidInviteCode(name)

    /** "ABCDEFGH" -> "ABCD-EFGH", easier to read out loud or type. */
    fun formatInviteCode(code: String): String {
        val clean = normalizeInviteCode(code)
        return if (clean.length == 8) clean.substring(0, 4) + "-" + clean.substring(4) else clean
    }
}
