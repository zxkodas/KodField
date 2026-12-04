package app.kod.field

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import app.kod.field.data.local.AndroidPlatform
import app.kod.field.push.OpenRequests

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        AndroidPlatform.init(this)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openJobFrom(intent)
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openJobFrom(intent)
    }

    private fun openJobFrom(intent: Intent?) {
        intent?.getStringExtra(EXTRA_JOB_ID)?.let {
            OpenRequests.openJob.value = it
            intent.removeExtra(EXTRA_JOB_ID)
        }
    }

    companion object {
        const val EXTRA_JOB_ID = "job_id"
    }
}
