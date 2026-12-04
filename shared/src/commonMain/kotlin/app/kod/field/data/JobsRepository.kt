package app.kod.field.data

import app.kod.field.jobs.ChecklistItem
import app.kod.field.jobs.Client
import app.kod.field.jobs.ClientDraft
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobDraft
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.Photo
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.Signature
import app.kod.field.jobs.SignaturePath
import app.kod.field.jobs.CompanyDraft
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Currency
import app.kod.field.jobs.Quote
import app.kod.field.jobs.QuoteDraft
import app.kod.field.jobs.QuoteItem
import app.kod.field.jobs.QuoteStatus
import app.kod.field.jobs.QuoteTotals
import app.kod.field.jobs.Quotes
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What the live connection reports. */
sealed interface LiveEvent {
    /** Subscribed (again): anything may have changed while disconnected, so reload. */
    data object Connected : LiveEvent
    data object Disconnected : LiveEvent
    /** A row of the company changed. */
    data object Changed : LiveEvent
}

/** Clients, jobs and live updates. All access rules are enforced by the database. */
class JobsRepository(private val client: SupabaseClient) {

    /** Every job the user may see: the whole company for owners, their own jobs for workers. */
    suspend fun jobs(): List<Job> =
        client.from("jobs")
            .select(Columns.raw(JOB_COLUMNS)) { order("scheduled_start", Order.ASCENDING) }
            .decodeList<JobRow>()
            .map { it.toJob() }

    /** Every client the user may see: all of them for owners, the clients of their jobs for workers. */
    suspend fun clients(): List<Client> =
        client.from("clients")
            .select(Columns.raw(CLIENT_COLUMNS)) { order("name", Order.ASCENDING) }
            .decodeList<ClientRow>()
            .map { it.toClient() }

    suspend fun members(companyId: String): List<Member> =
        client.from("members")
            .select(Columns.raw("user_id, display_name, role")) {
                filter { eq("company_id", companyId) }
                order("role", Order.ASCENDING)
                order("display_name", Order.ASCENDING)
            }
            .decodeList<MemberRow>()
            .map { Member(it.userId, it.displayName, if (it.role == "owner") Role.Owner else Role.Worker) }

    suspend fun createClient(draft: ClientDraft): Client =
        client.from("clients")
            .insert(draft.toJson()) { select(Columns.raw(CLIENT_COLUMNS)) }
            .decodeSingle<ClientRow>()
            .toClient()

    suspend fun updateClient(id: String, draft: ClientDraft) {
        client.from("clients").update(draft.toJson()) { filter { eq("id", id) } }
    }

    /** Returns the new job's id. */
    suspend fun createJob(draft: JobDraft): String =
        client.from("jobs")
            .insert(draft.toJson()) { select(Columns.raw("id")) }
            .decodeSingle<IdRow>()
            .id

    suspend fun updateJob(id: String, draft: JobDraft) {
        client.from("jobs").update(draft.toJson()) { filter { eq("id", id) } }
    }

    /** Owners only. Turns the old link off and returns the new token. */
    suspend fun newTrackingLink(jobId: String): String =
        client.postgrest.rpc("new_tracking_link", buildJsonObject { put("job_id", jobId) }).decodeAs<String>()

    suspend fun setStatus(jobId: String, status: JobStatus) {
        client.postgrest.rpc(
            "set_job_status",
            buildJsonObject {
                put("job_id", jobId)
                put("new_status", status.key)
            },
        )
    }

    /** Every checklist item the user may see, in order. */
    suspend fun checklist(): List<ChecklistItem> =
        client.from("checklist_items")
            .select(Columns.raw("id, job_id, text, done, position")) {
                order("position", Order.ASCENDING)
                order("created_at", Order.ASCENDING)
            }
            .decodeList<ChecklistRow>()
            .map { ChecklistItem(it.id, it.jobId, it.text, it.done, it.position) }

    /** [id] is made on the phone, so sending the same item twice saves it once. */
    suspend fun addChecklistItem(id: String, jobId: String, text: String, position: Int) {
        client.from("checklist_items").upsert(
            buildJsonObject {
                put("id", id)
                put("job_id", jobId)
                put("text", text.trim())
                put("position", position)
            },
        ) {
            onConflict = "id"
            ignoreDuplicates = true
        }
    }

    suspend fun deleteChecklistItem(id: String) {
        client.from("checklist_items").delete { filter { eq("id", id) } }
    }

    /** [changedAt] is when the user ticked it (server time); a newer change on the server wins. */
    suspend fun setChecklistItemDone(id: String, done: Boolean, changedAt: Instant) {
        client.postgrest.rpc(
            "set_checklist_item_done",
            buildJsonObject {
                put("item_id", id)
                put("is_done", done)
                put("changed_at", changedAt.toString())
            },
        )
    }

    /**
     * Every photo the user may see, oldest first, each with a signed link. Links last an hour and
     * are reused while they have more than [LINK_MIN_LEFT] left, since the list reloads on every
     * live change.
     */
    suspend fun photos(): List<Photo> {
        val rows = client.from("photos")
            .select(Columns.raw("id, job_id, kind, storage_path")) { order("created_at", Order.ASCENDING) }
            .decodeList<PhotoRow>()
        val now = Clock.System.now()
        val missing = rows.map { it.storagePath }.filter { path ->
            val link = links[path]
            link == null || link.expires - now < LINK_MIN_LEFT
        }
        if (missing.isNotEmpty()) {
            val expires = now + LINK_LIFETIME
            photoBucket().createSignedUrls(LINK_LIFETIME, missing)
                .filter { it.error == null }
                .forEach { links[it.path] = SignedLink(it.signedURL, expires) }
        }
        links.keys.retainAll(rows.mapTo(HashSet()) { it.storagePath })
        return rows.map { Photo(it.id, it.jobId, PhotoKind.fromKey(it.kind), it.storagePath, links[it.storagePath]?.url) }
    }

    /** Signed photo links by file path. Only touched by [photos], which the view model never runs twice at once. */
    private val links = mutableMapOf<String, SignedLink>()

    private class SignedLink(val url: String, val expires: Instant)

    /**
     * Uploads a photo's file to [path] (`<company>/<job>/<photo id>.jpg`, which the storage
     * policies check). The caller treats "already exists" as a repeat of an upload that worked.
     */
    suspend fun uploadPhoto(path: String, jpeg: ByteArray) {
        photoBucket().upload(path, jpeg) {
            contentType = ContentType.Image.JPEG
            upsert = false
        }
    }

    /** Records an uploaded photo under the id the phone gave it. Recording it twice saves it once. */
    suspend fun recordPhoto(id: String, jobId: String, kind: PhotoKind, path: String) {
        client.postgrest.rpc(
            "add_photo",
            buildJsonObject {
                put("photo_id", id)
                put("job_id", jobId)
                put("kind", kind.key)
                put("storage_path", path)
            },
        )
    }

    /** Owners only. Removes the record first, so a failed file delete never leaves a broken photo. */
    suspend fun deletePhoto(id: String, path: String) {
        client.from("photos").delete { filter { eq("id", id) } }
        try {
            photoBucket().delete(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The record is gone, so nobody sees the photo; at worst an orphan file stays behind.
        }
    }

    /** Every signature the user may see. */
    suspend fun signatures(): List<Signature> =
        client.from("signatures")
            .select(Columns.raw("job_id, signer_name, strokes, aspect, signed_at"))
            .decodeList<SignatureRow>()
            .map { Signature(it.jobId, it.signerName, SignaturePath.decode(it.strokes), it.aspect, Instant.parse(it.signedAt)) }

    /** Saves the client's signature, unless a newer one ([signedAt], server time) is already saved. */
    suspend fun saveSignature(jobId: String, signerName: String, strokes: String, aspect: Float, signedAt: Instant) {
        client.postgrest.rpc(
            "save_signature",
            buildJsonObject {
                put("job_id", jobId)
                put("signer_name", signerName.trim())
                put("strokes", strokes)
                put("aspect", aspect)
                put("signed_at", signedAt.toString())
            },
        )
    }

    /** A photo's file, for the job report. */
    suspend fun downloadPhoto(path: String): ByteArray = photoBucket().downloadAuthenticated(path)

    // Business details ----------------------------------------------------------------------

    suspend fun company(companyId: String): CompanyProfile =
        client.from("companies")
            .select(Columns.raw("name, phone, email, address, tax_id, currency, logo_path")) { filter { eq("id", companyId) } }
            .decodeSingle<CompanyRow>()
            .toProfile()

    /** Owners only (the database ignores anyone else's update). */
    suspend fun updateCompany(companyId: String, draft: CompanyDraft, logoPath: String?) {
        client.from("companies").update(
            buildJsonObject {
                put("name", draft.name.trim())
                put("phone", draft.phone.trim().ifEmpty { null })
                put("email", draft.email.trim().ifEmpty { null })
                put("address", draft.address.trim().ifEmpty { null })
                put("tax_id", draft.taxId.trim().ifEmpty { null })
                put("currency", draft.currency.code)
                put("logo_path", logoPath)
            },
        ) { filter { eq("id", companyId) } }
    }

    /** Uploads a new logo file and returns its path (`<company>/logo-<id>.png`); each logo gets a new name. */
    suspend fun uploadLogo(companyId: String, bytes: ByteArray, png: Boolean): String {
        val path = "$companyId/logo-${Uuid.random()}.${if (png) "png" else "jpg"}"
        logoBucket().upload(path, bytes) {
            contentType = if (png) ContentType.Image.PNG else ContentType.Image.JPEG
            upsert = false
        }
        return path
    }

    /** Best effort: an old logo file left behind is harmless. */
    suspend fun deleteLogo(path: String) {
        try {
            logoBucket().delete(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun downloadLogo(path: String): ByteArray = logoBucket().downloadAuthenticated(path)

    // Quotes --------------------------------------------------------------------------------

    /** A job's quotes with their items, oldest first. Owners only. */
    suspend fun quotes(jobId: String): List<Quote> =
        client.from("quotes")
            .select(Columns.raw("$QUOTE_COLUMNS, quote_items(position, description, quantity, unit_price_cents)")) {
                filter { eq("job_id", jobId) }
                order("number", Order.ASCENDING)
            }
            .decodeList<QuoteRow>()
            .map { it.toQuote() }

    /** Saves the whole quote under [id] (made on the phone) and returns its number. */
    suspend fun saveQuote(id: String, draft: QuoteDraft): Int =
        client.postgrest.rpc(
            "save_quote",
            buildJsonObject {
                put("quote_id", id)
                put("job_id", draft.jobId)
                put("tax_rate_bp", draft.taxRateBp)
                put("notes", draft.notes.trim().ifEmpty { null })
                put("valid_until", draft.validUntil.toString())
                put(
                    "items",
                    buildJsonArray {
                        draft.items.forEach { item ->
                            add(
                                buildJsonObject {
                                    put("description", item.description.trim())
                                    put("quantity", Quotes.quantityForServer(item.quantityHundredths))
                                    put("unit_price_cents", item.unitPriceCents)
                                },
                            )
                        }
                    },
                )
            },
        ).decodeAs<Int>()

    suspend fun setQuoteStatus(id: String, status: QuoteStatus) {
        client.postgrest.rpc(
            "set_quote_status",
            buildJsonObject {
                put("quote_id", id)
                put("new_status", status.key)
            },
        )
    }

    suspend fun deleteQuote(id: String) {
        client.from("quotes").delete { filter { eq("id", id) } }
    }

    /** The server's clock, to correct the times queued changes carry. */
    suspend fun serverNow(): Instant = Instant.parse(client.postgrest.rpc("server_now").decodeAs<String>())

    private fun photoBucket() = client.storage.from(PHOTO_BUCKET)

    private fun logoBucket() = client.storage.from(LOGO_BUCKET)

    /**
     * Live changes to the company's jobs, clients, members, checklists, photos and signatures,
     * while collected. Each user only gets the changes their select policies allow. Stopping the
     * collection closes the channel.
     */
    fun companyChanges(companyId: String): Flow<LiveEvent> = channelFlow {
        // A name of its own: the previous channel for this company (a demo switch keeps the company but
        // changes the user) may still be closing, and a shared topic would take the new one down with it.
        val channel = client.channel("company-$companyId-${kotlin.random.Random.nextInt().toUInt()}")
        // The change flows must be set up before subscribing.
        val changes = listOf("jobs", "clients", "members", "checklist_items", "photos", "signatures").map { table ->
            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                this.table = table
                filter("company_id", FilterOperator.EQ, companyId)
            }
        }
        try {
            // UNDISPATCHED: every collector is listening before the channel joins.
            launch(start = CoroutineStart.UNDISPATCHED) {
                merge(*changes.toTypedArray()).collect { send(LiveEvent.Changed) }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                channel.status.collect {
                    send(if (it == RealtimeChannel.Status.SUBSCRIBED) LiveEvent.Connected else LiveEvent.Disconnected)
                }
            }
            // The channel stays joined even when the server refuses the table subscriptions (for
            // example a table missing from the realtime publication), so watch for that too.
            launch(start = CoroutineStart.UNDISPATCHED) {
                channel.systemFlow().collect {
                    if (it.status == "error" && it.extension == "postgres_changes") send(LiveEvent.Disconnected)
                }
            }
            channel.subscribe()
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { client.realtime.removeChannel(channel) }
        }
    }

    private fun ClientDraft.toJson(): JsonObject = buildJsonObject {
        put("name", name.trim())
        put("phone", phone.trim().ifEmpty { null })
        put("address", address.trim().ifEmpty { null })
        put("latitude", latitude)
        put("longitude", longitude)
    }

    private fun JobDraft.toJson(): JsonObject = buildJsonObject {
        put("client_id", clientId)
        put("assigned_to", assignedTo)
        put("title", title.trim())
        put("description", description.trim().ifEmpty { null })
        put("scheduled_start", start.toString())
        put("scheduled_end", end.toString())
    }

    @Serializable
    private data class JobRow(
        val id: String,
        @SerialName("client_id") val clientId: String,
        @SerialName("assigned_to") val assignedTo: String? = null,
        val title: String,
        val description: String? = null,
        @SerialName("scheduled_start") val scheduledStart: String,
        @SerialName("scheduled_end") val scheduledEnd: String,
        val status: String,
        @SerialName("tracking_token") val trackingToken: String? = null,
    ) {
        fun toJob() = Job(
            id = id,
            clientId = clientId,
            assignedTo = assignedTo,
            title = title,
            description = description,
            start = Instant.parse(scheduledStart),
            end = Instant.parse(scheduledEnd),
            status = JobStatus.fromKey(status),
            trackingToken = trackingToken,
        )
    }

    @Serializable
    private data class ClientRow(
        val id: String,
        val name: String,
        val phone: String? = null,
        val address: String? = null,
        val latitude: Double? = null,
        val longitude: Double? = null,
    ) {
        fun toClient() = Client(id, name, phone, address, latitude, longitude)
    }

    @Serializable
    private data class IdRow(val id: String)

    @Serializable
    private data class ChecklistRow(
        val id: String,
        @SerialName("job_id") val jobId: String,
        val text: String,
        val done: Boolean,
        val position: Int,
    )

    @Serializable
    private data class PhotoRow(
        val id: String,
        @SerialName("job_id") val jobId: String,
        val kind: String,
        @SerialName("storage_path") val storagePath: String,
    )

    @Serializable
    private data class SignatureRow(
        @SerialName("job_id") val jobId: String,
        @SerialName("signer_name") val signerName: String,
        val strokes: String,
        val aspect: Float,
        @SerialName("signed_at") val signedAt: String,
    )

    @Serializable
    private data class MemberRow(
        @SerialName("user_id") val userId: String,
        @SerialName("display_name") val displayName: String,
        val role: String,
    )

    @Serializable
    private data class CompanyRow(
        val name: String,
        val phone: String? = null,
        val email: String? = null,
        val address: String? = null,
        @SerialName("tax_id") val taxId: String? = null,
        val currency: String? = null,
        @SerialName("logo_path") val logoPath: String? = null,
    ) {
        fun toProfile() = CompanyProfile(name, phone, email, address, taxId, Currency.fromCode(currency), logoPath)
    }

    @Serializable
    private data class QuoteItemRow(
        val position: Int,
        val description: String,
        val quantity: Double,
        @SerialName("unit_price_cents") val unitPriceCents: Long,
    )

    @Serializable
    private data class QuoteRow(
        val id: String,
        @SerialName("job_id") val jobId: String,
        val number: Int,
        val status: String,
        val currency: String,
        @SerialName("tax_rate_bp") val taxRateBp: Int,
        val notes: String? = null,
        @SerialName("valid_until") val validUntil: String,
        @SerialName("subtotal_cents") val subtotalCents: Long,
        @SerialName("tax_cents") val taxCents: Long,
        @SerialName("total_cents") val totalCents: Long,
        @SerialName("created_at") val createdAt: String,
        @SerialName("quote_items") val items: List<QuoteItemRow> = emptyList(),
    ) {
        fun toQuote() = Quote(
            id = id,
            jobId = jobId,
            number = number,
            status = QuoteStatus.fromKey(status),
            currency = Currency.fromCode(currency),
            taxRateBp = taxRateBp,
            notes = notes,
            validUntil = LocalDate.parse(validUntil),
            items = items.sortedBy { it.position }.map {
                QuoteItem(it.description, (it.quantity * 100).roundToLong(), it.unitPriceCents)
            },
            totals = QuoteTotals(subtotalCents, taxCents, totalCents),
            createdAt = Instant.parse(createdAt),
        )
    }

    private companion object {
        const val QUOTE_COLUMNS =
            "id, job_id, number, status, currency, tax_rate_bp, notes, valid_until, subtotal_cents, tax_cents, total_cents, created_at"
        const val LOGO_BUCKET = "company-logos"
        const val JOB_COLUMNS =
            "id, client_id, assigned_to, title, description, scheduled_start, scheduled_end, status, tracking_token"
        const val CLIENT_COLUMNS = "id, name, phone, address, latitude, longitude"
        const val PHOTO_BUCKET = "job-photos"
        val LINK_LIFETIME = 1.hours
        val LINK_MIN_LEFT = 10.minutes
    }
}
