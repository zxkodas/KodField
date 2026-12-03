package app.kod.field.data.local

import coil3.SingletonImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

/**
 * Photos taken on this phone wait here until they're uploaded: in the app's files folder, which
 * the system never clears on its own (the cache folder it may).
 */
class PhotoFiles(root: String = appFilesDir()) {
    private val fs = systemFileSystem
    private val dir = root.toPath() / "pending-photos"

    /** Saves the JPEG and returns its absolute path. */
    suspend fun write(photoId: String, jpeg: ByteArray): String = withContext(Dispatchers.IO) {
        fs.createDirectories(dir)
        val file = dir / "$photoId.jpg"
        fs.write(file) { write(jpeg) }
        file.toString()
    }

    /** The file's bytes, or null if it's gone. */
    suspend fun read(file: String): ByteArray? = withContext(Dispatchers.IO) {
        val path = file.toPath()
        if (fs.exists(path)) fs.read(path) { readByteArray() } else null
    }

    suspend fun delete(file: String) = withContext(Dispatchers.IO) {
        fs.delete(file.toPath(), mustExist = false)
    }

    /** Removes files no queued photo points to (left by a crash between saving and queueing). */
    suspend fun deleteAllExcept(keep: Collection<String>) = withContext(Dispatchers.IO) {
        if (!fs.exists(dir)) return@withContext
        val keepPaths = keep.map { it.toPath() }.toSet()
        fs.list(dir).filterNot { it in keepPaths }.forEach { fs.delete(it, mustExist = false) }
    }

    /**
     * Copies an uploaded photo into Coil's disk cache under its storage path, the key the photo
     * screens use, so it never downloads again on this phone.
     */
    suspend fun putInImageCache(storagePath: String, file: String) = withContext(Dispatchers.IO) {
        val cache = SingletonImageLoader.get(imageContext()).diskCache ?: return@withContext
        val editor = cache.openEditor(storagePath) ?: return@withContext
        try {
            cache.fileSystem.write(editor.data) { write(fs.read(file.toPath()) { readByteArray() }) }
            editor.commit()
        } catch (e: Exception) {
            editor.abort()
            if (e is CancellationException) throw e
        }
    }
}
