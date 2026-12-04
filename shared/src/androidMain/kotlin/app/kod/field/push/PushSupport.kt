package app.kod.field.push

import app.kod.field.data.AccountRepository
import app.kod.field.data.Backend
import io.github.jan.supabase.auth.auth
import kotlinx.datetime.TimeZone

/** What the app module's push service needs, kept here so it doesn't depend on the shared libraries. */
object PushSupport {
    /** The notification text for a data message, in the phone's time zone; null when it isn't one of ours. */
    fun textFor(data: Map<String, String>): PushMessage? = PushText.of(
        kind = data["kind"].orEmpty(),
        title = data["title"].orEmpty(),
        start = data["start"],
        end = data["end"],
        worker = data["worker"],
        zone = TimeZone.currentSystemDefault(),
    )

    /** Registers a new token when someone is signed in; the app registers again at its next start otherwise. */
    suspend fun registerToken(token: String) {
        if (!Backend.isConfigured) return
        try {
            if (Backend.client.auth.currentSessionOrNull() != null) AccountRepository(Backend.client).savePushToken(token)
        } catch (_: Exception) {
        }
    }
}
