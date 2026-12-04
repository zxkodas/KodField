package app.kod.field.jobs

import app.kod.field.UiText
import app.kod.field.jobs.OfflineRules.Outcome
import app.kod.field.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class OfflineTest {
    private val t0 = Instant.parse("2026-12-04T10:00:00Z")
    private val job = Job("j1", "c1", "w1", "Fix AC", null, t0, t0, JobStatus.Scheduled)
    private val item = ChecklistItem("i1", "j1", "Clean filters", false, 0)
    private val base = Snapshot(jobs = listOf(job), checklist = listOf(item))

    private fun queued(seq: Long, change: Change, state: QueueState = QueueState.Pending, error: String? = null) =
        QueuedChange(seq, change, state, "Fix AC", error)

    // What the screens show ------------------------------------------------------------------

    @Test
    fun queuedChangesShowOnTopOfTheServerCopy() {
        val queue = listOf(
            queued(1, Change.SetStatus("j1", "in_progress")),
            queued(2, Change.SetItemDone("j1", "i1", true, t0.toString())),
            queued(3, Change.AddPhoto("j1", "p1", "before", "co/j1/p1.jpg")),
            queued(4, Change.SaveSignature("j1", " Laura ", "M1 2L3 4", 2f, t0.toString())),
            queued(5, Change.SetStatus("j1", "done")),
        )
        val view = OfflineRules.applyQueued(base, queue, mapOf("p1" to "/files/p1.jpg"))
        assertEquals(JobStatus.Done, view.jobs.single().status)
        assertTrue(view.checklist.single().done)
        val photo = view.photos.single()
        assertEquals("/files/p1.jpg", photo.localFile)
        assertTrue(photo.waiting)
        assertEquals("Laura", view.signatures.single().signerName)
    }

    @Test
    fun aQueuedStepTheServerIsPastChangesNothing() {
        val server = base.copy(jobs = listOf(job.copy(status = JobStatus.InProgress)))
        val view = OfflineRules.applyQueued(server, listOf(queued(1, Change.SetStatus("j1", "on_the_way"))), emptyMap())
        assertEquals(JobStatus.InProgress, view.jobs.single().status)
    }

    @Test
    fun aCancelledJobStaysCancelled() {
        val server = base.copy(jobs = listOf(job.copy(status = JobStatus.Cancelled)))
        val view = OfflineRules.applyQueued(server, listOf(queued(1, Change.SetStatus("j1", "done"))), emptyMap())
        assertEquals(JobStatus.Cancelled, view.jobs.single().status)
    }

    @Test
    fun refusedChangesAreLeftOut() {
        val queue = listOf(queued(1, Change.SetStatus("j1", "done"), QueueState.Refused, "JobClosed"))
        assertEquals(JobStatus.Scheduled, OfflineRules.applyQueued(base, queue, emptyMap()).jobs.single().status)
    }

    @Test
    fun aSentPhotoTheServerAlreadyHasIsNotShownTwice() {
        val server = base.copy(photos = listOf(Photo("p1", "j1", PhotoKind.Before, "co/j1/p1.jpg", "https://x")))
        val queue = listOf(queued(1, Change.AddPhoto("j1", "p1", "before", "co/j1/p1.jpg"), QueueState.Sent))
        val photos = OfflineRules.applyQueued(server, queue, mapOf("p1" to "/files/p1.jpg")).photos
        assertEquals(1, photos.size)
        assertFalse(photos.single().waiting)
    }

    @Test
    fun checklistItemsAddedTwiceShowOnce() {
        val add = Change.AddItem("j1", "i2", "Check gas", 1)
        val view = OfflineRules.applyQueued(base, listOf(queued(1, add), queued(2, add)), emptyMap())
        assertEquals(listOf("i1", "i2"), view.checklist.map { it.id })
    }

    @Test
    fun anOlderQueuedSignatureDoesNotReplaceANewerOne() {
        val newer = Signature("j1", "New", emptyList(), 1f, Instant.parse("2026-12-04T11:00:00Z"))
        val server = base.copy(signatures = listOf(newer))
        val view = OfflineRules.applyQueued(server, listOf(queued(1, Change.SaveSignature("j1", "Old", "M1 2", 1f, t0.toString()))), emptyMap())
        assertEquals("New", view.signatures.single().signerName)
    }

    // Sending order --------------------------------------------------------------------------

    @Test
    fun eachJobsChangesGoInOrderAndJobsDontWaitForEachOther() {
        val queue = listOf(
            queued(3, Change.SetStatus("j1", "done")),
            queued(1, Change.AddPhoto("j1", "p1", "before", "x")),
            queued(2, Change.SetStatus("j2", "on_the_way")),
            queued(4, Change.SetStatus("j2", "done"), QueueState.Sent),
            queued(5, Change.SetStatus("j2", "done"), QueueState.Refused),
        )
        val lanes = OfflineRules.lanes(queue)
        assertEquals(listOf(listOf(1L, 3L), listOf(2L)), lanes.map { lane -> lane.map { it.seq } })
    }

    // Sorting failures -----------------------------------------------------------------------

    @Test
    fun noConnectionAndServerTroubleAreTriedAgain() {
        assertEquals(Outcome.TryLater, OfflineRules.classify(networkError = true, httpStatus = null, message = null))
        assertEquals(Outcome.TryLater, OfflineRules.classify(false, 503, "Service unavailable"))
        assertEquals(Outcome.TryLater, OfflineRules.classify(false, 401, "JWT expired"))
        assertEquals(Outcome.TryLater, OfflineRules.classify(false, 400, "not_signed_in"))
        assertEquals(Outcome.TryLater, OfflineRules.classify(false, null, "something odd"))
    }

    @Test
    fun theDatabaseRulesAreRefusedForGood() {
        assertEquals(Outcome.Refused, OfflineRules.classify(false, 400, "job_closed"))
        assertEquals(Outcome.Refused, OfflineRules.classify(false, 400, "job_not_found"))
        assertEquals(Outcome.Refused, OfflineRules.classify(false, 403, "new row violates row-level security policy"))
        assertEquals(Outcome.Refused, OfflineRules.classify(false, 400, "invalid input"))
    }

    @Test
    fun anUploadOfAFileThatIsAlreadyThereCountsAsDone() {
        assertTrue(OfflineRules.isDuplicateUpload(409, null))
        assertTrue(OfflineRules.isDuplicateUpload(400, "The resource already exists"))
        assertFalse(OfflineRules.isDuplicateUpload(403, "new row violates row-level security policy"))
    }

    // Refused list ---------------------------------------------------------------------------

    @Test
    fun refusedChangesAreGroupedByJobWithTheLikelyReason() {
        val queue = listOf(
            queued(1, Change.SetStatus("j1", "done"), QueueState.Refused, "JobClosed"),
            queued(2, Change.AddPhoto("j1", "p1", "after", "x"), QueueState.Refused, "JobClosed"),
            queued(3, Change.SetStatus("gone", "on_the_way"), QueueState.Refused, "NotFound"),
            queued(4, Change.SetStatus("j1", "in_progress")),
        )
        val groups = OfflineRules.refusedGroups(queue, listOf(job.copy(status = JobStatus.Cancelled)))
        assertEquals(2, groups.size)
        assertEquals(UiText(Res.string.refused_cancelled), groups[0].reason)
        assertEquals(listOf(UiText(Res.string.action_finish_job), UiText(Res.string.change_photo_after)), groups[0].items)
        assertEquals("Fix AC", groups[1].jobTitle)
        assertEquals(UiText(Res.string.refused_job_removed), groups[1].reason)
    }

    // Clock ----------------------------------------------------------------------------------

    @Test
    fun theClockGapIsMeasuredFromTheMiddleOfTheRequest() {
        val sent = Instant.parse("2026-12-04T10:00:00Z")
        val received = Instant.parse("2026-12-04T10:00:02Z")
        val server = Instant.parse("2026-12-04T10:05:01Z")
        val offset = OfflineRules.clockOffset(sent, received, server)
        assertEquals(300_000L, offset)
        assertEquals(Instant.parse("2026-12-04T10:05:00Z"), OfflineRules.serverTime(sent, offset))
    }

    @Test
    fun changesSurviveBeingStoredAsJson() {
        val changes = listOf(
            Change.SetStatus("j1", "done"),
            Change.SetItemDone("j1", "i1", true, t0.toString()),
            Change.AddItem("j1", "i2", "Check gas", 3),
            Change.DeleteItem("j1", "i2"),
            Change.AddPhoto("j1", "p1", "after", "co/j1/p1.jpg"),
            Change.DeletePhoto("j1", "p1", "co/j1/p1.jpg"),
            Change.SaveSignature("j1", "Laura", "M1 2L3 4", 1.5f, t0.toString()),
        )
        changes.forEach { assertEquals(it, Change.decode(Change.encode(it))) }
    }
}
