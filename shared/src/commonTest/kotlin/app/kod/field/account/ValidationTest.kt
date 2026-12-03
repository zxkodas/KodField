package app.kod.field.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ValidationTest {
    @Test
    fun emails() {
        assertTrue(Validation.isValidEmail("ana@climasur.com"))
        assertTrue(Validation.isValidEmail("  ana@clima.sur.com.ar "))
        assertFalse(Validation.isValidEmail("ana"))
        assertFalse(Validation.isValidEmail("ana@"))
        assertFalse(Validation.isValidEmail("@clima.com"))
        assertFalse(Validation.isValidEmail("ana@clima"))
        assertFalse(Validation.isValidEmail("ana@clima."))
        assertFalse(Validation.isValidEmail("ana@.com"))
        assertFalse(Validation.isValidEmail("a na@clima.com"))
        assertFalse(Validation.isValidEmail("ana@b@clima.com"))
    }

    @Test
    fun passwords() {
        assertFalse(Validation.isValidPassword("1234567"))
        assertTrue(Validation.isValidPassword("12345678"))
    }

    @Test
    fun names() {
        assertFalse(Validation.isValidName("   ", 60))
        assertTrue(Validation.isValidName(" Ana ", 60))
        assertFalse(Validation.isValidName("x".repeat(61), 60))
    }

    @Test
    fun inviteCodesAcceptCommonTypingVariations() {
        assertEquals("ABCDEFGH", Validation.normalizeInviteCode("abcd-efgh"))
        assertEquals("ABCDEFGH", Validation.normalizeInviteCode(" ABCD EFGH "))
        assertTrue(Validation.isValidInviteCode("abcd-efgh"))
        assertTrue(Validation.isValidInviteCode("K7M2-PQ9X"))
    }

    @Test
    fun inviteCodesRejectAmbiguousCharactersAndWrongLength() {
        assertFalse(Validation.isValidInviteCode("ABCDEFG"))
        assertFalse(Validation.isValidInviteCode("ABCDEFGHJ"))
        assertFalse(Validation.isValidInviteCode("ABCDEFG0"))
        assertFalse(Validation.isValidInviteCode("ABCDEFGI"))
        assertFalse(Validation.isValidInviteCode("ABCDEFG1"))
    }

    @Test
    fun businessNamesThatAreInviteCodesAreFlagged() {
        assertTrue(Validation.looksLikeInviteCode("ykec-q343"))
        assertTrue(Validation.looksLikeInviteCode("YKECQ343"))
        assertFalse(Validation.looksLikeInviteCode("Clima Sur Demo"))
        assertFalse(Validation.looksLikeInviteCode("Climatizacion"))
    }

    @Test
    fun inviteCodesAreShownInTwoGroups() {
        assertEquals("ABCD-EFGH", Validation.formatInviteCode("abcdefgh"))
        assertEquals("ABC", Validation.formatInviteCode("abc"))
    }
}
