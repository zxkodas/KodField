package app.kod.field.push

import androidx.compose.runtime.Composable

// No push on iPhone yet: it needs the paid Apple developer account.
actual object PushPlatform {
    actual val available: Boolean = false

    actual suspend fun token(): String? = null
}

@Composable
actual fun NotificationPermissionEffect() {}
