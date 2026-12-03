package app.kod.field.account

import kotlin.test.Test
import kotlin.test.assertEquals

class AccountErrorTest {
    @Test
    fun databaseKeysMapToTheirErrors() {
        assertEquals(AccountError.InviteInvalid, AccountError.fromServerMessage("invite_invalid"))
        assertEquals(AccountError.AlreadyMember, AccountError.fromServerMessage("already_member\nURL: https://x/rest/v1/rpc/join_company"))
        assertEquals(AccountError.NotOwner, AccountError.fromServerMessage("not_owner"))
        assertEquals(AccountError.InvalidName, AccountError.fromServerMessage("invalid_name"))
    }

    @Test
    fun authKeysMapToTheirErrors() {
        assertEquals(AccountError.InvalidCredentials, AccountError.fromServerMessage("invalid_credentials (Invalid login credentials)"))
        assertEquals(AccountError.EmailTaken, AccountError.fromServerMessage("user_already_exists"))
        assertEquals(AccountError.EmailNotConfirmed, AccountError.fromServerMessage("email_not_confirmed"))
        assertEquals(AccountError.WeakPassword, AccountError.fromServerMessage("weak_password"))
    }

    @Test
    fun anythingElseIsUnknown() {
        assertEquals(AccountError.Unknown, AccountError.fromServerMessage(null))
        assertEquals(AccountError.Unknown, AccountError.fromServerMessage("boom"))
    }
}
