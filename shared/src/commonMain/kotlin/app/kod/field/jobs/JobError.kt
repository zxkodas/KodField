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
    ItemNotFound("That checklist item is no longer there. The list has been refreshed."),
    JobClosed("This job is finished, so it can't be changed anymore."),
    InvalidItemText("Checklist items need text (up to ${Checklist.MAX_TEXT} characters)."),
    JobInvalid("That job is no longer available."),
    InvalidSignerName("Write the name of the person signing."),
    EmptySignature("Ask the client to sign in the box first."),
    InvalidSignature("That signature couldn't be saved. Clear it and sign again."),
    PhotoFailed("The photo couldn't be saved. Try again."),
    InvalidItems("A quote needs between 1 and ${Quotes.MAX_ITEMS} items."),
    InvalidItemDescription("Each item needs a description (up to ${Quotes.MAX_DESCRIPTION} characters)."),
    InvalidQuantity("Check the quantities: more than 0, with up to 2 decimals."),
    InvalidUnitPrice("Check the prices: a number like 12.345,67."),
    InvalidTaxRate("The tax has to be between 0% and 100%."),
    InvalidQuoteNotes("The notes are too long (up to ${Quotes.MAX_NOTES} characters)."),
    QuoteNotFound("That quote is no longer there. The list has been refreshed."),
    InvalidBusinessName("Give the business a name (up to ${CompanyValidation.MAX_NAME} characters)."),
    InvalidEmail("That email address doesn't look right."),
    InvalidTaxId("The tax ID is too long (up to ${CompanyValidation.MAX_TAX_ID} characters)."),
    InvalidCurrency("Pick ARS, USD or EUR."),
    NotPlaced("Couldn't place this address on the map. You can set the pin."),
        InvalidPushToken("That phone can't get notifications."),
        InvalidLogo("That logo couldn't be saved. Pick a PNG or JPEG image and try again."),
    ReportPhotosMissing("Some photos aren't on this phone yet. Connect to the internet and try again."),
    PdfFailed("The PDF couldn't be made. Try again."),
    NoPdfApp("There's no app on this phone that opens PDFs. Use Share instead."),
    NeedsConnection(
        "Jobs, clients, quotes and business details need a connection to create or edit. Try again when you're back online.",
    ),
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
