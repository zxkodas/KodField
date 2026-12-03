package app.kod.field.jobs

import app.kod.field.data.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class EvidenceTest {
    private val stroke = listOf(Point(0.12f, 0.34f), Point(0.125f, 0.338f), Point(0.5f, 0.5f))

    @Test
    fun encodesStrokesAsPathData() {
        assertEquals("M120 340L125 338L500 500M0 1000L1000 0", SignaturePath.encode(listOf(stroke, listOf(Point(0f, 1f), Point(1f, 0f)))))
    }

    @Test
    fun encodedPathOnlyUsesWhatTheDatabaseAllows() {
        val path = SignaturePath.encode(listOf(stroke, listOf(Point(-0.5f, 2f), Point(0.999f, 0.0004f))))
        assertTrue(Regex("^[ML0-9 ]+$").matches(path), path)
        assertTrue(path.contains("M0 1000"), "points outside the pad are kept on its edge")
    }

    @Test
    fun decodesWhatItEncodes() {
        val strokes = listOf(stroke, listOf(Point(0.9f, 0.1f), Point(0.8f, 0.2f)))
        val decoded = SignaturePath.decode(SignaturePath.encode(strokes))
        assertEquals(2, decoded.size)
        assertEquals(strokes.map { it.size }, decoded.map { it.size })
        strokes.flatten().zip(decoded.flatten()).forEach { (before, after) ->
            assertEquals(before.x, after.x, 0.001f)
            assertEquals(before.y, after.y, 0.001f)
        }
    }

    @Test
    fun emptyStrokesAreDropped() {
        assertEquals("M500 500", SignaturePath.encode(listOf(emptyList(), listOf(Point(0.5f, 0.5f)))))
        assertEquals(emptyList(), SignaturePath.decode(""))
    }

    @Test
    fun validation() {
        assertNull(SignaturePath.validate("Laura Gomez", listOf(stroke)))
        assertEquals(JobError.InvalidSignerName, SignaturePath.validate("  ", listOf(stroke)))
        assertEquals(JobError.InvalidSignerName, SignaturePath.validate("x".repeat(SignaturePath.MAX_SIGNER_NAME + 1), listOf(stroke)))
        assertEquals(JobError.EmptySignature, SignaturePath.validate("Laura", emptyList()))
        assertEquals(JobError.EmptySignature, SignaturePath.validate("Laura", listOf(listOf(Point(0.5f, 0.5f)))))
        val huge = listOf(List(15_000) { Point(it % 1000 / 1000f, 0.5f) })
        assertEquals(JobError.InvalidSignature, SignaturePath.validate("Laura", huge))
    }

    @Test
    fun photoKindsMatchTheDatabase() {
        assertEquals(listOf("before", "after"), PhotoKind.entries.map { it.key })
        assertEquals(PhotoKind.After, PhotoKind.fromKey("after"))
    }

    @Test
    fun whoCanWorkOnAJob() {
        val job = Job("j", "c", "walter", "Fix AC", null, Instant.fromEpochSeconds(0), Instant.fromEpochSeconds(3600), JobStatus.InProgress)
        assertTrue(JobRules.canWorkOn(Role.Worker, "walter", job))
        assertFalse(JobRules.canWorkOn(Role.Worker, "wanda", job))
        assertFalse(JobRules.canWorkOn(Role.Worker, "walter", job.copy(status = JobStatus.Done)))
        assertTrue(JobRules.canWorkOn(Role.Owner, "ana", job.copy(status = JobStatus.Done)))
    }

    @Test
    fun photoErrorsAreMapped() {
        assertEquals(JobError.PhotoFailed, JobError.fromServerMessage("new row violates check constraint \"photo_path_invalid\""))
        assertEquals(JobError.InvalidSignature, JobError.fromServerMessage("violates check constraint \"invalid_signature\""))
    }
}
