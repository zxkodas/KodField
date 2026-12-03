package app.kod.field.jobs

import app.kod.field.data.Role
import app.kod.field.jobs.JobStatus.Cancelled
import app.kod.field.jobs.JobStatus.Done
import app.kod.field.jobs.JobStatus.InProgress
import app.kod.field.jobs.JobStatus.OnTheWay
import app.kod.field.jobs.JobStatus.Scheduled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class JobStatusTest {
    @Test
    fun statusMovesForwardOneStepOrMore() {
        assertTrue(Scheduled.canMoveTo(OnTheWay))
        assertTrue(OnTheWay.canMoveTo(InProgress))
        assertTrue(InProgress.canMoveTo(Done))
        assertTrue(Scheduled.canMoveTo(InProgress))
        assertTrue(Scheduled.canMoveTo(Done))
    }

    @Test
    fun statusNeverMovesBackwardsOrStaysPut() {
        assertFalse(OnTheWay.canMoveTo(Scheduled))
        assertFalse(InProgress.canMoveTo(OnTheWay))
        assertFalse(Scheduled.canMoveTo(Scheduled))
    }

    @Test
    fun openJobsCanBeCancelled() {
        assertTrue(Scheduled.canMoveTo(Cancelled))
        assertTrue(OnTheWay.canMoveTo(Cancelled))
        assertTrue(InProgress.canMoveTo(Cancelled))
    }

    @Test
    fun doneAndCancelledAreFinal() {
        JobStatus.entries.forEach {
            assertFalse(Done.canMoveTo(it), "done -> $it")
            assertFalse(Cancelled.canMoveTo(it), "cancelled -> $it")
        }
    }

    @Test
    fun nextStepFollowsTheNormalFlow() {
        assertEquals(OnTheWay, Scheduled.next)
        assertEquals(InProgress, OnTheWay.next)
        assertEquals(Done, InProgress.next)
        assertNull(Done.next)
        assertNull(Cancelled.next)
    }

    @Test
    fun keysMatchTheDatabaseEnum() {
        assertEquals(
            listOf("scheduled", "on_the_way", "in_progress", "done", "cancelled"),
            JobStatus.entries.map { it.key },
        )
        assertEquals(OnTheWay, JobStatus.fromKey("on_the_way"))
        assertFailsWith<IllegalStateException> { JobStatus.fromKey("paused") }
    }

    private fun job(status: JobStatus, assignedTo: String?) = Job(
        id = "j1",
        clientId = "c1",
        assignedTo = assignedTo,
        title = "Fix AC",
        description = null,
        start = Instant.parse("2026-12-03T12:00:00Z"),
        end = Instant.parse("2026-12-03T14:00:00Z"),
        status = status,
    )

    @Test
    fun workersMoveOnlyTheirOwnJobsAndNeverCancel() {
        val mine = job(Scheduled, assignedTo = "walter")
        assertTrue(JobRules.canChangeStatus(Role.Worker, "walter", mine, OnTheWay))
        assertFalse(JobRules.canChangeStatus(Role.Worker, "walter", mine, Cancelled))
        assertFalse(JobRules.canChangeStatus(Role.Worker, "wanda", mine, OnTheWay))
        assertFalse(JobRules.canChangeStatus(Role.Worker, "walter", job(Scheduled, assignedTo = null), OnTheWay))
    }

    @Test
    fun ownersMoveAnyJobAndCancel() {
        val someoneElses = job(InProgress, assignedTo = "walter")
        assertTrue(JobRules.canChangeStatus(Role.Owner, "ana", someoneElses, Done))
        assertTrue(JobRules.canChangeStatus(Role.Owner, "ana", someoneElses, Cancelled))
        assertFalse(JobRules.canChangeStatus(Role.Owner, "ana", someoneElses, Scheduled))
        assertFalse(JobRules.canChangeStatus(Role.Owner, "ana", job(Done, "walter"), Cancelled))
    }
}
