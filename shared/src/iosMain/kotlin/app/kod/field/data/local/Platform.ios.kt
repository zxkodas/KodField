package app.kod.field.data.local

import androidx.room.Room
import androidx.room.RoomDatabase
import coil3.PlatformContext
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

internal actual fun localDatabaseBuilder(): RoomDatabase.Builder<LocalDatabase> =
    Room.databaseBuilder<LocalDatabase>(name = "${appFilesDir()}/kod-field.db")

@OptIn(ExperimentalForeignApi::class)
internal actual fun appFilesDir(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    return requireNotNull(url?.path) { "No documents folder" }
}

// iOS gets the retry timer and the live connection's reconnect instead (M8 can add NWPathMonitor).
internal actual fun networkAvailable(): Flow<Unit> = emptyFlow()

internal actual fun imageContext(): PlatformContext = PlatformContext.INSTANCE

internal actual val systemFileSystem: okio.FileSystem = okio.FileSystem.SYSTEM
