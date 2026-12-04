package app.kod.field.data

import app.kod.field.data.local.LogoFile
import app.kod.field.data.local.PhotoFiles
import app.kod.field.data.local.imageContext
import app.kod.field.data.local.systemFileSystem
import app.kod.field.jobs.Client
import app.kod.field.jobs.CompanyProfile
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobError
import app.kod.field.jobs.JobsState
import app.kod.field.jobs.Photo
import app.kod.field.jobs.PhotoKind
import app.kod.field.jobs.Quote
import app.kod.field.pdf.FileNames
import app.kod.field.pdf.PdfLabels
import app.kod.field.resources.*
import org.jetbrains.compose.resources.getString
import app.kod.field.pdf.PdfImage
import app.kod.field.pdf.QuotePdf
import app.kod.field.pdf.QuotePdfData
import app.kod.field.pdf.ReportPdf
import app.kod.field.pdf.ReportPdfData
import app.kod.field.pdf.decodePdfImage
import app.kod.field.pdf.pdfDir
import app.kod.field.pdf.writePdf
import coil3.SingletonImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import app.kod.field.pdf.PdfCanvas
import okio.Path.Companion.toPath

/** A PDF that couldn't be made, and why. */
class DocumentException(val error: JobError) : Exception(error.name)

/**
 * Makes quote and report PDFs on the phone. Reports use only what's on the phone when they can
 * (the local copy, photo files and image cache), so they work offline.
 */
class Documents internal constructor(
    private val repository: JobsRepository,
    private val files: PhotoFiles,
    private val logo: LogoFile,
) {
    /** Writes the quote's PDF and returns its path. */
    suspend fun quotePdf(company: CompanyProfile, quote: Quote, job: Job, client: Client?): String =
        withContext(Dispatchers.Default) {
            val data = QuotePdfData(PdfLabels.load(), company, logoImage(), quote, client, job, TimeZone.currentSystemDefault())
            write(FileNames.quote(getString(Res.string.file_quote), quote.label, client?.name)) { QuotePdf.draw(it, data) }
        }

    /**
     * Writes the job's report from [view] (the local copy with queued changes) and returns its
     * path. Throws [DocumentException] with [JobError.ReportPhotosMissing] when a photo is neither
     * on the phone nor downloadable.
     */
    suspend fun reportPdf(company: CompanyProfile, view: JobsState, job: Job): String =
        withContext(Dispatchers.Default) {
            val zone = TimeZone.currentSystemDefault()
            val data = ReportPdfData(
                labels = PdfLabels.load(),
                company = company,
                logo = logoImage(),
                job = job,
                client = view.client(job.clientId),
                technician = view.member(job.assignedTo)?.displayName,
                checklist = view.checklistOf(job.id),
                before = view.photosOf(job.id, PhotoKind.Before).map { image(it) },
                after = view.photosOf(job.id, PhotoKind.After).map { image(it) },
                signature = view.signatureOf(job.id),
                zone = zone,
            )
            write(FileNames.report(getString(Res.string.file_report), job.title, job.start.toLocalDateTime(zone).date)) { ReportPdf.draw(it, data) }
        }

    private suspend fun logoImage(): PdfImage? = logo.read()?.let { decodePdfImage(it) }

    private suspend fun image(photo: Photo): PdfImage {
        val bytes = photo.localFile?.let { files.read(it) } ?: cachedImage(photo.path) ?: download(photo.path)
        return bytes?.let { decodePdfImage(it) } ?: throw DocumentException(JobError.ReportPhotosMissing)
    }

    /** The photo from Coil's disk cache, where the photo screens keep it under its storage path. */
    private suspend fun cachedImage(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val cache = SingletonImageLoader.get(imageContext()).diskCache ?: return@withContext null
        val snapshot = cache.openSnapshot(path) ?: return@withContext null
        try {
            cache.fileSystem.read(snapshot.data) { readByteArray() }
        } catch (_: Exception) {
            null
        } finally {
            snapshot.close()
        }
    }

    private suspend fun download(path: String): ByteArray? =
        try {
            repository.downloadPhoto(path)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    /** Clears earlier PDFs, then writes this one. */
    private suspend fun write(name: String, render: (PdfCanvas) -> Unit): String {
        val dir = pdfDir().toPath()
        val path = withContext(Dispatchers.IO) {
            val fs = systemFileSystem
            if (fs.exists(dir)) fs.list(dir).forEach { fs.delete(it, mustExist = false) }
            fs.createDirectories(dir)
            dir / name
        }
        try {
            writePdf(path.toString(), render)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw DocumentException(JobError.PdfFailed)
        }
        return path.toString()
    }
}
