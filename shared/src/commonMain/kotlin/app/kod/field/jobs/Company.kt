package app.kod.field.jobs

import kotlinx.serialization.Serializable

/**
 * The business details on quotes and reports. Phones keep a copy (as JSON) so workers can make
 * reports offline. [logoPath] is the logo's file in the company-logos bucket.
 */
@Serializable
data class CompanyProfile(
    val name: String,
    val phone: String? = null,
    val email: String? = null,
    val address: String? = null,
    val taxId: String? = null,
    val currency: Currency = Currency.ARS,
    val logoPath: String? = null,
)

/** What the business details form sends. Blank optional fields are saved as empty (null). */
data class CompanyDraft(
    val name: String,
    val phone: String,
    val email: String,
    val address: String,
    val taxId: String,
    val currency: Currency,
) {
    fun validate(): JobError? = when {
        name.trim().length !in 1..CompanyValidation.MAX_NAME -> JobError.InvalidBusinessName
        phone.trim().length > JobValidation.MAX_PHONE || !JobValidation.isValidPhone(phone) -> JobError.InvalidPhone
        !CompanyValidation.isValidEmail(email) -> JobError.InvalidEmail
        address.trim().length > JobValidation.MAX_ADDRESS -> JobError.InvalidAddress
        taxId.trim().length > CompanyValidation.MAX_TAX_ID -> JobError.InvalidTaxId
        else -> null
    }

    companion object {
        fun from(profile: CompanyProfile) = CompanyDraft(
            name = profile.name,
            phone = profile.phone.orEmpty(),
            email = profile.email.orEmpty(),
            address = profile.address.orEmpty(),
            taxId = profile.taxId.orEmpty(),
            currency = profile.currency,
        )
    }
}

/** Limits that mirror the database checks on companies. */
object CompanyValidation {
    const val MAX_NAME = 80
    const val MAX_EMAIL = 120
    const val MAX_TAX_ID = 30

    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    /** Empty, or something@domain.tld. */
    fun isValidEmail(value: String): Boolean {
        val text = value.trim()
        return text.isEmpty() || (text.length <= MAX_EMAIL && email.matches(text))
    }
}
