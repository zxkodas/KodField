package app.kod.field.data

import app.kod.field.jobs.Client
import app.kod.field.jobs.ClientDraft
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobDraft
import app.kod.field.jobs.JobStatus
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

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

    suspend fun createJob(draft: JobDraft) {
        client.from("jobs").insert(draft.toJson())
    }

    suspend fun updateJob(id: String, draft: JobDraft) {
        client.from("jobs").update(draft.toJson()) { filter { eq("id", id) } }
    }

    suspend fun setStatus(jobId: String, status: JobStatus) {
        client.postgrest.rpc(
            "set_job_status",
            buildJsonObject {
                put("job_id", jobId)
                put("new_status", status.key)
            },
        )
    }

    /**
     * Live changes to the company's jobs, clients and members, while collected. Each user only gets
     * the changes their select policies allow. Stopping the collection closes the channel.
     */
    fun companyChanges(companyId: String): Flow<LiveEvent> = channelFlow {
        val channel = client.channel("company-$companyId")
        // The change flows must be set up before subscribing.
        val changes = listOf("jobs", "clients", "members").map { table ->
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
        )
    }

    @Serializable
    private data class ClientRow(
        val id: String,
        val name: String,
        val phone: String? = null,
        val address: String? = null,
    ) {
        fun toClient() = Client(id, name, phone, address)
    }

    @Serializable
    private data class MemberRow(
        @SerialName("user_id") val userId: String,
        @SerialName("display_name") val displayName: String,
        val role: String,
    )

    private companion object {
        const val JOB_COLUMNS =
            "id, client_id, assigned_to, title, description, scheduled_start, scheduled_end, status"
        const val CLIENT_COLUMNS = "id, name, phone, address"
    }
}
