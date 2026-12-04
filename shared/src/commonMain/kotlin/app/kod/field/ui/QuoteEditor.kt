package app.kod.field.ui

import app.kod.field.ui.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.kod.field.get
import app.kod.field.resources.*
import org.jetbrains.compose.resources.stringResource
import app.kod.field.jobs.Currency
import app.kod.field.jobs.DocumentState
import app.kod.field.jobs.EditorState
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobError
import app.kod.field.jobs.Money
import app.kod.field.jobs.Quantity
import app.kod.field.jobs.Quote
import app.kod.field.jobs.QuoteDraft
import app.kod.field.jobs.QuoteItem
import app.kod.field.jobs.QuoteMath
import app.kod.field.jobs.QuoteStatus
import app.kod.field.jobs.Quotes
import app.kod.field.jobs.Schedule
import app.kod.field.jobs.TaxRate
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/** The form as typed, kept as JSON so it survives rotation and the app going to the background. */
@Serializable
private data class QuoteForm(
    val items: List<ItemForm>,
    val tax: String,
    val notes: String,
    val validUntil: String,
    val nextKey: Long,
)

@Serializable
private data class ItemForm(val key: Long, val description: String, val quantity: String, val unitPrice: String)

private fun formOf(quote: Quote?, currency: Currency, today: LocalDate): QuoteForm =
    if (quote == null) {
        QuoteForm(listOf(ItemForm(0, "", "1", "")), "", "", Quotes.defaultValidUntil(today).toString(), 1)
    } else {
        QuoteForm(
            items = quote.items.mapIndexed { index, item ->
                ItemForm(
                    index.toLong(),
                    item.description,
                    Quantity.format(item.quantityHundredths, currency),
                    Money.plain(item.unitPriceCents, currency),
                )
            },
            tax = if (quote.taxRateBp == 0) "" else TaxRate.format(quote.taxRateBp, currency),
            notes = quote.notes.orEmpty(),
            validUntil = quote.validUntil.toString(),
            nextKey = quote.items.size.toLong(),
        )
    }

/** The draft, or the first thing that's wrong with the form. */
private fun QuoteForm.toDraft(jobId: String): Pair<QuoteDraft?, JobError?> {
    val items = items.map { item ->
        val quantity = Quantity.parse(item.quantity) ?: return null to JobError.InvalidQuantity
        val price = Money.parse(item.unitPrice) ?: return null to JobError.InvalidUnitPrice
        QuoteItem(item.description.trim(), quantity, price)
    }
    val bp = TaxRate.parse(tax) ?: return null to JobError.InvalidTaxRate
    val draft = QuoteDraft(jobId, items, bp, notes, LocalDate.parse(validUntil))
    return draft.validate()?.let { null to it } ?: (draft to null)
}

private val formJson = Json { ignoreUnknownKeys = true }

/**
 * Owner only: write a quote for a job, or look at a saved one. A saved quote with no unsaved
 * changes can be shared or opened as a PDF, have its status changed, or be deleted.
 */
@Composable
fun QuoteEditor(
    job: Job,
    quoteId: String,
    quote: Quote?,
    companyCurrency: Currency,
    editor: EditorState,
    documents: DocumentState,
    onSave: (QuoteDraft) -> Unit,
    onSetStatus: (Quote, QuoteStatus) -> Unit,
    onShare: (Quote) -> Unit,
    onOpen: (Quote) -> Unit,
    onDelete: (Quote) -> Unit,
    onBack: () -> Unit,
) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val currency = quote?.currency ?: companyCurrency
    val saved = remember(quoteId) { formOf(quote, currency, Clock.System.todayIn(zone)) }
    var formText by rememberSaveable(quoteId) { mutableStateOf(formJson.encodeToString(QuoteForm.serializer(), saved)) }
    val form = formJson.decodeFromString(QuoteForm.serializer(), formText)
    var localError by remember { mutableStateOf<JobError?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun update(change: (QuoteForm) -> QuoteForm) {
        formText = formJson.encodeToString(QuoteForm.serializer(), change(form))
        localError = null
    }

    fun updateItem(key: Long, change: (ItemForm) -> ItemForm) =
        update { f -> f.copy(items = f.items.map { if (it.key == key) change(it) else it }) }

    fun submit() {
        if (editor.busy) return
        val (draft, error) = form.toDraft(job.id)
        localError = error
        draft?.let(onSave)
    }

    // Compared as values, so "25000" and "25.000,00" count as the same price.
    val unchanged = quote != null && form.toDraft(job.id).first?.let { it.copy(notes = it.notes.trim()) } ==
        QuoteDraft(job.id, quote.items, quote.taxRateBp, quote.notes.orEmpty(), quote.validUntil)
    val title = quote?.label ?: stringResource(Res.string.quotes_new)

    EditorPage(title = title, onBack = onBack) {
        Text(job.title, style = MaterialTheme.typography.titleMedium)

        FormSection(stringResource(Res.string.quote_section_items))
        if (form.items.isEmpty()) {
            EmptyState(
                title = stringResource(Res.string.quote_items_empty_title),
                body = stringResource(Res.string.quote_items_empty_body),
            )
        }
        form.items.forEachIndexed { index, item ->
            KodCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(item.description, { v -> updateItem(item.key) { it.copy(description = v) } }, stringResource(Res.string.quote_item, index + 1))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Field(item.quantity, { v -> updateItem(item.key) { it.copy(quantity = v) } }, stringResource(Res.string.quote_qty), keyboardType = KeyboardType.Decimal)
                        }
                        Column(Modifier.weight(2f)) {
                            Field(item.unitPrice, { v -> updateItem(item.key) { it.copy(unitPrice = v) } }, stringResource(Res.string.quote_unit_price, currency.symbol), keyboardType = KeyboardType.Decimal)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val quantity = Quantity.parse(item.quantity)
                        val price = Money.parse(item.unitPrice)
                        val amount = if (quantity != null && price != null) Money.format(QuoteMath.amount(quantity, price), currency) else "-"
                        Text(amount, style = KodTheme.type.time, modifier = Modifier.weight(1f))
                        // A quote always keeps one item to fill in.
                        if (form.items.size > 1) {
                            QuietButton(stringResource(Res.string.checklist_remove)) { update { f -> f.copy(items = f.items.filter { it.key != item.key }) } }
                        }
                    }
                }
            }
        }
        if (form.items.size < Quotes.MAX_ITEMS) {
            SecondaryButton(
                stringResource(Res.string.quote_add_item),
                modifier = Modifier.fillMaxWidth(),
                icon = KodIcons.Add,
            ) { update { f -> f.copy(items = f.items + ItemForm(f.nextKey, "", "1", ""), nextKey = f.nextKey + 1) } }
        }

        FormSection(stringResource(Res.string.quote_tax))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = TaxRate.parse(form.tax) == 0, onClick = { update { it.copy(tax = "") } }, label = { Text(stringResource(Res.string.quote_tax_none)) })
            FilterChip(
                selected = TaxRate.parse(form.tax) == TaxRate.COMMON_BP,
                onClick = { update { it.copy(tax = TaxRate.format(TaxRate.COMMON_BP, currency)) } },
                label = { Text("21%") },
            )
            Column(Modifier.weight(1f)) {
                Field(form.tax, { v -> update { it.copy(tax = v) } }, stringResource(Res.string.quote_tax_percent), keyboardType = KeyboardType.Decimal)
            }
        }

        FormSection(stringResource(Res.string.quote_section_details))
        val validUntil = LocalDate.parse(form.validUntil)
        DialogField(stringResource(Res.string.pdf_valid_until), Schedule.longDate(validUntil).get(), Modifier.fillMaxWidth()) { pickDate = true }
        Field(form.notes, { v -> update { it.copy(notes = v) } }, stringResource(Res.string.quote_notes), singleLine = false)

        // Live totals from what's typed so far.
        val parsed = form.items.mapNotNull { item ->
            val quantity = Quantity.parse(item.quantity) ?: return@mapNotNull null
            val price = Money.parse(item.unitPrice) ?: return@mapNotNull null
            QuoteItem(item.description, quantity, price)
        }
        val bp = TaxRate.parse(form.tax) ?: 0
        val totals = QuoteMath.totals(parsed, bp)
        HorizontalDivider(Modifier.padding(top = 8.dp))
        if (totals.taxCents > 0) {
            TotalRow(stringResource(Res.string.pdf_subtotal), Money.format(totals.subtotalCents, currency))
            TotalRow(stringResource(Res.string.pdf_tax_line, TaxRate.format(bp, currency)), Money.format(totals.taxCents, currency))
        }
        TotalRow(stringResource(Res.string.pdf_total), Money.format(totals.totalCents, currency), bold = true)

        (localError ?: editor.error)?.let {
            Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        if (quote != null && unchanged) {
            FormSection(stringResource(Res.string.quote_status))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuoteStatus.entries.forEach { status ->
                    FilterChip(selected = quote.status == status, onClick = { onSetStatus(quote, status) }, label = { Text(stringResource(status.label)) })
                }
            }
            PrimaryButton(stringResource(Res.string.quote_share_pdf), documents.busy) { onShare(quote) }
            SecondaryButton(stringResource(Res.string.quote_open_pdf), enabled = !documents.busy, modifier = Modifier.fillMaxWidth(), icon = KodIcons.Pdf) { onOpen(quote) }
            documents.error?.let {
                Text(it.message.get(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            DangerButton(stringResource(Res.string.quote_delete), modifier = Modifier.fillMaxWidth()) { confirmDelete = true }
        } else {
            PrimaryButton(stringResource(if (quote == null) Res.string.quote_save else Res.string.action_save_changes), editor.busy, onClick = ::submit)
            if (quote != null) {
                Text(
                    stringResource(Res.string.quote_save_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (pickDate) {
        DatePickerSheet(LocalDate.parse(form.validUntil), { date -> update { it.copy(validUntil = date.toString()) } }, { pickDate = false })
    }
    if (confirmDelete && quote != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(Res.string.quote_delete_title, quote.label)) },
            text = { Text(stringResource(Res.string.quote_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(quote)
                }) { Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.cancel_dialog_keep)) } },
        )
    }
}

@Composable
private fun TotalRow(label: String, value: String, bold: Boolean = false) {
    val style = if (bold) KodTheme.type.timeLarge else KodTheme.type.time
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = style)
    }
}
