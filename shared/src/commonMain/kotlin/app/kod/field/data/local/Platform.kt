package app.kod.field.data.local

import androidx.room.RoomDatabase
import coil3.PlatformContext
import kotlinx.coroutines.flow.Flow

/** Where the local database file lives. */
internal expect fun localDatabaseBuilder(): RoomDatabase.Builder<LocalDatabase>

/** The app's private files folder, which the system never clears on its own. */
internal expect fun appFilesDir(): String

/** Emits when the phone gets a network connection, so waiting changes go out right away. */
internal expect fun networkAvailable(): Flow<Unit>

/** The phone's file system (okio only offers it on each platform, not in shared code). */
internal expect val systemFileSystem: okio.FileSystem

/** What Coil needs to reach its image cache outside a composable. */
internal expect fun imageContext(): PlatformContext
