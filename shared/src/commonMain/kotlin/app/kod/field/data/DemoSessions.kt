package app.kod.field.data

import com.russhwolf.settings.Settings
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

/**
 * The demo has two people, the owner and a worker, each a separate anonymous user. The phone keeps
 * both sessions so the switch is instant and returns to the same worker.
 */
class DemoSessions(private val settings: Settings = Settings()) {

    fun save(role: Role, session: UserSession) {
        settings.putString(key(role), json.encodeToString(UserSession.serializer(), session))
    }

    fun load(role: Role): UserSession? =
        settings.getStringOrNull(key(role))?.let { runCatching { json.decodeFromString(UserSession.serializer(), it) }.getOrNull() }

    fun clear() {
        settings.remove(key(Role.Owner))
        settings.remove(key(Role.Worker))
    }

    private fun key(role: Role) = if (role == Role.Owner) "kod.demo.owner" else "kod.demo.worker"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
