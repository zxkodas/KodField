package app.kod.field.map

import app.kod.field.data.Member
import app.kod.field.data.Role
import app.kod.field.jobs.Client
import app.kod.field.jobs.Job
import app.kod.field.jobs.JobStatus
import app.kod.field.jobs.JobsState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MapModelTest {
    private val zone = TimeZone.UTC
    private val day = LocalDate(2026, 12, 3)

    private fun job(id: String, client: String, start: String, status: JobStatus = JobStatus.Scheduled) =
        Job(id, client, "w1", "Job $id", null, Instant.parse(start), Instant.parse(start).plus(kotlin.time.Duration.parse("2h")), status)

    private val state = JobsState(
        loading = false,
        clients = listOf(
            Client("placed", "Laura", null, "Calle 1", -34.6, -58.4),
            Client("far", "Pedro", null, "Calle 2", -34.7, -58.5),
            Client("nowhere", "Ana", null, "Calle 3"),
        ),
        members = listOf(Member("w1", "Walter", Role.Worker)),
        jobs = listOf(
            job("a", "placed", "2026-12-03T09:00:00Z"),
            job("b", "far", "2026-12-03T13:00:00Z", JobStatus.InProgress),
            job("c", "nowhere", "2026-12-03T10:00:00Z"),
            job("d", "placed", "2026-12-04T09:00:00Z"),
            job("e", "placed", "2026-12-03T11:00:00Z", JobStatus.Cancelled),
            job("f", "nowhere", "2026-12-03T12:00:00Z", JobStatus.Cancelled),
        ),
    )

    @Test
    fun onlyTodaysPlacedJobsBecomePins() {
        val (pins, unplaced) = MapPins.forDay(state, day, zone)
        assertEquals(listOf("a", "b"), pins.map { it.jobId })
        assertEquals("09:00–11:00", pins[0].window)
        assertEquals("Laura", pins[0].clientName)
        assertEquals("Walter", pins[0].workerName)
        assertEquals(JobStatus.InProgress, pins[1].status)
        assertEquals(listOf("c"), unplaced.map { it.id })
    }

    @Test
    fun cancelledJobsAreLeftOut() {
        val (pins, unplaced) = MapPins.forDay(state, day, zone)
        assertTrue(pins.none { it.jobId == "e" } && unplaced.none { it.id == "f" })
    }

    @Test
    fun boundsHoldEveryPinWithPadding() {
        val (pins, _) = MapPins.forDay(state, day, zone)
        val b = assertNotNull(MapPins.bounds(pins))
        assertTrue(b.south < -34.7 && b.north > -34.6)
        assertTrue(b.west < -58.5 && b.east > -58.4)
    }

    @Test
    fun aSinglePinGetsAMinimumBox() {
        val one = MapPins.forDay(state, day, zone).first.take(1)
        val b = assertNotNull(MapPins.bounds(one))
        assertTrue(b.north - b.south >= 0.01)
        assertEquals(-34.6, b.center.latitude, 1e-9)
    }

    @Test
    fun noPinsMeansNoBoundsAndTheDefaultCentre() {
        assertNull(MapPins.bounds(emptyList()))
        assertEquals(MapPins.DEFAULT_CENTER, MapPins.center(emptyList()))
    }
}
