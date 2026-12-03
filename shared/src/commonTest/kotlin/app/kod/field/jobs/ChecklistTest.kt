package app.kod.field.jobs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ChecklistTest {
    private fun item(position: Int, done: Boolean = false) = ChecklistItem("i$position", "j1", "Step $position", done, position)

    private fun job(status: JobStatus, assignedTo: String? = "walter") = Job(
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
    fun itemsNeedText() {
        assertNull(Checklist.validate("Clean filters"))
        assertEquals(JobError.InvalidItemText, Checklist.validate("   "))
        assertEquals(JobError.InvalidItemText, Checklist.validate("x".repeat(Checklist.MAX_TEXT + 1)))
    }

    @Test
    fun newItemsGoAtTheEnd() {
        assertEquals(0, Checklist.nextPosition(emptyList()))
        assertEquals(6, Checklist.nextPosition(listOf(item(0), item(5), item(2))))
    }

    @Test
    fun progressCountsTickedItems() {
        assertNull(Checklist.progress(emptyList()))
        assertEquals("1/3", Checklist.progress(listOf(item(0, done = true), item(1), item(2))))
        assertTrue(Checklist.isComplete(emptyList()))
        assertFalse(Checklist.isComplete(listOf(item(0, done = true), item(1))))
        assertTrue(Checklist.isComplete(listOf(item(0, done = true))))
    }

    @Test
    fun workersTickOnlyTheirOpenJobs() {
        assertTrue(Checklist.canTick(isOwner = false, userId = "walter", job = job(JobStatus.InProgress)))
        assertFalse(Checklist.canTick(isOwner = false, userId = "wanda", job = job(JobStatus.InProgress)))
        assertFalse(Checklist.canTick(isOwner = false, userId = "walter", job = job(JobStatus.Done)))
        assertFalse(Checklist.canTick(isOwner = false, userId = "walter", job = job(JobStatus.Cancelled)))
    }

    @Test
    fun ownersTickAnyJobEvenClosedOnes() {
        assertTrue(Checklist.canTick(isOwner = true, userId = "ana", job = job(JobStatus.Done)))
    }

    @Test
    fun contactLinks() {
        assertEquals("tel:+541155550001", ContactLinks.phone("+54 11 5555-0001"))
        assertEquals("tel:01145550001", ContactLinks.phone("(011) 4555 0001"))
        assertNull(ContactLinks.phone("  "))
        assertNull(ContactLinks.phone(null))
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=Av.%20Siempre%20Viva%20742,%20Springfield",
            ContactLinks.map("Av. Siempre Viva 742, Springfield"),
        )
        assertNull(ContactLinks.map(""))
    }

    @Test
    fun checklistServerKeysMapToTheirErrors() {
        assertEquals(JobError.JobClosed, JobError.fromServerMessage("job_closed"))
        assertEquals(JobError.ItemNotFound, JobError.fromServerMessage("item_not_found"))
        assertEquals(JobError.InvalidItemText, JobError.fromServerMessage("violates check constraint \"invalid_item_text\""))
    }
}
