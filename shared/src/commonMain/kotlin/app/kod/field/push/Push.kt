package app.kod.field.push

import androidx.compose.runtime.Composable

/** Push notifications. Android uses Firebase Cloud Messaging; iOS has none yet. */
expect object PushPlatform {
    /** Firebase is set up in this build (local.properties has the keys). */
    val available: Boolean

    /** This phone's push token, or null when push isn't available or the token can't be had. */
    suspend fun token(): String?
}

/** Asks for the notification permission once (Android 13+), the first time the main screen shows. */
@Composable
expect fun NotificationPermissionEffect()
