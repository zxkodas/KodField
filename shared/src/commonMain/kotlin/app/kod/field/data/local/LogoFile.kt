package app.kod.field.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

/** The company's logo, kept on the phone so reports made offline still show it. */
class LogoFile(root: String = appFilesDir()) {
    private val fs = systemFileSystem
    private val dir = root.toPath() / "company"
    private val file = dir / "logo"

    suspend fun exists(): Boolean = withContext(Dispatchers.IO) { fs.exists(file) }

    suspend fun write(bytes: ByteArray) = withContext(Dispatchers.IO) {
        fs.createDirectories(dir)
        fs.write(file) { write(bytes) }
    }

    /** The logo's bytes, or null when there is none. */
    suspend fun read(): ByteArray? = withContext(Dispatchers.IO) {
        if (fs.exists(file)) fs.read(file) { readByteArray() } else null
    }

    suspend fun delete() = withContext(Dispatchers.IO) {
        fs.delete(file, mustExist = false)
    }
}
