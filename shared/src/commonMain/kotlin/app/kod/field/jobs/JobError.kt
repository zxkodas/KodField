package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.resources.*
import org.jetbrains.compose.resources.StringResource

/**
 * Errors the job and client screens show. Server errors are mapped by the stable keys in the jobs
 * migration. [text] is the message and [args] its limits, so the text can be shown in any language.
 */
enum class JobError(val text: StringResource, val args: List<Any> = emptyList()) {
    NotFound(Res.string.error_job_not_found),
    StatusInvalid(Res.string.error_status_invalid),
    NotOwner(Res.string.error_not_owner),
    InvalidTitle(Res.string.error_invalid_title, listOf(JobValidation.MAX_TITLE)),
    InvalidDescription(Res.string.error_invalid_description, listOf(JobValidation.MAX_DESCRIPTION)),
    InvalidWindow(Res.string.error_invalid_window),
    NoClient(Res.string.error_no_client),
    InvalidClientName(Res.string.error_invalid_client_name, listOf(JobValidation.MAX_CLIENT_NAME)),
    InvalidPhone(Res.string.error_invalid_phone),
    InvalidAddress(Res.string.error_invalid_address, listOf(JobValidation.MAX_ADDRESS)),
    ClientInvalid(Res.string.error_client_invalid),
    AssigneeInvalid(Res.string.error_assignee_invalid),
    ItemNotFound(Res.string.error_item_not_found),
    JobClosed(Res.string.error_job_closed),
    InvalidItemText(Res.string.error_invalid_item_text, listOf(Checklist.MAX_TEXT)),
    JobInvalid(Res.string.error_job_invalid),
    InvalidSignerName(Res.string.error_invalid_signer_name),
    EmptySignature(Res.string.error_empty_signature),
    InvalidSignature(Res.string.error_invalid_signature),
    PhotoFailed(Res.string.error_photo_failed),
    InvalidItems(Res.string.error_invalid_items, listOf(Quotes.MAX_ITEMS)),
    InvalidItemDescription(Res.string.error_invalid_item_description, listOf(Quotes.MAX_DESCRIPTION)),
    InvalidQuantity(Res.string.error_invalid_quantity),
    InvalidUnitPrice(Res.string.error_invalid_unit_price),
    InvalidTaxRate(Res.string.error_invalid_tax_rate),
    InvalidQuoteNotes(Res.string.error_invalid_quote_notes, listOf(Quotes.MAX_NOTES)),
    QuoteNotFound(Res.string.error_quote_not_found),
    InvalidBusinessName(Res.string.error_invalid_business_name, listOf(CompanyValidation.MAX_NAME)),
    InvalidEmail(Res.string.error_invalid_email),
    InvalidTaxId(Res.string.error_invalid_tax_id, listOf(CompanyValidation.MAX_TAX_ID)),
    InvalidCurrency(Res.string.error_invalid_currency),
    NotPlaced(Res.string.error_not_placed),
    InvalidPushToken(Res.string.error_invalid_push_token),
    InvalidLogo(Res.string.error_invalid_logo),
    ReportPhotosMissing(Res.string.error_report_photos_missing),
    PdfFailed(Res.string.error_pdf_failed),
    NoPdfApp(Res.string.error_no_pdf_app),
    NeedsConnection(Res.string.error_needs_connection),
    SignedOut(Res.string.error_signed_out),
    Network(Res.string.error_network),
    Unknown(Res.string.error_unknown),
    ;

    val message: UiText get() = UiText(text, args)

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
            "item_not_found" to ItemNotFound,
            "job_closed" to JobClosed,
            "invalid_item_text" to InvalidItemText,
            "job_invalid" to JobInvalid,
            "invalid_signer_name" to InvalidSignerName,
            "invalid_signature" to InvalidSignature,
            "photo_path_invalid" to PhotoFailed,
            "not_signed_in" to SignedOut,
            "invalid_items" to InvalidItems,
            "invalid_item_description" to InvalidItemDescription,
            "invalid_quantity" to InvalidQuantity,
            "invalid_unit_price" to InvalidUnitPrice,
            "invalid_tax_rate" to InvalidTaxRate,
            "invalid_quote_notes" to InvalidQuoteNotes,
            "quote_not_found" to QuoteNotFound,
            "companies_name_check" to InvalidBusinessName,
            "invalid_email" to InvalidEmail,
            "invalid_tax_id" to InvalidTaxId,
            "invalid_currency" to InvalidCurrency,
            "invalid_logo_path" to InvalidLogo,
            "invalid_push_token" to InvalidPushToken,
        )

        /** Finds the error key in a server error's text. */
        fun fromServerMessage(message: String?): JobError {
            val text = message ?: return Unknown
            return byKey.firstOrNull { (key, _) -> text.contains(key) }?.second ?: Unknown
        }
    }
}
