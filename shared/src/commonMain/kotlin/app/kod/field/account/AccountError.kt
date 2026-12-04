package app.kod.field.account

import app.kod.field.UiText
import app.kod.field.resources.*
import org.jetbrains.compose.resources.StringResource

/** Errors the account screens show. Server errors are mapped by the stable keys the database and auth return. */
enum class AccountError(val text: StringResource, val args: List<Any> = emptyList()) {
    InvalidCredentials(Res.string.account_error_invalid_credentials),
    EmailTaken(Res.string.account_error_email_taken),
    EmailNotConfirmed(Res.string.account_error_email_not_confirmed),
    WeakPassword(Res.string.account_error_weak_password, listOf(Validation.MIN_PASSWORD_LENGTH)),
    AlreadyMember(Res.string.account_error_already_member),
    NotOwner(Res.string.error_not_owner),
    DemoOnly(Res.string.account_error_demo_only),
    DemoLimit(Res.string.account_error_demo_limit),
    DemoWaitSync(Res.string.account_error_demo_wait_sync),
    InviteInvalid(Res.string.account_error_invite_invalid),
    InvalidName(Res.string.account_error_invalid_name),
    NameLooksLikeCode(Res.string.account_error_name_looks_like_code),
    Network(Res.string.error_network),
    Unknown(Res.string.error_unknown),
    ;

    val message: UiText get() = UiText(text, args)

    companion object {
        private val byKey = listOf(
            "invalid_credentials" to InvalidCredentials,
            "user_already_exists" to EmailTaken,
            "email_exists" to EmailTaken,
            "email_not_confirmed" to EmailNotConfirmed,
            "weak_password" to WeakPassword,
            "already_member" to AlreadyMember,
            "not_owner" to NotOwner,
            "demo_only" to DemoOnly,
            "demo_limit" to DemoLimit,
            "demo_worker_taken" to DemoLimit,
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
