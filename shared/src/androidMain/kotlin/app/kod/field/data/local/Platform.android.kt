package app.kod.field.data.local

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.room.Room
import androidx.room.RoomDatabase
import coil3.PlatformContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Holds the application context for the local database and files. Set from MainActivity. */
@SuppressLint("StaticFieldLeak") // The application context lives as long as the process.
object AndroidPlatform {
    internal lateinit var context: Context
        private set

    fun init(context: Context) {
        this.context = context.applicationContext
    }
}

internal actual fun localDatabaseBuilder(): RoomDatabase.Builder<LocalDatabase> {
    val context = AndroidPlatform.context
    return Room.databaseBuilder<LocalDatabase>(context, context.getDatabasePath(DATABASE_NAME).absolutePath)
}

internal actual fun appFilesDir(): String = AndroidPlatform.context.filesDir.absolutePath

internal actual fun networkAvailable(): Flow<Unit> = callbackFlow {
    val manager = AndroidPlatform.context.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(Unit)
        }
    }
    manager.registerDefaultNetworkCallback(callback)
    awaitClose { manager.unregisterNetworkCallback(callback) }
}

internal actual fun imageContext(): PlatformContext = AndroidPlatform.context

private const val DATABASE_NAME = "kod-field.db"

internal actual val systemFileSystem: okio.FileSystem = okio.FileSystem.SYSTEM
