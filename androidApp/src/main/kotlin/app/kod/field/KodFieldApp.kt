package app.kod.field

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import app.kod.field.data.FirebaseConfig
import app.kod.field.data.local.AndroidPlatform
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class KodFieldApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Notifications can wake the app before any screen exists.
        AndroidPlatform.init(this)
        if (FirebaseConfig.enabled) {
            FirebaseApp.initializeApp(
                this,
                FirebaseOptions.Builder()
                    .setApiKey(FirebaseConfig.API_KEY)
                    .setApplicationId(FirebaseConfig.APPLICATION_ID)
                    .setProjectId(FirebaseConfig.PROJECT_ID)
                    .setGcmSenderId(FirebaseConfig.SENDER_ID)
                    .build(),
            )
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_JOBS, "Jobs", NotificationManager.IMPORTANCE_HIGH))
    }

    companion object {
        const val CHANNEL_JOBS = "jobs"
    }
}
