package app.kod.field.push

import app.kod.field.data.AccountRepository
import app.kod.field.data.Backend
import app.kod.field.resolve
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone

/** A notification's text in the phone's language. */
class PushStrings(val title: String, val body: String)

/** What the app module's push service needs, kept here so it doesn't depend on the shared libraries. */
object PushSupport {
    /**
     * The notification text for a data message, in the phone's time zone and language; null when it
     * isn't one of ours. Blocks while it reads the string resources, so call it off the main thread
     * (the messaging service already is).
     */
    fun textFor(data: Map<String, String>): PushStrings? {
        val message = PushText.of(
            kind = data["kind"].orEmpty(),
            title = data["title"].orEmpty(),
            start = data["start"],
            end = data["end"],
            worker = data["worker"],
            zone = TimeZone.currentSystemDefault(),
        ) ?: return null
        return runBlocking { PushStrings(message.title.resolve(), message.body?.resolve().orEmpty()) }
    }

    /** Registers a new token when someone is signed in; the app registers again at its next start otherwise. */
    suspend fun registerToken(token: String) {
        if (!Backend.isConfigured) return
        try {
            if (Backend.client.auth.currentSessionOrNull() != null) AccountRepository(Backend.client).savePushToken(token)
        } catch (_: Exception) {
        }
    }
}
