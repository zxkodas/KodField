package app.kod.field.jobs

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompanyTest {
    private val draft = CompanyDraft("Clima Sur", "+54 11 5555-0000", "info@climasur.com", "Av. Siempre Viva 742", "30-71234567-8", Currency.ARS)

    @Test
    fun completeDetailsAreValid() {
        assertNull(draft.validate())
        assertNull(CompanyDraft("Clima Sur", "", "", "", "", Currency.USD).validate())
    }

    @Test
    fun eachFieldIsChecked() {
        assertEquals(JobError.InvalidBusinessName, draft.copy(name = " ").validate())
        assertEquals(JobError.InvalidBusinessName, draft.copy(name = "x".repeat(81)).validate())
        assertEquals(JobError.InvalidPhone, draft.copy(phone = "call me").validate())
        assertEquals(JobError.InvalidEmail, draft.copy(email = "info@climasur").validate())
        assertEquals(JobError.InvalidEmail, draft.copy(email = "a b@c.com").validate())
        assertEquals(JobError.InvalidAddress, draft.copy(address = "x".repeat(201)).validate())
        assertEquals(JobError.InvalidTaxId, draft.copy(taxId = "x".repeat(31)).validate())
    }

    @Test
    fun emailsLookLikeEmails() {
        assertTrue(CompanyValidation.isValidEmail(" info@climasur.com.ar "))
        assertTrue(CompanyValidation.isValidEmail(""))
        assertFalse(CompanyValidation.isValidEmail("@climasur.com"))
        assertFalse(CompanyValidation.isValidEmail("a@b@c.com"))
        assertFalse(CompanyValidation.isValidEmail("x".repeat(115) + "@a.com"))
    }

    @Test
    fun theCachedCopyRoundTrips() {
        val profile = CompanyProfile("Clima Sur", "123456", null, "Calle 1", null, Currency.EUR, "c/logo.png")
        assertEquals(profile, Json.decodeFromString<CompanyProfile>(Json.encodeToString(profile)))
        assertEquals(CompanyProfile("Clima Sur"), Json.decodeFromString<CompanyProfile>("""{"name":"Clima Sur"}"""))
    }

    @Test
    fun theFormStartsFromTheSavedDetails() {
        val profile = CompanyProfile("Clima Sur", phone = "123456", currency = Currency.USD)
        assertEquals(CompanyDraft("Clima Sur", "123456", "", "", "", Currency.USD), CompanyDraft.from(profile))
    }

    @Test
    fun unknownCurrenciesFallBackToPesos() {
        assertEquals(Currency.EUR, Currency.fromCode("EUR"))
        assertEquals(Currency.ARS, Currency.fromCode("GBP"))
        assertEquals(Currency.ARS, Currency.fromCode(null))
    }
}
