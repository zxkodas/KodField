package app.kod.field.data.local

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.Transaction
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow

// Copies of what the server sent last ---------------------------------------------------------
// Each list is replaced whole on every reload, in the server's order, so rowid keeps that order.

@Entity(tableName = "jobs")
data class JobEntity(
    @PrimaryKey val id: String,
    val clientId: String,
    val assignedTo: String?,
    val title: String,
    val description: String?,
    val start: String,
    val end: String,
    val status: String,
    val trackingToken: String? = null,
)

@Entity(tableName = "clients")
data class ClientEntity(
    @PrimaryKey val id: String,
    val name: String,
    val phone: String?,
    val address: String?,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Entity(tableName = "members")
data class MemberEntity(@PrimaryKey val userId: String, val displayName: String, val role: String)

@Entity(tableName = "checklist_items")
data class ChecklistEntity(
    @PrimaryKey val id: String,
    val jobId: String,
    val text: String,
    val done: Boolean,
    val position: Int,
)

@Entity(tableName = "photos")
data class PhotoEntity(@PrimaryKey val id: String, val jobId: String, val kind: String, val path: String, val url: String?)

@Entity(tableName = "signatures")
data class SignatureEntity(
    @PrimaryKey val jobId: String,
    val signerName: String,
    val strokes: String,
    val aspect: Float,
    val signedAt: String,
)

/** The signed-in user's company, so the app opens without a connection. One row. */
@Entity(tableName = "membership")
data class MembershipEntity(
    @PrimaryKey val key: Int = 0,
    val userId: String,
    val companyId: String,
    val companyName: String,
    val role: String,
    val displayName: String,
)

/** Small settings: the server clock gap and whether a full load ever finished. */
@Entity(tableName = "meta")
data class MetaEntity(@PrimaryKey val key: String, val value: String)

// Changes waiting for the server --------------------------------------------------------------

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val jobId: String,
    val jobTitle: String,
    /** The [app.kod.field.jobs.Change] as JSON. */
    val change: String,
    val state: String,
    val error: String? = null,
)

/** A photo's file until it's uploaded and recorded. */
@Entity(tableName = "photo_queue")
data class PhotoQueueEntity(
    @PrimaryKey val photoId: String,
    val jobId: String,
    /** Absolute path of the JPEG on this phone. */
    val file: String,
    /** The file is in storage; only the record is left. */
    val uploaded: Boolean = false,
)

@Dao
abstract class CacheDao {
    @Query("SELECT * FROM jobs ORDER BY rowid") abstract fun jobs(): Flow<List<JobEntity>>
    @Query("SELECT * FROM clients ORDER BY rowid") abstract fun clients(): Flow<List<ClientEntity>>
    @Query("SELECT * FROM members ORDER BY rowid") abstract fun members(): Flow<List<MemberEntity>>
    @Query("SELECT * FROM checklist_items ORDER BY rowid") abstract fun checklist(): Flow<List<ChecklistEntity>>
    @Query("SELECT * FROM photos ORDER BY rowid") abstract fun photos(): Flow<List<PhotoEntity>>
    @Query("SELECT * FROM signatures") abstract fun signatures(): Flow<List<SignatureEntity>>

    @Query("SELECT * FROM members ORDER BY rowid") abstract suspend fun membersOnce(): List<MemberEntity>
    @Query("SELECT * FROM membership LIMIT 1") abstract suspend fun membership(): MembershipEntity?
    @Query("SELECT value FROM meta WHERE `key` = :key") abstract suspend fun meta(key: String): String?
    @Query("SELECT value FROM meta WHERE `key` = :key") abstract fun metaFlow(key: String): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putMeta(meta: MetaEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun putMembership(membership: MembershipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertJobs(rows: List<JobEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertClients(rows: List<ClientEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertMembers(rows: List<MemberEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertChecklist(rows: List<ChecklistEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertPhotos(rows: List<PhotoEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertSignatures(rows: List<SignatureEntity>)

    @Query("DELETE FROM jobs") protected abstract suspend fun clearJobs()
    @Query("DELETE FROM clients") protected abstract suspend fun clearClients()
    @Query("DELETE FROM members") protected abstract suspend fun clearMembers()
    @Query("DELETE FROM checklist_items") protected abstract suspend fun clearChecklist()
    @Query("DELETE FROM photos") protected abstract suspend fun clearPhotos()
    @Query("DELETE FROM signatures") protected abstract suspend fun clearSignatures()
    @Query("DELETE FROM membership") protected abstract suspend fun clearMembership()
    @Query("DELETE FROM meta") protected abstract suspend fun clearMeta()

    /** Replaces every copy at once, so the screens never see half a reload. */
    @Transaction
    open suspend fun replaceAll(
        jobs: List<JobEntity>,
        clients: List<ClientEntity>,
        members: List<MemberEntity>,
        checklist: List<ChecklistEntity>,
        photos: List<PhotoEntity>,
        signatures: List<SignatureEntity>,
    ) {
        clearJobs(); insertJobs(jobs)
        clearClients(); insertClients(clients)
        clearMembers(); insertMembers(members)
        clearChecklist(); insertChecklist(checklist)
        clearPhotos(); insertPhotos(photos)
        clearSignatures(); insertSignatures(signatures)
    }

    @Transaction
    open suspend fun replaceMembers(members: List<MemberEntity>) {
        clearMembers()
        insertMembers(members)
    }

    @Transaction
    open suspend fun clearAll() {
        clearJobs(); clearClients(); clearMembers(); clearChecklist(); clearPhotos(); clearSignatures()
        clearMembership(); clearMeta()
    }
}

@Dao
abstract class OutboxDao {
    @Query("SELECT * FROM outbox ORDER BY seq") abstract fun queue(): Flow<List<OutboxEntity>>
    @Query("SELECT * FROM outbox ORDER BY seq") abstract suspend fun queueOnce(): List<OutboxEntity>
    @Query("SELECT * FROM photo_queue") abstract fun photos(): Flow<List<PhotoQueueEntity>>
    @Query("SELECT * FROM photo_queue") abstract suspend fun photosOnce(): List<PhotoQueueEntity>
    @Query("SELECT * FROM photo_queue WHERE photoId = :photoId") abstract suspend fun photo(photoId: String): PhotoQueueEntity?

    @Insert abstract suspend fun insert(change: OutboxEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) protected abstract suspend fun insertPhoto(photo: PhotoQueueEntity)

    @Query("UPDATE outbox SET state = :state, error = :error WHERE seq = :seq")
    abstract suspend fun setState(seq: Long, state: String, error: String?)

    @Query("UPDATE photo_queue SET uploaded = 1 WHERE photoId = :photoId")
    abstract suspend fun markUploaded(photoId: String)

    @Query("DELETE FROM outbox WHERE seq IN (:seqs)") abstract suspend fun delete(seqs: List<Long>)
    @Query("DELETE FROM photo_queue WHERE photoId = :photoId") abstract suspend fun deletePhoto(photoId: String)
    @Query("DELETE FROM outbox") protected abstract suspend fun clearOutbox()
    @Query("DELETE FROM photo_queue") protected abstract suspend fun clearPhotos()

    /** A photo's file and its change go in together, so neither is ever queued without the other. */
    @Transaction
    open suspend fun enqueuePhoto(photo: PhotoQueueEntity, change: OutboxEntity) {
        insertPhoto(photo)
        insert(change)
    }

    @Transaction
    open suspend fun clearAll() {
        clearOutbox()
        clearPhotos()
    }
}

@Database(
    entities = [
        JobEntity::class, ClientEntity::class, MemberEntity::class, ChecklistEntity::class, PhotoEntity::class,
        SignatureEntity::class, MembershipEntity::class, MetaEntity::class, OutboxEntity::class, PhotoQueueEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@ConstructedBy(LocalDatabaseConstructor::class)
abstract class LocalDatabase : RoomDatabase() {
    abstract fun cache(): CacheDao
    abstract fun outbox(): OutboxDao
}

// Room generates the actual implementations.
@Suppress("KotlinNoActualForExpect")
expect object LocalDatabaseConstructor : RoomDatabaseConstructor<LocalDatabase> {
    override fun initialize(): LocalDatabase
}

internal fun openLocalDatabase(): LocalDatabase =
    localDatabaseBuilder()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
