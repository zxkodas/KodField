package app.kod.field.jobs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class JobValidationTest {
    private val nine = Instant.parse("2026-12-03T12:00:00Z")
    private val eleven = Instant.parse("2026-12-03T14:00:00Z")
    private val job = JobDraft("c1", null, "Fix AC", "", nine, eleven)

    @Test
    fun aCompleteJobIsValid() = assertNull(job.validate())

    @Test
    fun jobsNeedAClientAndATitle() {
        assertEquals(JobError.NoClient, job.copy(clientId = null).validate())
        assertEquals(JobError.InvalidTitle, job.copy(title = "   ").validate())
        assertEquals(JobError.InvalidTitle, job.copy(title = "x".repeat(JobValidation.MAX_TITLE + 1)).validate())
    }

    @Test
    fun jobsEndAfterTheyStart() {
        assertEquals(JobError.InvalidWindow, job.copy(end = nine).validate())
        assertEquals(JobError.InvalidWindow, job.copy(start = eleven, end = nine).validate())
    }

    @Test
    fun notesHaveALimit() {
        assertNull(job.copy(description = "x".repeat(JobValidation.MAX_DESCRIPTION)).validate())
        assertEquals(JobError.InvalidDescription, job.copy(description = "x".repeat(JobValidation.MAX_DESCRIPTION + 1)).validate())
    }

    @Test
    fun clientsNeedOnlyAName() {
        assertNull(ClientDraft("Laura Gomez", "", "").validate())
        assertEquals(JobError.InvalidClientName, ClientDraft("  ", "", "").validate())
        assertEquals(JobError.InvalidAddress, ClientDraft("Laura", "", "x".repeat(JobValidation.MAX_ADDRESS + 1)).validate())
    }

    @Test
    fun phonesAcceptCommonFormats() {
        assertTrue(JobValidation.isValidPhone(""))
        assertTrue(JobValidation.isValidPhone("+54 11 5555-0001"))
        assertTrue(JobValidation.isValidPhone("(011) 4555 0001"))
        assertFalse(JobValidation.isValidPhone("call me"))
        assertFalse(JobValidation.isValidPhone("123"))
        assertEquals(JobError.InvalidPhone, ClientDraft("Laura", "abc", "").validate())
    }

    @Test
    fun serverKeysMapToTheirErrors() {
        assertEquals(JobError.StatusInvalid, JobError.fromServerMessage("status_invalid\nURL: https://x/rest/v1/rpc/set_job_status"))
        assertEquals(JobError.NotFound, JobError.fromServerMessage("job_not_found"))
        assertEquals(JobError.NotOwner, JobError.fromServerMessage("not_owner"))
        assertEquals(
            JobError.AssigneeInvalid,
            JobError.fromServerMessage("insert or update on table \"jobs\" violates foreign key constraint \"assignee_invalid\""),
        )
        assertEquals(
            JobError.InvalidWindow,
            JobError.fromServerMessage("new row for relation \"jobs\" violates check constraint \"invalid_window\""),
        )
        assertEquals(JobError.InvalidClientName, JobError.fromServerMessage("violates check constraint \"invalid_client_name\""))
        assertEquals(JobError.Unknown, JobError.fromServerMessage("boom"))
        assertEquals(JobError.Unknown, JobError.fromServerMessage(null))
    }
}
