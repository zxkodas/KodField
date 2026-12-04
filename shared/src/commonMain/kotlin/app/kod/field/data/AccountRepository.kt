package app.kod.field.data

import app.kod.field.jobs.ContactLinks
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class Role { Owner, Worker }

data class Membership(
    val userId: String,
    val companyId: String,
    val companyName: String,
    val role: Role,
    val displayName: String,
    /** When the demo business is deleted; null for a real business. */
    val demoExpiresAt: String? = null,
) {
    val isDemo: Boolean get() = demoExpiresAt != null
}

data class Member(val userId: String, val displayName: String, val role: Role)

/** Sign-in, the user's company, and invites. All access rules are enforced by the database. */
class AccountRepository(private val client: SupabaseClient) {

    val sessionStatus: StateFlow<SessionStatus> get() = client.auth.sessionStatus

    fun currentEmail(): String? = client.auth.currentUserOrNull()?.email

    fun currentUserId(): String? = client.auth.currentUserOrNull()?.id

    /** Returns true when the account is ready to use, false when the email must be confirmed first. */
    suspend fun signUp(email: String, password: String): Boolean {
        client.auth.signUpWith(Email, redirectUrl = ContactLinks.CONFIRMED_PAGE) {
            this.email = email.trim()
            this.password = password
        }
        return client.auth.currentSessionOrNull() != null
    }

    suspend fun signIn(email: String, password: String) {
        client.auth.signInWith(Email) {
            this.email = email.trim()
            this.password = password
        }
    }

    /** Registers this phone for push notifications; a phone that switches accounts moves its token. */
    suspend fun savePushToken(token: String) {
        client.postgrest.rpc("save_push_token", buildJsonObject { put("token", token) })
    }

    suspend fun deletePushToken(token: String) {
        client.postgrest.rpc("delete_push_token", buildJsonObject { put("token", token) })
    }

    suspend fun signOut() = client.auth.signOut()

    // Demo --------------------------------------------------------------------------------------

    /** Signs in as a new anonymous user and gets a sample business of their own. */
    suspend fun startDemo(lang: String) {
        client.auth.signInAnonymously()
        try {
            client.postgrest.rpc("start_demo", buildJsonObject { put("lang", lang) })
        } catch (e: Exception) {
            // No business came of it, so don't keep an empty anonymous session.
            runCatching { client.auth.signOut() }
            throw e
        }
    }

    suspend fun demoWorkerCode(): String = client.postgrest.rpc("demo_worker_code").decodeAs<String>()

    suspend fun claimDemoWorker(code: String) {
        client.postgrest.rpc("claim_demo_worker", buildJsonObject { put("code", code) })
    }

    fun currentSession(): UserSession? = client.auth.currentSessionOrNull()

    /** Drops the session on this phone only; the user stays valid on the server. */
    suspend fun forgetSession() = client.auth.clearSession()

    suspend fun useSession(session: UserSession) = client.auth.importSession(session)

    /** Starts a new anonymous user (the demo's worker). */
    suspend fun signInAnonymously() = client.auth.signInAnonymously()

    /** The signed-in user's company, or null if they haven't created or joined one yet. */
    suspend fun membership(): Membership? {
        val userId = client.auth.currentUserOrNull()?.id ?: return null
        val row = client.from("members")
            .select(Columns.raw("user_id, company_id, role, display_name, companies(name, demo_expires_at)")) {
                filter { eq("user_id", userId) }
            }
            .decodeSingleOrNull<MemberRow>()
            ?: return null
        return Membership(
            userId = row.userId,
            companyId = row.companyId,
            companyName = row.company.name,
            role = row.role.toRole(),
            displayName = row.displayName,
            demoExpiresAt = row.company.demoExpiresAt,
        )
    }

    suspend fun members(companyId: String): List<Member> =
        client.from("members")
            .select(Columns.raw("user_id, display_name, role")) {
                filter { eq("company_id", companyId) }
                order("role", Order.ASCENDING)
                order("display_name", Order.ASCENDING)
            }
            .decodeList<MemberListRow>()
            .map { Member(it.userId, it.displayName, it.role.toRole()) }

    suspend fun createCompany(companyName: String, displayName: String) {
        client.postgrest.rpc(
            "create_company",
            buildJsonObject {
                put("company_name", companyName.trim())
                put("display_name", displayName.trim())
            },
        )
    }

    suspend fun joinCompany(inviteCode: String, displayName: String) {
        client.postgrest.rpc(
            "join_company",
            buildJsonObject {
                put("invite_code", inviteCode)
                put("display_name", displayName.trim())
            },
        )
    }

    /** Creates a single-use invite code for a worker (owners only). */
    suspend fun createInvite(): String = client.postgrest.rpc("create_invite").decodeAs<String>()

    @Serializable
    private data class MemberRow(
        @SerialName("user_id") val userId: String,
        @SerialName("company_id") val companyId: String,
        val role: String,
        @SerialName("display_name") val displayName: String,
        @SerialName("companies") val company: CompanyName,
    )

    @Serializable
    private data class CompanyName(val name: String, @SerialName("demo_expires_at") val demoExpiresAt: String? = null)

    @Serializable
    private data class MemberListRow(
        @SerialName("user_id") val userId: String,
        @SerialName("display_name") val displayName: String,
        val role: String,
    )

    private fun String.toRole() = if (this == "owner") Role.Owner else Role.Worker
}
