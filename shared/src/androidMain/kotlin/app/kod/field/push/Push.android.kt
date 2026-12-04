package app.kod.field.push

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import app.kod.field.data.FirebaseConfig
import app.kod.field.data.Offline
import app.kod.field.data.local.AndroidPlatform
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

actual object PushPlatform {
    actual val available: Boolean get() = FirebaseConfig.enabled

    actual suspend fun token(): String? {
        if (!available) return null
        return suspendCancellableCoroutine { continuation ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (continuation.isActive) continuation.resume(if (task.isSuccessful) task.result else null)
            }
        }
    }
}

private const val NOTIFICATIONS_ASKED = "notif_asked"

@Composable
actual fun NotificationPermissionEffect() {
    if (Build.VERSION.SDK_INT < 33 || !PushPlatform.available) return
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(AndroidPlatform.context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted && Offline.store.flag(NOTIFICATIONS_ASKED) == null) {
            Offline.store.setFlag(NOTIFICATIONS_ASKED, "1")
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
