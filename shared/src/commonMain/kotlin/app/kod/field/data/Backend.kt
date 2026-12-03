package app.kod.field.data

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage

object Backend {
    val isConfigured: Boolean
        get() = SupabaseConfig.URL.isNotBlank() && SupabaseConfig.PUBLISHABLE_KEY.isNotBlank()

    /** One client for the whole app. Only touch it when [isConfigured] is true. */
    val client: SupabaseClient by lazy {
        check(isConfigured) { "Set supabase.url and supabase.publishableKey in local.properties" }
        createSupabaseClient(
            supabaseUrl = SupabaseConfig.URL,
            supabaseKey = SupabaseConfig.PUBLISHABLE_KEY,
        ) {
            install(Auth)
            install(Postgrest)
            install(Realtime)
            install(Storage)
        }
    }
}
